package com.myai.core.domain

import com.myai.core.inference.ChatTurn
import com.myai.core.inference.EngineCapabilities
import com.myai.core.model.AppSettings
import com.myai.core.model.Conversation
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.Role
import javax.inject.Inject

/** Result of [PromptBuilder.plan]: what to send to the engine and what to persist afterwards. */
data class ContextPlan(
    val turns: List<ChatTurn>,
    /** Context window actually used: the smaller of the user's setting and the model's limit. */
    val windowTokens: Int,
    /** Digest of the messages that were left out of [turns] (null if nothing was left out). */
    val summary: String?,
    val summarizedUpTo: Long,
    /** True when [summary]/[summarizedUpTo] differ from what the conversation row already holds. */
    val summaryChanged: Boolean,
    val droppedMessages: Int,
    val recalledMessages: Int,
    val factsUsed: Int,
    val latestMessageTruncated: Boolean,
    val estimatedTokens: Int,
)

/**
 * Builds the turns sent to an engine, always inside the model's context budget:
 *
 *   system prompt + relevant memory facts + [digest of old messages] + [relevant old messages] + recent history
 *
 * Every section has its own share of the budget, so no single part (a giant system prompt, a pasted essay, a
 * huge memory list) can overflow the context window. The newest user message is always kept (cut in the middle
 * if it alone is too large). Pure function: no I/O, no logging of message text.
 */
class PromptBuilder @Inject constructor() {

    fun build(
        conversation: Conversation,
        history: List<Message>,
        facts: List<MemoryFact>,
        settings: AppSettings,
        capabilities: EngineCapabilities,
    ): List<ChatTurn> = plan(conversation, history, facts, settings, capabilities).turns

    fun plan(
        conversation: Conversation,
        history: List<Message>,
        facts: List<MemoryFact>,
        settings: AppSettings,
        capabilities: EngineCapabilities,
    ): ContextPlan {
        val window = effectiveWindow(settings, capabilities)

        val usable = history.filter {
            it.role != Role.SYSTEM && it.content.isNotBlank() &&
                (it.role == Role.USER || it.status == MessageStatus.COMPLETE || it.status == MessageStatus.INTERRUPTED)
        }
        // Images cost context too: reserve an estimate for the ones that will be sent so the text history is
        // trimmed to leave room for them (the real count depends on the model and is only known to the engine).
        val imageMessageIndex = if (capabilities.supportsImages) usable.indexOfLast { it.attachments.isNotEmpty() } else -1
        val imageCount = if (imageMessageIndex >= 0) usable[imageMessageIndex].attachments.size.coerceAtMost(MAX_IMAGES_PER_MESSAGE) else 0
        val budget = (window - settings.maxNewTokens - RESERVE_TOKENS - imageCount * IMAGE_TOKEN_ESTIMATE)
            .coerceAtLeast(MIN_BUDGET)
        val query = usable.lastOrNull { it.role == Role.USER }?.content.orEmpty()
        val queryTerms = TextRelevance.terms(query)

        val prompt = TokenEstimator.truncateToTokens(
            conversation.systemPrompt ?: settings.systemPrompt,
            share(budget, PROMPT_SHARE, 64),
        )
        val factLines = selectFacts(facts, queryTerms, share(budget, FACTS_SHARE, 48))
        val fixedTokens = TokenEstimator.estimate(prompt) +
            factLines.sumOf { TokenEstimator.estimate(it) + FACT_OVERHEAD } + SECTION_OVERHEAD

        // 1st pass: does the whole (limited) history fit with nothing but prompt + facts?
        var chosen = chooseWindow(usable, budget - fixedTokens, settings.historyMessageLimit, capabilities)
        var firstIndex = chosen.firstIndex
        var summary: String? = null
        var upTo = conversation.summarizedUpTo
        var changed = false
        var recalled: List<String> = emptyList()

        if (firstIndex > 0) {
            // Something is left out: reserve room for the digest and for recalled messages, then re-pick.
            val summaryCap = share(budget, SUMMARY_SHARE, 48)
            val recallCap = share(budget, RECALL_SHARE, 40)
            chosen = chooseWindow(
                usable, budget - fixedTokens - summaryCap - recallCap - SECTION_OVERHEAD,
                settings.historyMessageLimit, capabilities,
            )
            firstIndex = chosen.firstIndex
            val dropped = usable.subList(0, firstIndex)
            if (dropped.isNotEmpty()) {
                val windowStart = usable[firstIndex].createdAt
                val valid = !conversation.summary.isNullOrBlank() &&
                    conversation.summarizedUpTo in 1 until windowStart
                val newly = if (valid) dropped.filter { it.createdAt > conversation.summarizedUpTo } else dropped
                summary = ExtractiveSummarizer.merge(if (valid) conversation.summary else null, newly, summaryCap)
                upTo = dropped.last().createdAt
                changed = summary != conversation.summary || upTo != conversation.summarizedUpTo
                recalled = recall(dropped, queryTerms, recallCap)
            }
        }

        val system = buildString {
            append(prompt)
            if (factLines.isNotEmpty()) {
                append("\n\nThings to remember about the user:\n")
                factLines.forEach { append("- ").append(it).append('\n') }
            }
            if (!summary.isNullOrBlank()) {
                append("\n\nCondensed notes on the earlier part of this conversation (may be incomplete):\n")
                append(summary).append('\n')
            }
            if (recalled.isNotEmpty()) {
                append("\n\nEarlier messages that may be relevant:\n")
                recalled.forEach { append("- ").append(it).append('\n') }
            }
        }.trim()

        val turns = ArrayList<ChatTurn>(chosen.items.size + 1)
        turns.add(ChatTurn(Role.SYSTEM, system))
        // Only the newest image-bearing message keeps its pictures: follow-up questions about "the photo" still
        // work, but older pictures are not re-encoded on every turn (each one costs seconds of CPU time).
        val imageMessageId = if (imageMessageIndex >= 0) usable[imageMessageIndex].id else null
        chosen.items.forEach { (m, text) ->
            val images = if (m.id == imageMessageId && m.role == Role.USER) {
                m.attachments.take(MAX_IMAGES_PER_MESSAGE).map { it.localPath }
            } else {
                emptyList()
            }
            turns.add(ChatTurn(m.role, text, images))
        }
        val estimated = turns.sumOf { TokenEstimator.estimate(it.text) + PER_MESSAGE_OVERHEAD + it.imagePaths.size * IMAGE_TOKEN_ESTIMATE }

        return ContextPlan(
            turns = turns,
            windowTokens = window,
            summary = summary,
            summarizedUpTo = if (summary == null) conversation.summarizedUpTo else upTo,
            summaryChanged = changed,
            droppedMessages = firstIndex,
            recalledMessages = recalled.size,
            factsUsed = factLines.size,
            latestMessageTruncated = chosen.truncated,
            estimatedTokens = estimated,
        )
    }

    /** Conservative estimate. Kept here for callers written before [TokenEstimator] existed. */
    fun estimateTokens(text: String): Int = TokenEstimator.estimate(text)

    // ---------------------------------------------------------------------------------------------

    private class Chosen(val items: List<Pair<Message, String>>, val firstIndex: Int, val truncated: Boolean)

    /**
     * Picks a contiguous tail of [usable] that starts with a user message. The newest user message (and any
     * reply after it) is mandatory; older messages are added newest-first while they fit [avail] tokens and
     * the message limit. [Chosen.firstIndex] is the index in [usable] of the first picked message.
     */
    private fun chooseWindow(
        usable: List<Message>,
        avail: Int,
        messageLimit: Int,
        caps: EngineCapabilities,
    ): Chosen {
        val pivot = usable.indexOfLast { it.role == Role.USER }
        if (pivot < 0) return Chosen(emptyList(), usable.size, false)

        val picked = ArrayDeque<Pair<Message, String>>()
        var used = 0
        var truncated = false
        for (i in usable.lastIndex downTo pivot) {
            val m = usable[i]
            var text = m.content
            var cost = TokenEstimator.estimate(text) + PER_MESSAGE_OVERHEAD
            val remaining = avail - used
            if (cost > remaining) {
                text = TokenEstimator.truncateToTokens(text, (remaining - PER_MESSAGE_OVERHEAD).coerceAtLeast(MIN_LATEST_TOKENS))
                cost = TokenEstimator.estimate(text) + PER_MESSAGE_OVERHEAD
                truncated = true
            }
            used += cost
            picked.addFirst(m to text)
        }
        var first = pivot
        var count = picked.size
        var i = pivot - 1
        while (i >= 0 && count < messageLimit) {
            val m = usable[i]
            val cost = TokenEstimator.estimate(m.content) + PER_MESSAGE_OVERHEAD
            if (used + cost > avail) break
            used += cost
            picked.addFirst(m to m.content)
            first = i
            count++
            i--
        }
        // A reply must never open the history: drop leading assistant messages.
        while (picked.isNotEmpty() && picked.first().first.role != Role.USER) {
            picked.removeFirst()
            first++
        }
        return Chosen(picked.toList(), first, truncated)
    }

    /** Keeps all facts when they fit; otherwise keeps the ones sharing words with the question, then the newest. */
    private fun selectFacts(facts: List<MemoryFact>, queryTerms: Set<String>, capTokens: Int): List<String> {
        val live = facts.filter { it.enabled && it.content.isNotBlank() }.take(MAX_FACTS_CONSIDERED)
        fun cost(f: MemoryFact) = TokenEstimator.estimate(f.content) + FACT_OVERHEAD
        if (live.sumOf { cost(it) } <= capTokens && live.size <= MAX_FACTS) return live.map { it.content.trim() }

        val ranked = live.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<MemoryFact>> { TextRelevance.overlap(queryTerms, TextRelevance.terms(it.value.content)) }
                    .thenByDescending { it.value.updatedAt },
            )
        val keep = ArrayList<IndexedValue<MemoryFact>>()
        var used = 0
        for (f in ranked) {
            if (keep.size >= MAX_FACTS) break
            val c = cost(f.value)
            if (used + c > capTokens) continue
            used += c
            keep.add(f)
        }
        return keep.sortedBy { it.index }.map { it.value.content.trim() }
    }

    /** Up to [MAX_RECALLED] dropped messages that share enough words with the new question. */
    private fun recall(dropped: List<Message>, queryTerms: Set<String>, capTokens: Int): List<String> {
        if (queryTerms.isEmpty()) return emptyList()
        val need = TextRelevance.requiredOverlap(queryTerms.size)
        val scored = dropped.takeLast(MAX_SCANNED).mapNotNull { m ->
            val hit = TextRelevance.overlap(queryTerms, TextRelevance.terms(m.content.take(SCAN_CHARS)))
            if (hit >= need) Triple(m, hit, m.createdAt) else null
        }.sortedWith(compareByDescending<Triple<Message, Int, Long>> { it.second }.thenByDescending { it.third })

        val out = ArrayList<Pair<Long, String>>()
        var used = 0
        for ((m, _, at) in scored) {
            if (out.size >= MAX_RECALLED) break
            val line = (if (m.role == Role.USER) "You: " else "AI: ") + TokenEstimator.oneLine(m.content, RECALL_LINE_CHARS)
            val c = TokenEstimator.estimate(line) + FACT_OVERHEAD
            if (used + c > capTokens) continue
            used += c
            out.add(at to line)
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    private fun effectiveWindow(settings: AppSettings, caps: EngineCapabilities): Int {
        val wanted = settings.contextWindow.coerceAtLeast(MIN_WINDOW)
        return if (caps.maxContext > 0) minOf(wanted, caps.maxContext).coerceAtLeast(MIN_WINDOW) else wanted
    }

    private fun share(budget: Int, percent: Int, minimum: Int): Int = maxOf(budget * percent / 100, minimum)

    companion object {
        const val MIN_WINDOW = 512

        /** Images sent with one message (more would not fit a phone's context window anyway). */
        const val MAX_IMAGES_PER_MESSAGE = 4

        /** Rough number of context tokens one image takes (about 64 to 1000 depending on the model). */
        const val IMAGE_TOKEN_ESTIMATE = 576
        private const val RESERVE_TOKENS = 64
        private const val MIN_BUDGET = 256
        private const val PER_MESSAGE_OVERHEAD = 8
        private const val FACT_OVERHEAD = 4
        private const val SECTION_OVERHEAD = 40
        private const val MIN_LATEST_TOKENS = 64
        private const val PROMPT_SHARE = 35
        private const val FACTS_SHARE = 20
        private const val SUMMARY_SHARE = 12
        private const val RECALL_SHARE = 8
        private const val MAX_FACTS = 20
        private const val MAX_FACTS_CONSIDERED = 200
        private const val MAX_RECALLED = 3
        private const val MAX_SCANNED = 300
        private const val SCAN_CHARS = 1_000
        private const val RECALL_LINE_CHARS = 220
    }
}
