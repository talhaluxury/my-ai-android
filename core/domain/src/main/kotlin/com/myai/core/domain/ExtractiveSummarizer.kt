package com.myai.core.domain

import com.myai.core.model.Message
import com.myai.core.model.Role

/**
 * Builds the digest of old messages that no longer fit the context window.
 *
 * It is *extractive*: each message becomes one short line (who said it + its first words). It does not call the
 * model, so it costs no RAM or battery and cannot fail or hallucinate. The digest is bounded: when it grows past
 * its token budget the oldest lines are dropped and an "omitted" marker is kept.
 */
object ExtractiveSummarizer {
    const val OMITTED_MARKER = "(older details omitted)"
    private const val USER_LINE_CHARS = 160
    private const val AI_LINE_CHARS = 120

    fun line(m: Message): String {
        val user = m.role == Role.USER
        return (if (user) "User: " else "AI: ") + TokenEstimator.oneLine(m.content, if (user) USER_LINE_CHARS else AI_LINE_CHARS)
    }

    /** Appends [newlyDropped] to [existing] and trims the result to [maxTokens]. Null when there is nothing. */
    fun merge(existing: String?, newlyDropped: List<Message>, maxTokens: Int): String? {
        val lines = ArrayList<String>()
        var omitted = false
        existing?.lineSequence()?.forEach { l ->
            when {
                l.isBlank() -> Unit
                l == OMITTED_MARKER -> omitted = true
                else -> lines.add(l)
            }
        }
        newlyDropped.filter { it.content.isNotBlank() && it.role != Role.SYSTEM }.forEach { lines.add(line(it)) }
        if (lines.isEmpty()) return null

        fun render() = (if (omitted) OMITTED_MARKER + "\n" else "") + lines.joinToString("\n")
        while (lines.size > 1 && TokenEstimator.estimate(render()) > maxTokens) {
            lines.removeAt(0)
            omitted = true
        }
        val out = render()
        return if (TokenEstimator.estimate(out) > maxTokens) TokenEstimator.truncateToTokens(out, maxTokens) else out
    }
}
