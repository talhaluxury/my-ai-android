package com.myai.inference.llama

import com.myai.core.inference.InferenceError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopSequenceFilterTest {
    private fun run(stops: List<String>, vararg chunks: String): Pair<String, Boolean> {
        val f = StopSequenceFilter(stops)
        val out = StringBuilder()
        for (c in chunks) {
            out.append(f.feed(c))
            if (f.stopped) break
        }
        out.append(f.flush())
        return out.toString() to f.stopped
    }

    @Test fun noStopsPassesEverythingThrough() = assertEquals("Hello world" to false, run(emptyList(), "Hello ", "world"))

    @Test fun cutsAtStopInsideOneChunk() = assertEquals("Hello " to true, run(listOf("<END>"), "Hello <END>more"))

    @Test fun cutsAtStopSplitAcrossChunks() = assertEquals("Hello " to true, run(listOf("<END>"), "Hello <", "EN", "D>tail"))

    @Test fun releasesHeldBackTextWhenItTurnsOutNotToBeAStop() =
        assertEquals("a <EN x" to false, run(listOf("<END>"), "a <", "EN", " x"))

    @Test fun flushReleasesPartialPrefixAtEndOfStream() = assertEquals("abc<EN" to false, run(listOf("<END>"), "abc<EN"))

    @Test fun earliestStopWins() = assertEquals("x" to true, run(listOf("zz", "yy"), "xyyzz"))

    @Test fun emptyStopStringsAreIgnored() = assertEquals("abc" to false, run(listOf(""), "abc"))

    @Test fun nothingIsEmittedAfterStop() {
        val f = StopSequenceFilter(listOf("!"))
        assertEquals("a", f.feed("a!b"))
        assertEquals("", f.feed("more"))
        assertEquals("", f.flush())
    }
}

class MemoryGuardTest {
    private val meta = ModelMeta(
        nCtxTrain = 8192, nLayer = 24, nEmbd = 2048, nHead = 16, nHeadKv = 8,
        sizeBytes = 1_500_000_000, nParams = 1_500_000_000,
    )
    private val gb = 1_000_000_000L

    @Test fun kvCacheFollowsTheFormula() {
        // 2 (K,V) x 2 bytes x 24 layers x 2048 ctx x (2048/16*8 = 1024)
        assertEquals(2L * 2 * 24 * 2048 * 1024, MemoryGuard.kvCacheBytes(meta, 2048))
    }

    @Test fun kvCacheContextIsCappedAtTrainingLength() =
        assertEquals(MemoryGuard.kvCacheBytes(meta, 8192), MemoryGuard.kvCacheBytes(meta, 100_000))

    @Test fun kvCacheIsZeroWhenMetaIsUnknown() = assertEquals(0L, MemoryGuard.kvCacheBytes(meta.copy(nHead = 0), 2048))

    @Test fun refusesFileLargerThanThreeQuartersOfRam() {
        assertNotNull(MemoryGuard.checkModelFile(5 * gb, MemoryStatus(6 * gb, 3 * gb)))
        assertNull(MemoryGuard.checkModelFile(2 * gb, MemoryStatus(6 * gb, 3 * gb)))
    }

    @Test fun unknownMemoryNeverBlocks() {
        assertNull(MemoryGuard.checkModelFile(50 * gb, MemoryStatus(0, 0)))
        assertNull(MemoryGuard.checkContext(meta, 2048, MemoryStatus(0, 0), modelAlreadyInMemory = false))
    }

    @Test fun loadTimeCheckCountsWeightsButGenerationTimeCheckDoesNot() {
        val mem = MemoryStatus(6 * gb, 1_200_000_000) // enough for KV + overhead, not for the 1.5 GB weights too
        assertNotNull(MemoryGuard.checkContext(meta, 2048, mem, modelAlreadyInMemory = false))
        assertNull(MemoryGuard.checkContext(meta, 2048, mem, modelAlreadyInMemory = true))
    }

    @Test fun messageSuggestsHowToFixIt() {
        val msg = MemoryGuard.checkContext(meta, 8192, MemoryStatus(6 * gb, 500_000_000), false)
        assertTrue(msg!!.contains("context size") && msg.contains("smaller model"))
    }

    @Test fun threadsAreClampedToCoreCount() {
        assertEquals(1, MemoryGuard.effectiveThreads(0, 8))
        assertEquals(4, MemoryGuard.effectiveThreads(4, 8))
        assertEquals(2, MemoryGuard.effectiveThreads(16, 2))
        assertEquals(1, MemoryGuard.effectiveThreads(4, 0))
    }
}

class NativeErrorMapperTest {
    private fun map(code: Int, msg: String = "") = NativeErrorMapper.toInferenceError(NativeError(code, msg))

    @Test fun promptTooLong() = assertTrue(map(NativeCodes.PROMPT_TOO_LONG, "9000 tokens") is InferenceError.Unsupported)

    @Test fun outOfMemoryCodeKeepsDetail() {
        val e = map(NativeCodes.OUT_OF_MEMORY, "context too big") as InferenceError.OutOfMemory
        assertEquals("context too big", e.detail)
    }

    @Test fun invalidModelIsUnsupported() = assertTrue(map(NativeCodes.INVALID_MODEL, "not GGUF") is InferenceError.Unsupported)

    @Test fun llamaLogTextAboutMemoryIsRecognised() =
        assertTrue(map(NativeCodes.FAILED, "ggml_backend_cpu_buffer_type_alloc_buffer: failed to allocate buffer") is InferenceError.OutOfMemory)

    @Test fun unknownArchitectureGetsAnActionableMessage() {
        val e = map(NativeCodes.FAILED, "error loading model: unknown model architecture: 'foo'")
        assertTrue(e is InferenceError.Unsupported)
        assertFalse((e as InferenceError.Unsupported).detail.contains("foo"))
    }

    @Test fun otherFailuresKeepTheirText() = assertEquals(InferenceError.Unknown("weird"), map(NativeCodes.FAILED, "weird"))

    @Test fun blankFailureStillGivesAMessage() = assertTrue((map(NativeCodes.FAILED) as InferenceError.Unknown).detail.isNotBlank())
}
