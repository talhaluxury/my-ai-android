package com.myai.core.domain

/**
 * Last line of defence for the personal memory: text that looks like a secret or an identity/payment number is
 * refused, even when the user types it themselves. Nothing is ever saved automatically; this only guards the
 * explicit "save to memory" paths. It is heuristic, so it errs on the side of refusing.
 */
object SensitiveInfoDetector {

    private val cardCandidate = Regex("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)")
    private val cnic = Regex("(?<!\\d)\\d{5}-\\d{7}-\\d(?!\\d)")
    private val ssn = Regex("(?<!\\d)\\d{3}-\\d{2}-\\d{4}(?!\\d)")
    private val thirteenDigits = Regex("(?<!\\d)\\d{13}(?!\\d)")
    private val iban = Regex("\\b[A-Z]{2}\\d{2}[A-Z0-9]{11,30}\\b")
    private val secretWord =
        "password|passcode|passwd|pwd|pin|otp|cvv|cvc|secret|token|api[ _-]?key|seed phrase|recovery phrase|" +
            "پاس ورڈ|پاسورڈ|پن"
    private val secretWithIs =
        Regex("(?i)(?<![\\p{L}\\p{N}])(?:$secretWord)(?![\\p{L}\\p{N}])\\s*(?:is|are|:|=|ہے|hai)\\s*\\S{3,}")
    private val secretWithDigits =
        Regex("(?i)(?<![\\p{L}\\p{N}])(?:$secretWord)(?![\\p{L}\\p{N}])\\s+\\S*\\d\\S*")
    private val keyPatterns = listOf(
        Regex("sk-[A-Za-z0-9_-]{20,}"),
        Regex("gh[pousr]_[A-Za-z0-9]{30,}"),
        Regex("AKIA[0-9A-Z]{16}"),
        Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
        Regex("eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\."),
    )

    /** Returns a short, user-facing reason when [text] looks sensitive, or null when it looks fine. */
    fun check(text: String): String? {
        if (keyPatterns.any { it.containsMatchIn(text) }) return "an access key or secret token"
        if (secretWithIs.containsMatchIn(text) || secretWithDigits.containsMatchIn(text)) {
            return "a password, PIN or one-time code"
        }
        if (cardCandidate.findAll(text).any { luhnValid(it.value.filter(Char::isDigit)) }) return "a payment card number"
        if (cnic.containsMatchIn(text) || ssn.containsMatchIn(text) || thirteenDigits.containsMatchIn(text)) {
            return "an identity number"
        }
        if (iban.containsMatchIn(text)) return "a bank account number"
        return null
    }

    internal fun luhnValid(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        var sum = 0
        var double = false
        for (i in digits.indices.reversed()) {
            var d = digits[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        return sum % 10 == 0
    }
}
