package com.myai.inference.llama

/**
 * Applies GenerationParams.stopSequences to a stream of text chunks. A stop sequence can be split across
 * chunks, so text that might be the start of one is held back until it is confirmed or ruled out.
 * The stop sequence itself is never emitted.
 */
class StopSequenceFilter(stops: List<String>) {
    private val stops = stops.filter { it.isNotEmpty() }
    private val buffer = StringBuilder()

    var stopped: Boolean = false
        private set

    /** Returns the text that is safe to show now. */
    fun feed(chunk: String): String {
        if (stopped) return ""
        if (stops.isEmpty()) return chunk
        buffer.append(chunk)
        val s = buffer.toString()
        var cut = -1
        for (st in stops) {
            val i = s.indexOf(st)
            if (i >= 0 && (cut < 0 || i < cut)) cut = i
        }
        if (cut >= 0) {
            stopped = true
            buffer.setLength(0)
            return s.substring(0, cut)
        }
        val hold = longestPartialSuffix(s)
        buffer.setLength(0)
        buffer.append(s, s.length - hold, s.length)
        return s.substring(0, s.length - hold)
    }

    /** Call when generation ended without a stop sequence: releases any held-back text. */
    fun flush(): String {
        if (stopped) return ""
        val rest = buffer.toString()
        buffer.setLength(0)
        return rest
    }

    private fun longestPartialSuffix(s: String): Int {
        var best = 0
        for (st in stops) {
            val max = minOf(st.length - 1, s.length)
            for (len in max downTo best + 1) {
                if (s.regionMatches(s.length - len, st, 0, len)) {
                    best = len
                    break
                }
            }
        }
        return best
    }
}
