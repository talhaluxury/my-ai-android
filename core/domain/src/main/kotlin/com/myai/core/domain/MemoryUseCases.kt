package com.myai.core.domain

import javax.inject.Inject

sealed interface SaveMemoryResult {
    data object Saved : SaveMemoryResult
    data object Empty : SaveMemoryResult
    data object Duplicate : SaveMemoryResult
    data class TooLong(val maxChars: Int) : SaveMemoryResult
    data class TooMany(val max: Int) : SaveMemoryResult

    /** Refused because the text looks like [what] (a password, card number, ...). */
    data class Sensitive(val what: String) : SaveMemoryResult
}

/** Human-readable text for the UI. */
fun SaveMemoryResult.userMessage(): String = when (this) {
    SaveMemoryResult.Saved -> "Saved to memory."
    SaveMemoryResult.Empty -> "Nothing to save."
    SaveMemoryResult.Duplicate -> "That is already in memory."
    is SaveMemoryResult.TooLong -> "Too long for a memory note (max $maxChars characters)."
    is SaveMemoryResult.TooMany -> "Memory is full ($max notes). Delete one first."
    is SaveMemoryResult.Sensitive -> "Not saved: this looks like $what. MY AI never stores secrets in memory."
}

/**
 * The only way personal memory is written from the UI. Nothing here is automatic: it runs when the user taps
 * "Save to memory" or adds/edits a note in Settings.
 */
class SaveMemoryUseCase @Inject constructor(private val memory: MemoryRepository) {
    suspend operator fun invoke(text: String): SaveMemoryResult {
        val t = text.trim()
        if (t.isEmpty()) return SaveMemoryResult.Empty
        if (t.length > MAX_LENGTH) return SaveMemoryResult.TooLong(MAX_LENGTH)
        SensitiveInfoDetector.check(t)?.let { return SaveMemoryResult.Sensitive(it) }
        if (memory.hasSame(t)) return SaveMemoryResult.Duplicate
        if (memory.count() >= MAX_FACTS) return SaveMemoryResult.TooMany(MAX_FACTS)
        memory.add(t)
        return SaveMemoryResult.Saved
    }

    companion object {
        const val MAX_LENGTH = 300
        const val MAX_FACTS = 100
    }
}

class UpdateMemoryUseCase @Inject constructor(private val memory: MemoryRepository) {
    suspend operator fun invoke(id: String, text: String): SaveMemoryResult {
        val t = text.trim()
        if (t.isEmpty()) return SaveMemoryResult.Empty
        if (t.length > SaveMemoryUseCase.MAX_LENGTH) return SaveMemoryResult.TooLong(SaveMemoryUseCase.MAX_LENGTH)
        SensitiveInfoDetector.check(t)?.let { return SaveMemoryResult.Sensitive(it) }
        if (memory.hasSame(t, exceptId = id)) return SaveMemoryResult.Duplicate
        memory.update(id, t)
        return SaveMemoryResult.Saved
    }
}

/** Clears one conversation's messages and its digest; the conversation itself (title, pin, model) stays. */
class ClearConversationUseCase @Inject constructor(private val conversations: ConversationRepository) {
    suspend operator fun invoke(conversationId: String) = conversations.clearMessages(conversationId)
}
