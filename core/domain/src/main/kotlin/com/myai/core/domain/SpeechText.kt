package com.myai.core.domain

/**
 * Turns a markdown reply into text that sounds right when read aloud, and cuts it into short pieces.
 * Short pieces matter for two reasons: the platform engine has an input length limit, and Android's
 * TextToSpeech cannot pause, so "pause" is implemented by stopping and later restarting at the current piece.
 * Pure Kotlin (no Android classes) so it is unit-tested on the JVM.
 */
object SpeechText {
    const val DEFAULT_MAX_CHARS = 280

    private val fencedBlock = Regex("```[\\s\\S]*?(```|\\z)")
    private val inlineCode = Regex("`([^`\\n]*)`")
    private val image = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val bareUrl = Regex("https?://\\S+")
    private val htmlTag = Regex("<[^>\\n]+>")
    private val heading = Regex("(?m)^\\s{0,3}#{1,6}\\s*")
    private val quote = Regex("(?m)^\\s*>+\\s?")
    private val bullet = Regex("(?m)^\\s*[-*+•]\\s+")
    private val tableRule = Regex("(?m)^\\s*\\|?[\\s:|-]*-[\\s:|-]*\\|?\\s*$")
    private val rule = Regex("(?m)^\\s*([-*_]\\s*){3,}$")
    private val emphasisStars = Regex("\\*+")
    private val emphasisUnderscore = Regex("(?<![\\p{L}\\p{N}])_+|_+(?![\\p{L}\\p{N}])")
    private val spaces = Regex("[ \\t\\u00A0]+")
    private val blankLines = Regex("\\n{2,}")
    private val sentenceEnd = Regex("(?<=[.!?\\u061F\\u06D4\\u2026])\\s+")

    /** Markdown to plain text. Code blocks are left out entirely: reading code aloud is noise. */
    fun toPlain(markdown: String): String {
        var t = markdown.replace("\r\n", "\n")
        t = fencedBlock.replace(t, "\n")
        t = tableRule.replace(t, "")
        t = rule.replace(t, "")
        t = image.replace(t) { it.groupValues[1] }
        t = link.replace(t) { it.groupValues[1] }
        t = inlineCode.replace(t) { it.groupValues[1] }
        t = bareUrl.replace(t, "")
        t = htmlTag.replace(t, "")
        t = heading.replace(t, "")
        t = quote.replace(t, "")
        t = bullet.replace(t, "")
        t = emphasisStars.replace(t, "")
        t = emphasisUnderscore.replace(t, "")
        t = t.replace('|', ' ')
        t = spaces.replace(t, " ")
        t = t.lines().joinToString("\n") { it.trim() }
        t = blankLines.replace(t, "\n")
        return t.trim()
    }

    /** Pieces of at most [maxChars] characters, split at sentence ends where possible. Never returns blanks. */
    fun chunks(plain: String, maxChars: Int = DEFAULT_MAX_CHARS): List<String> {
        require(maxChars >= 20) { "maxChars too small" }
        val sentences = plain.split('\n').flatMap { line -> sentenceEnd.split(line.trim()) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .flatMap { splitLong(it, maxChars) }
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (s in sentences) {
            if (cur.isNotEmpty() && cur.length + 1 + s.length > maxChars) {
                out.add(cur.toString())
                cur.setLength(0)
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    /** Convenience: markdown in, speakable pieces out. */
    fun prepare(markdown: String, maxChars: Int = DEFAULT_MAX_CHARS): List<String> = chunks(toPlain(markdown), maxChars)

    private fun splitLong(s: String, maxChars: Int): List<String> {
        if (s.length <= maxChars) return listOf(s)
        val out = ArrayList<String>()
        var rest = s
        while (rest.length > maxChars) {
            val window = rest.substring(0, maxChars)
            var cut = maxOf(window.lastIndexOf(", "), window.lastIndexOf("; "), window.lastIndexOf("، "))
            if (cut < maxChars / 3) cut = window.lastIndexOf(' ')
            if (cut < maxChars / 3) cut = maxChars - 1  // no usable break: cut inside the word
            out.add(rest.substring(0, cut + 1).trim())
            rest = rest.substring(cut + 1).trim()
        }
        if (rest.isNotEmpty()) out.add(rest)
        return out.filter { it.isNotEmpty() }
    }
}
