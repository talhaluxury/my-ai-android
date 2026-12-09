package com.myai.core.domain

import com.myai.core.common.safeSummary
import com.myai.core.common.titleFromPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommonUtilsTest {
    @Test fun emptyPromptGivesDefaultTitle() = assertEquals("New chat", titleFromPrompt("   \n  "))

    @Test fun shortPromptIsKeptAndWhitespaceCollapsed() =
        assertEquals("Hello big world", titleFromPrompt("  Hello   big\nworld "))

    @Test fun longPromptIsTruncatedWithEllipsis() {
        val t = titleFromPrompt("a".repeat(100), maxChars = 40)
        assertTrue(t.endsWith("…"))
        assertEquals(41, t.length)
    }

    @Test fun safeSummaryKeepsClassNamesButNotMessages() {
        val e = IllegalStateException("secret chat text", RuntimeException("inner secret"))
        val s = e.safeSummary()
        assertTrue(s.startsWith("java.lang.IllegalStateException"))
        assertTrue(s.contains("Caused by: java.lang.RuntimeException"))
        assertFalse(s.contains("secret"))
    }

    @Test fun safeSummaryLimitsFrames() {
        val s = RuntimeException("x").safeSummary(maxFrames = 2)
        assertTrue(s.lines().count { it.trimStart().startsWith("at ") } <= 2)
    }
}
