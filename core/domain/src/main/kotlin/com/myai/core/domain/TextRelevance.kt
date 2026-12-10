package com.myai.core.domain

/**
 * Tiny keyword matcher used to pick *relevant* older messages and memory facts without an embedding model
 * (which would cost RAM and a second model file). Works for English, Roman Urdu and Urdu script.
 */
object TextRelevance {

    private val STOP_WORDS = setOf(
        "the", "and", "for", "are", "but", "not", "you", "with", "that", "this", "have", "from", "what", "how",
        "can", "was", "were", "will", "your", "about", "into", "they", "them", "then", "than", "been", "does",
        "did", "has", "had", "its", "who", "why", "when", "where", "which", "would", "could", "should", "there",
        "their", "please", "tell", "give", "make", "need", "want",
        "hai", "hain", "ka", "ki", "ke", "ko", "se", "mein", "main", "aur", "yeh", "woh", "kya", "kyun", "kaise",
        "nahi", "nahin", "tha", "thi", "thay", "hoga", "kar", "karo", "karna", "mujhe", "mera", "meri", "apna",
        "ہے", "ہیں", "کا", "کی", "کے", "کو", "سے", "میں", "اور", "یہ", "وہ", "کیا", "کیوں", "کیسے", "نہیں", "تھا",
        "تھی", "تھے",
    )

    /** Lower-cased distinct words (letters/digits), without stop words and one/two-letter Latin words. */
    fun terms(text: String): Set<String> {
        val out = LinkedHashSet<String>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.isNotEmpty()) {
                val w = sb.toString()
                val arabicScript = w[0].code in 0x0600..0x06FF
                val longEnough = w.length >= 3 || (arabicScript && w.length >= 2)
                if (longEnough && w !in STOP_WORDS) out.add(w)
                sb.setLength(0)
            }
        }
        for (ch in text) {
            if (ch.isLetterOrDigit()) sb.append(ch.lowercaseChar()) else flush()
        }
        flush()
        return out
    }

    fun overlap(query: Set<String>, other: Set<String>): Int = query.count { it in other }

    /** Minimum shared words for a text to count as "relevant" to a query with [queryTermCount] words. */
    fun requiredOverlap(queryTermCount: Int): Int = minOf(2, queryTermCount).coerceAtLeast(1)
}
