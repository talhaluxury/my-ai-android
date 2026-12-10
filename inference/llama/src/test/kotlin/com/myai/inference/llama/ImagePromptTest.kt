package com.myai.inference.llama

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePromptTest {
    private val m = "<__media__>"

    @Test fun noImagesLeavesTextAlone() = assertEquals("hello", ImagePrompt.content("hello", 0, m))

    @Test fun oneMarkerPerImageInFront() =
        assertEquals("$m\n$m\nwhat differs?", ImagePrompt.content("what differs?", 2, m))

    @Test fun markersTypedByTheUserAreRemoved() =
        assertEquals("$m\nhi", ImagePrompt.content("${m}hi", 1, m))

    @Test fun markerInOldTextIsStrippedEvenWithoutImages() =
        assertEquals("abc", ImagePrompt.content("a${m}bc", 0, m))

    @Test fun emptyMarkerMeansNoVisionBuild() = assertEquals("x", ImagePrompt.content("x", 3, ""))

    @Test fun visionOverheadCheck() {
        assertTrue(MemoryGuard.checkVision(500_000_000, MemoryStatus(8_000_000_000, 0)) == null)
        assertTrue(MemoryGuard.checkVision(500_000_000, MemoryStatus(8_000_000_000, 400_000_000)) != null)
        assertTrue(MemoryGuard.checkVision(100_000_000, MemoryStatus(8_000_000_000, 6_000_000_000)) == null)
    }
}
