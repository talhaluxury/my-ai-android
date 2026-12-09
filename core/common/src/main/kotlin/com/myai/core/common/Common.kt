package com.myai.core.common

import java.util.UUID

object Ids {
    fun new(): String = UUID.randomUUID().toString()
}

/** Builds a short chat title from the first user message. */
fun titleFromPrompt(text: String, maxChars: Int = 40): String {
    val oneLine = text.trim().replace(Regex("\\s+"), " ")
    if (oneLine.isEmpty()) return "New chat"
    return if (oneLine.length <= maxChars) oneLine else oneLine.take(maxChars).trimEnd() + "…"
}
