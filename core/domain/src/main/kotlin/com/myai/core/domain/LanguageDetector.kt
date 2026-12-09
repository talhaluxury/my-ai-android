package com.myai.core.domain

import com.myai.core.model.Lang

/** Script check for Urdu plus a small word-list heuristic for Roman Urdu. */
object LanguageDetector {
    private val romanUrduWords = setOf(
        "hai", "hain", "nahi", "nahin", "kya", "kaise", "kaisay", "aap", "ap", "mujhe", "mujhay",
        "main", "mein", "mera", "meri", "ko", "ka", "ki", "ke", "se", "bhai", "acha", "achha",
        "theek", "thik", "kar", "karo", "karna", "hum", "tum", "yeh", "ye", "woh", "wo", "aur",
        "lekin", "kyun", "kyu", "kab", "kahan", "batao", "bata", "chahiye", "tha", "thi", "raha",
        "rahi", "ho", "hoga", "sakta", "sakte", "shukriya", "bohat", "bahut", "abhi", "zara",
        "kuch", "koi", "mat", "dena", "dijiye", "karein", "samajh", "naam", "kaam",
    )

    private fun isArabicScript(c: Char): Boolean =
        c.code in 0x0600..0x06FF || c.code in 0x0750..0x077F || c.code in 0xFB50..0xFDFF ||
            c.code in 0xFE70..0xFEFF

    fun detect(text: String): Lang {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return Lang.UNKNOWN
        val arabic = letters.count { isArabicScript(it) }
        if (arabic.toFloat() / letters.length >= 0.3f) return Lang.UR

        val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return Lang.UNKNOWN
        val hits = words.count { it in romanUrduWords }
        return if (hits >= 2 && hits.toFloat() / words.size >= 0.2f) Lang.ROMAN_UR else Lang.EN
    }
}
