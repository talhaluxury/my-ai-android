package com.myai.inference.llama

/** Builds the text of a chat turn that carries images. Pure, unit-tested. */
object ImagePrompt {
    /**
     * libmtmd needs exactly one media [marker] in the prompt for every image, in the same order as the image
     * files. The markers go in front of the text of the turn. A marker typed by the user (or present in an old
     * message) is removed first, otherwise the counts would not match and the request would fail.
     */
    fun content(text: String, imageCount: Int, marker: String): String {
        val clean = if (marker.isEmpty()) text else text.replace(marker, "")
        if (imageCount <= 0 || marker.isEmpty()) return clean
        return buildString {
            repeat(imageCount) { append(marker).append('\n') }
            append(clean)
        }
    }
}
