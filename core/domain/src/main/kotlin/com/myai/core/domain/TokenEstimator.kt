package com.myai.core.domain

/** Conservative, dependency-free token estimates. Real tokenisation happens inside the engine. */
object TokenEstimator {

    private const val TRUNCATION_MARK = "\n[…]\n"

    /** Arabic-script text (Urdu) tokenises far worse than Latin text, so it is counted ~1 token per char. */
    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        return if (isArabicHeavy(text)) text.length + 1 else text.length / 3 + 1
    }

    /**
     * Shortens [text] to roughly [maxTokens] by keeping its beginning and its end and replacing the middle
     * with a marker. Returns [text] unchanged when it already fits. Never splits a surrogate pair.
     */
    fun truncateToTokens(text: String, maxTokens: Int): String {
        val charsPerToken = if (isArabicHeavy(text)) 1 else 3
        val maxChars = maxTokens.coerceAtLeast(1) * charsPerToken
        if (text.length <= maxChars) return text
        val room = (maxChars - TRUNCATION_MARK.length).coerceAtLeast(0)
        val headLen = room * 6 / 10
        val tailLen = room - headLen
        var head = text.substring(0, headLen)
        if (head.isNotEmpty() && head.last().isHighSurrogate()) head = head.dropLast(1)
        var tail = text.substring(text.length - tailLen)
        if (tail.isNotEmpty() && tail.first().isLowSurrogate()) tail = tail.drop(1)
        return head + TRUNCATION_MARK + tail
    }

    /** Collapses whitespace and cuts at [limit] chars (at a word boundary when one is close), adding "…". */
    fun oneLine(text: String, limit: Int): String {
        val flat = text.trim().replace(Regex("\\s+"), " ")
        if (flat.length <= limit) return flat
        var cut = flat.substring(0, limit)
        val space = cut.lastIndexOf(' ')
        if (space >= limit - 30 && space > 0) cut = cut.substring(0, space)
        if (cut.isNotEmpty() && cut.last().isHighSurrogate()) cut = cut.dropLast(1)
        return cut.trimEnd() + "…"
    }

    private fun isArabicHeavy(text: String): Boolean {
        val arabic = text.count { it.code in 0x0600..0x06FF }
        return arabic * 3 >= text.length
    }
}
