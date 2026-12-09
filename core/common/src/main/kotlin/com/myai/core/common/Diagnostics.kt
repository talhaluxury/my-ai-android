package com.myai.core.common

/**
 * Builds a privacy-safe summary of a crash: exception class names and stack frames only.
 * Exception *messages* are deliberately left out because they can contain chat text, file names
 * or server addresses. Nothing here is ever sent anywhere; the user decides whether to share it.
 */
fun Throwable.safeSummary(maxFrames: Int = 12, maxCauses: Int = 4): String {
    val out = StringBuilder()
    var current: Throwable? = this
    var depth = 0
    val seen = HashSet<Throwable>()
    while (current != null && depth < maxCauses && seen.add(current)) {
        out.append(if (depth == 0) "" else "Caused by: ").append(current.javaClass.name).append('\n')
        current.stackTrace.take(maxFrames).forEach { out.append("    at ").append(it).append('\n') }
        current = current.cause
        depth++
    }
    return out.toString().trimEnd()
}
