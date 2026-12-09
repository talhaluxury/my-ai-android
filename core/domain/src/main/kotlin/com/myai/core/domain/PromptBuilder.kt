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

/** Builds the list of turns sent to an engine: system prompt + memory facts + trimmed history. */
class PromptBuilder @Inject constructor() {

    fun build(
        conversation: Conversation,
        history: List<Message>,
        facts: List<MemoryFact>,
        settings: AppSettings,
        capabilities: EngineCapabilities,
    ): List<ChatTurn> {
        val system = buildString {
            append(conversation.systemPrompt ?: settings.systemPrompt)
            if (facts.isNotEmpty()) {
                append("\n\nThings to remember about the user:\n")
                facts.take(MAX_FACTS).forEach { append("- ").append(it.content).append('\n') }
            }
        }.trim()

        val budget = (settings.contextWindow - settings.maxNewTokens - RESERVE_TOKENS).coerceAtLeast(MIN_BUDGET)
        var used = estimateTokens(system)

        val usable = history.filter {
            it.role != Role.SYSTEM && it.content.isNotBlank() &&
                (it.role == Role.USER || it.status == MessageStatus.COMPLETE || it.status == MessageStatus.INTERRUPTED)
        }

        val picked = ArrayDeque<ChatTurn>()
        for (m in usable.asReversed().take(settings.historyMessageLimit)) {
            val cost = estimateTokens(m.content) + PER_MESSAGE_OVERHEAD
            if (used + cost > budget && picked.isNotEmpty()) break
            used += cost
            val images = if (capabilities.supportsImages) m.attachments.map { it.localPath } else emptyList()
            picked.addFirst(ChatTurn(m.role, m.content, images))
        }
        while (picked.isNotEmpty() && picked.first().role != Role.USER) picked.removeFirst()

        return listOf(ChatTurn(Role.SYSTEM, system)) + picked
    }

    /** Conservative estimate. Arabic-script text tokenises far worse than Latin text. */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        val arabic = text.count { it.code in 0x0600..0x06FF }
        return if (arabic * 3 >= text.length) text.length + 1 else text.length / 3 + 1
    }

    private companion object {
        const val MAX_FACTS = 20
        const val RESERVE_TOKENS = 64
        const val MIN_BUDGET = 256
        const val PER_MESSAGE_OVERHEAD = 8
    }
}
