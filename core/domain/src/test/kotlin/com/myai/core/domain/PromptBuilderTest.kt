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
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {
    private val builder = PromptBuilder()
    private val caps = EngineCapabilities(supportsImages = false, supportsStreaming = true, maxContext = 4096)
    private val conv = Conversation("c", "t", null, null, false, 0, 0)

    private fun msg(i: Int, role: Role, text: String, status: MessageStatus = MessageStatus.COMPLETE) =
        Message("m$i", "c", role, text, status, null, Lang.EN, emptyList(), i.toLong(), null)

    @Test fun systemPromptFirstAndMemoryIncluded() {
        val facts = listOf(MemoryFact("f", "Prefers Roman Urdu", true, 0))
        val out = builder.build(conv, listOf(msg(1, Role.USER, "hi")), facts, AppSettings(), caps)
        assertEquals(Role.SYSTEM, out.first().role)
        assertTrue(out.first().text.contains("Prefers Roman Urdu"))
        assertEquals(Role.USER, out[1].role)
    }

    @Test fun dropsFailedAssistantMessages() {
        val history = listOf(
            msg(1, Role.USER, "a"),
            msg(2, Role.ASSISTANT, "broken", MessageStatus.ERROR),
            msg(3, Role.USER, "b"),
        )
        val out = builder.build(conv, history, emptyList(), AppSettings(), caps)
        assertEquals(listOf("a", "b"), out.drop(1).map { it.text })
    }

    @Test fun trimsOldestMessagesToFitContext() {
        val long = "x".repeat(900)
        val history = (1..10).map { msg(it, if (it % 2 == 1) Role.USER else Role.ASSISTANT, long) }
        val s = AppSettings(contextWindow = 1024, maxNewTokens = 256)
        val out = builder.build(conv, history, emptyList(), s, caps)
        assertTrue(out.size < 11)
        assertEquals(Role.USER, out[1].role)
    }

    @Test fun alwaysKeepsLatestUserMessage() {
        val history = listOf(msg(1, Role.USER, "y".repeat(20000)))
        val out = builder.build(conv, history, emptyList(), AppSettings(), caps)
        assertEquals(2, out.size)
    }
}
