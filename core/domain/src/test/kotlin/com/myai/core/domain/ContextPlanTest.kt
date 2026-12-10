package com.myai.core.domain

import com.myai.core.inference.EngineCapabilities
import com.myai.core.model.AppSettings
import com.myai.core.model.Conversation
import com.myai.core.model.Lang
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextPlanTest {
    private val builder = PromptBuilder()
    private val caps = EngineCapabilities(supportsImages = false, supportsStreaming = true, maxContext = 4096)
    private fun conv(summary: String? = null, upTo: Long = 0) =
        Conversation("c", "t", null, null, false, 0, 0, summary, upTo)

    private fun msg(i: Int, role: Role, text: String, cid: String = "c") =
        Message("m$i", cid, role, text, MessageStatus.COMPLETE, null, Lang.EN, emptyList(), i.toLong() * 10, null)

    private fun chat(n: Int, text: (Int) -> String): List<Message> =
        (1..n).map { msg(it, if (it % 2 == 1) Role.USER else Role.ASSISTANT, text(it)) }

    @Test fun shortChatSendsEverythingWithNoSummary() {
        val plan = builder.plan(conv(), chat(5) { "hello $it" }, emptyList(), AppSettings(), caps)
        assertEquals(6, plan.turns.size)
        assertNull(plan.summary)
        assertFalse(plan.summaryChanged)
        assertEquals(0, plan.droppedMessages)
    }

    @Test fun longChatIsSummarisedAndStaysInsideTheWindow() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, historyMessageLimit = 100)
        val history = chat(41) { "message number $it about topic${it % 5} " + "word ".repeat(60) }
        val plan = builder.plan(conv(), history, emptyList(), s, caps)
        assertTrue(plan.droppedMessages > 0)
        assertNotNull(plan.summary)
        assertTrue(plan.summaryChanged)
        assertEquals(Role.USER, plan.turns[1].role)
        assertEquals(history.last().content, plan.turns.last().text)
        assertTrue("estimated ${plan.estimatedTokens}", plan.estimatedTokens <= s.contextWindow - s.maxNewTokens)
        assertTrue(plan.turns.first().text.contains("Condensed notes"))
    }

    @Test fun existingSummaryIsExtendedNotRebuilt() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, historyMessageLimit = 100)
        val history = chat(41) { "message number $it " + "word ".repeat(60) }
        val first = builder.plan(conv(), history, emptyList(), s, caps)
        val second = builder.plan(conv(first.summary, first.summarizedUpTo), history, emptyList(), s, caps)
        assertEquals(first.summary, second.summary)
        assertFalse(second.summaryChanged)
    }

    @Test fun staleSummaryOverlappingTheWindowIsDiscarded() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, historyMessageLimit = 100)
        val history = chat(41) { "message $it " + "word ".repeat(60) }
        val plan = builder.plan(conv("User: old stuff", history.last().createdAt), history, emptyList(), s, caps)
        assertFalse(plan.summary.orEmpty().contains("old stuff"))
    }

    @Test fun relevantOldMessageIsRecalled() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, historyMessageLimit = 100)
        val history = chat(40) { "filler talk $it " + "word ".repeat(60) }.toMutableList()
        history[0] = msg(1, Role.USER, "My dog is called Biscuit and he loves swimming")
        history.add(msg(41, Role.USER, "What was my dog called again? Biscuit?"))
        val plan = builder.plan(conv(), history, emptyList(), s, caps)
        assertTrue(plan.recalledMessages >= 1)
        assertTrue(plan.turns.first().text.contains("Biscuit"))
    }

    @Test fun oversizedLatestMessageIsTruncatedNotDropped() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256)
        val plan = builder.plan(conv(), listOf(msg(1, Role.USER, "z".repeat(50_000))), emptyList(), s, caps)
        assertTrue(plan.latestMessageTruncated)
        assertEquals(2, plan.turns.size)
        assertTrue(plan.estimatedTokens <= s.contextWindow - s.maxNewTokens)
    }

    @Test fun hugeSystemPromptAndMemoryCannotOverflow() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, systemPrompt = "rules ".repeat(5_000))
        val facts = (1..60).map { MemoryFact("f$it", "fact number $it " + "detail ".repeat(30), true, it.toLong()) }
        val plan = builder.plan(conv(), chat(3) { "question $it" }, facts, s, caps)
        assertTrue("estimated ${plan.estimatedTokens}", plan.estimatedTokens <= s.contextWindow - s.maxNewTokens)
        assertTrue(plan.factsUsed in 1..20)
    }

    @Test fun modelLimitBeatsLargerUserSetting() {
        val small = EngineCapabilities(false, true, maxContext = 1024)
        val plan = builder.plan(conv(), chat(3) { "hi $it" }, emptyList(), AppSettings(contextWindow = 4096), small)
        assertEquals(1024, plan.windowTokens)
    }

    @Test fun disabledFactsAreNeverSent() {
        val facts = listOf(MemoryFact("f", "secret-ish note", false, 0))
        val plan = builder.plan(conv(), chat(1) { "hi" }, facts, AppSettings(), caps)
        assertFalse(plan.turns.first().text.contains("secret-ish"))
        assertEquals(0, plan.factsUsed)
    }

    @Test fun conversationsDoNotLeakIntoEachOther() {
        val a = listOf(msg(1, Role.USER, "alpha-only-topic please", cid = "A"))
        val b = listOf(msg(1, Role.USER, "something else", cid = "B"))
        val planB = builder.plan(conv(), b, emptyList(), AppSettings(), caps)
        assertFalse(planB.turns.joinToString { it.text }.contains("alpha-only-topic"))
        assertTrue(builder.plan(conv(), a, emptyList(), AppSettings(), caps).turns.last().text.contains("alpha-only-topic"))
    }

    @Test fun urduHistoryStaysInsideBudget() {
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256, historyMessageLimit = 100)
        val history = chat(30) { "یہ ایک اردو پیغام ہے جو بہت لمبا ہے " .repeat(8) }
        val plan = builder.plan(conv(), history, emptyList(), s, caps)
        assertTrue("estimated ${plan.estimatedTokens}", plan.estimatedTokens <= s.contextWindow - s.maxNewTokens)
    }
}
