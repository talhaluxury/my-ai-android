package com.myai.core.domain

import com.myai.core.model.Lang
import com.myai.core.model.MemoryFact
import com.myai.core.model.Message
import com.myai.core.model.MessageStatus
import com.myai.core.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveInfoDetectorTest {
    @Test fun plainPreferencesAreFine() {
        assertNull(SensitiveInfoDetector.check("I prefer Roman Urdu and short answers"))
        assertNull(SensitiveInfoDetector.check("My password manager is Bitwarden"))
        assertNull(SensitiveInfoDetector.check("I live in Lahore and work as a nurse"))
    }

    @Test fun secretsAreRefused() {
        assertNotNull(SensitiveInfoDetector.check("my password is hunter2xyz"))
        assertNotNull(SensitiveInfoDetector.check("ATM pin 4821"))
        assertNotNull(SensitiveInfoDetector.check("OTP: 123456"))
        assertNotNull(SensitiveInfoDetector.check("key sk-abcdefghijklmnopqrstuvwxyz123456"))
        assertNotNull(SensitiveInfoDetector.check("-----BEGIN RSA PRIVATE KEY-----"))
    }

    @Test fun numbersAreRefused() {
        assertNotNull(SensitiveInfoDetector.check("card 4111 1111 1111 1111"))      // Luhn-valid test number
        assertNotNull(SensitiveInfoDetector.check("CNIC 35202-1234567-1"))
        assertNotNull(SensitiveInfoDetector.check("IBAN PK36SCBL0000001123456702"))
        assertNull(SensitiveInfoDetector.check("order 1234 5678 9012 3456"))         // fails Luhn
    }

    @Test fun luhn() {
        assertTrue(SensitiveInfoDetector.luhnValid("4111111111111111"))
        assertFalse(SensitiveInfoDetector.luhnValid("4111111111111112"))
    }
}

class TextRelevanceTest {
    @Test fun termsDropStopWordsAndShortWords() {
        val t = TextRelevance.terms("What is the Biscuit's age, hai?")
        assertTrue("biscuit" in t)
        assertFalse("the" in t)
        assertFalse("is" in t)
        assertFalse("hai" in t)
    }

    @Test fun urduWordsAreKept() {
        val t = TextRelevance.terms("میرا کتا بسکٹ ہے")
        assertTrue("بسکٹ" in t)
        assertFalse("ہے" in t)
    }

    @Test fun requiredOverlapScalesWithQuerySize() {
        assertEquals(1, TextRelevance.requiredOverlap(1))
        assertEquals(2, TextRelevance.requiredOverlap(5))
    }
}

class TokenEstimatorTest {
    @Test fun truncationKeepsHeadAndTail() {
        val t = "A".repeat(500) + "B".repeat(500)
        val out = TokenEstimator.truncateToTokens(t, 100)
        assertTrue(out.startsWith("A"))
        assertTrue(out.endsWith("B"))
        assertTrue(out.length <= 300)
        assertTrue(out.contains("[…]"))
    }

    @Test fun shortTextUnchangedAndSurrogatesNotSplit() {
        assertEquals("hi", TokenEstimator.truncateToTokens("hi", 10))
        val emoji = "😀".repeat(400)
        val out = TokenEstimator.truncateToTokens(emoji, 50)
        out.forEachIndexed { i, c ->
            if (c.isHighSurrogate()) assertTrue(i + 1 < out.length && out[i + 1].isLowSurrogate())
            if (c.isLowSurrogate()) assertTrue(i > 0 && out[i - 1].isHighSurrogate())
        }
    }
}

class ExtractiveSummarizerTest {
    private fun m(i: Int, role: Role, text: String) =
        Message("m$i", "c", role, text, MessageStatus.COMPLETE, null, Lang.EN, emptyList(), i.toLong(), null)

    @Test fun linesAreLabelledAndShort() {
        val s = ExtractiveSummarizer.merge(null, listOf(m(1, Role.USER, "x ".repeat(500)), m(2, Role.ASSISTANT, "ok")), 500)!!
        val lines = s.lines()
        assertTrue(lines[0].startsWith("User: "))
        assertTrue(lines[0].length < 200)
        assertEquals("AI: ok", lines[1])
    }

    @Test fun growthIsBoundedAndOldestLinesGoFirst() {
        var s: String? = null
        for (i in 1..200) s = ExtractiveSummarizer.merge(s, listOf(m(i, Role.USER, "topic number $i " + "w ".repeat(30))), 120)
        assertTrue(TokenEstimator.estimate(s!!) <= 120)
        assertTrue(s.startsWith(ExtractiveSummarizer.OMITTED_MARKER))
        assertTrue(s.contains("number 200"))
        assertFalse(s.contains("number 1 "))
    }

    @Test fun nothingToSummariseGivesNull() {
        assertNull(ExtractiveSummarizer.merge(null, emptyList(), 100))
    }
}

class MemoryUseCaseTest {
    private class FakeMemory : MemoryRepository {
        val items = mutableListOf<MemoryFact>()
        override fun observeFacts(): Flow<List<MemoryFact>> = MutableStateFlow(items.toList())
        override suspend fun getEnabled() = items.filter { it.enabled }
        override suspend fun add(content: String) { items.add(MemoryFact("id${items.size}", content, true, 0)) }
        override suspend fun update(id: String, content: String) {
            val i = items.indexOfFirst { it.id == id }
            if (i >= 0) items[i] = items[i].copy(content = content)
        }
        override suspend fun count() = items.size
        override suspend fun hasSame(content: String, exceptId: String) =
            items.any { it.id != exceptId && it.content.equals(content, ignoreCase = true) }
        override suspend fun setEnabled(id: String, enabled: Boolean) {}
        override suspend fun delete(id: String) { items.removeAll { it.id == id } }
        override suspend fun deleteAll() { items.clear() }
    }

    @Test fun savesNormalNoteAndRejectsDuplicate() = runBlocking {
        val repo = FakeMemory()
        val save = SaveMemoryUseCase(repo)
        assertEquals(SaveMemoryResult.Saved, save("  I prefer short answers  "))
        assertEquals("I prefer short answers", repo.items.single().content)
        assertEquals(SaveMemoryResult.Duplicate, save("i prefer SHORT answers"))
    }

    @Test fun refusesSecretsEmptyAndTooLong() = runBlocking {
        val repo = FakeMemory()
        val save = SaveMemoryUseCase(repo)
        assertTrue(save("my password is abc12345") is SaveMemoryResult.Sensitive)
        assertEquals(SaveMemoryResult.Empty, save("   "))
        assertTrue(save("x".repeat(301)) is SaveMemoryResult.TooLong)
        assertTrue(repo.items.isEmpty())
    }

    @Test fun capsTheNumberOfNotes() = runBlocking {
        val repo = FakeMemory()
        val save = SaveMemoryUseCase(repo)
        repeat(SaveMemoryUseCase.MAX_FACTS) { assertEquals(SaveMemoryResult.Saved, save("note $it")) }
        assertTrue(save("one more") is SaveMemoryResult.TooMany)
    }

    @Test fun editChecksTheSameRules() = runBlocking {
        val repo = FakeMemory()
        SaveMemoryUseCase(repo)("likes tea")
        val id = repo.items.single().id
        val update = UpdateMemoryUseCase(repo)
        assertEquals(SaveMemoryResult.Saved, update(id, "likes green tea"))
        assertEquals("likes green tea", repo.items.single().content)
        assertTrue(update(id, "pin 9876") is SaveMemoryResult.Sensitive)
        assertEquals("likes green tea", repo.items.single().content)
    }
}
