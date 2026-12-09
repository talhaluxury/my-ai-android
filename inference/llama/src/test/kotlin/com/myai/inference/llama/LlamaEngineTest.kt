package com.myai.inference.llama

import com.myai.core.domain.ModelRepository
import com.myai.core.domain.SettingsRepository
import com.myai.core.inference.ChatTurn
import com.myai.core.inference.EngineState
import com.myai.core.inference.GenerationEvent
import com.myai.core.inference.GenerationParams
import com.myai.core.inference.GenerationRequest
import com.myai.core.inference.InferenceError
import com.myai.core.inference.InferenceException
import com.myai.core.model.AppSettings
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import com.myai.core.model.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Scriptable stand-in for the JNI layer. */
class FakeLlamaNative : LlamaNative {
    @Volatile var loadResult = 100L
    var meta: ModelMeta? = ModelMeta(8192, 24, 2048, 16, 8, 1_000_000_000, 1_500_000_000)
    @Volatile var error = NativeError(NativeCodes.FAILED, "")
    @Volatile var pieces: List<String> = emptyList()
    @Volatile var prefillOk = true
    @Volatile var finalStatus = NativeCodes.NONE
    @Volatile var blockPrefillUntilCancelled = false

    val loadedPaths = mutableListOf<String>()
    val freedModels = mutableListOf<Long>()
    val sessionsFreed = java.util.concurrent.atomic.AtomicInteger()
    val prefillStarted = CountDownLatch(1)
    private val cancelled = CountDownLatch(1)
    private var nextModel = 100L
    private var idx = 0

    override fun loadModel(path: String): Long {
        loadedPaths += path
        if (loadResult == 0L) return 0L
        return nextModel++
    }

    override fun freeModel(model: Long) { freedModels += model }
    override fun modelInfo(model: Long) = meta
    override fun lastError() = error
    override fun formatPrompt(model: Long, roles: List<String>, contents: List<String>) =
        roles.zip(contents).joinToString("|") { "${it.first}:${it.second}" }

    override fun createSession(model: Long, prompt: String, nCtx: Int, nThreads: Int, temperature: Float, topP: Float, seed: Int, maxNew: Int): Long {
        idx = 0
        return 7L
    }

    override fun prefill(session: Long): Boolean {
        prefillStarted.countDown()
        if (blockPrefillUntilCancelled) {
            cancelled.await(5, TimeUnit.SECONDS)
            error = NativeError(NativeCodes.CANCELLED, "CANCELLED")
            return false
        }
        return prefillOk
    }

    override fun next(session: Long): String? = pieces.getOrNull(idx++)
    override fun stats(session: Long) = intArrayOf(12, idx.coerceAtMost(pieces.size))
    override fun status(session: Long) = finalStatus
    override fun cancel(session: Long) { cancelled.countDown() }
    override fun free(session: Long) { sessionsFreed.incrementAndGet() }
}

class FakeDevice(
    var memory: MemoryStatus = MemoryStatus(8_000_000_000, 4_000_000_000),
) : DeviceInfo {
    override val supportsArm64 = true
    override val cpuCores = 8
    var trim: ((Int) -> Unit)? = null
    override fun memory() = memory
    override fun registerTrimListener(listener: (Int) -> Unit) { trim = listener }
}

class LlamaEngineTest {
    private lateinit var fileA: File
    private lateinit var fileB: File
    private val native = FakeLlamaNative()
    private val device = FakeDevice()

    private val modelDb = mutableMapOf<String, ModelInfo>()
    private val modelRepo = object : ModelRepository {
        override fun observeInstalled(): Flow<List<ModelInfo>> = flowOf(modelDb.values.toList())
        override suspend fun get(id: String) = modelDb[id]
        override suspend fun registerLocal(uri: String, mmprojUri: String?) = TODO()
        override suspend fun registerLocalFile(path: String, displayName: String?) = TODO()
        override suspend fun registerRemote(providerId: String, remoteName: String) = TODO()
        override suspend fun remove(modelId: String, deleteFiles: Boolean) = TODO()
    }
    private val settingsRepo = object : SettingsRepository {
        override val settings: Flow<AppSettings> = flowOf(AppSettings())
        override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
    }

    private fun engine() = LlamaEngine(modelRepo, settingsRepo, native, device)

    private fun model(id: String, file: File) = ModelInfo(
        id = id, displayName = id, source = ModelSource.LOCAL_GGUF, contextLength = 2048,
        supportsImages = false, languageNotes = null, sizeBytes = file.length(), license = null,
        filePath = file.absolutePath,
    )

    private fun request(modelId: String = "A", stops: List<String> = emptyList()) = GenerationRequest(
        modelId = modelId,
        turns = listOf(ChatTurn(Role.SYSTEM, "sys"), ChatTurn(Role.USER, "hi")),
        params = GenerationParams(stopSequences = stops),
    )

    @Before fun setUp() {
        fileA = File.createTempFile("modelA", ".gguf").apply { writeBytes("GGUF".toByteArray()); deleteOnExit() }
        fileB = File.createTempFile("modelB", ".gguf").apply { writeBytes("GGUF".toByteArray()); deleteOnExit() }
        modelDb["A"] = model("A", fileA)
        modelDb["B"] = model("B", fileB)
    }

    @After fun tearDown() { fileA.delete(); fileB.delete() }

    private fun waitUntil(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 3000
        while (!cond()) {
            if (System.currentTimeMillis() > end) fail("timed out waiting for $what")
            Thread.sleep(10)
        }
    }

    @Test fun streamsTokensThenDoneWithStats() = runBlocking {
        native.pieces = listOf("Hel", "lo")
        val events = engine().generate(request()).toList()
        assertEquals(listOf("Hel", "lo"), events.filterIsInstance<GenerationEvent.Token>().map { it.text })
        val done = events.last() as GenerationEvent.Done
        assertEquals(12, done.stats.promptTokens)
        assertEquals(2, done.stats.completionTokens)
        assertEquals(1, native.sessionsFreed.get())
    }

    @Test fun stopSequenceTruncatesAndStillFinishesCleanly() = runBlocking {
        native.pieces = listOf("Hello ", "wor", "ld<", "END>", "more")
        val events = engine().generate(request(stops = listOf("<END>"))).toList()
        assertEquals("Hello world", events.filterIsInstance<GenerationEvent.Token>().joinToString("") { it.text })
        assertTrue(events.last() is GenerationEvent.Done)
        assertEquals(1, native.sessionsFreed.get())
    }

    @Test fun unknownModelFails() = runBlocking {
        val events = engine().generate(request("nope")).toList()
        assertEquals(GenerationEvent.Failed(InferenceError.NoModel), events.single())
    }

    @Test fun missingFileFails() = runBlocking {
        fileA.delete()
        val failed = engine().generate(request()).toList().single() as GenerationEvent.Failed
        assertTrue(failed.error is InferenceError.Unsupported)
    }

    @Test fun loadFailureIsMappedAndStateIsError() = runBlocking {
        native.loadResult = 0L
        native.error = NativeError(NativeCodes.FAILED, "error loading model: unknown model architecture: 'x'")
        val e = engine()
        try {
            e.load("A")
            fail("expected InferenceException")
        } catch (ex: InferenceException) {
            assertTrue(ex.error is InferenceError.Unsupported)
        }
        assertTrue(e.state.value is EngineState.Error)
    }

    @Test fun modelTooLargeForPhoneIsRefusedBeforeNativeLoad() = runBlocking {
        device.memory = MemoryStatus(totalBytes = 1000, availBytes = 500)
        fileA.writeBytes(ByteArray(2000)) // larger than 75% of the 1000 "bytes" of RAM
        try {
            engine().load("A")
            fail("expected InferenceException")
        } catch (ex: InferenceException) {
            assertTrue(ex.error is InferenceError.OutOfMemory)
        }
        assertTrue("native load must not even be attempted", native.loadedPaths.isEmpty())
    }

    @Test fun lowFreeMemoryAfterLoadFreesTheModelAndReportsOom() = runBlocking {
        device.memory = MemoryStatus(8_000_000_000, 300_000_000) // less than weights + KV + overhead
        try {
            engine().load("A")
            fail("expected InferenceException")
        } catch (ex: InferenceException) {
            assertTrue(ex.error is InferenceError.OutOfMemory)
        }
        assertEquals(listOf(100L), native.freedModels)
    }

    @Test fun switchingModelsFreesThePreviousOne() = runBlocking {
        val e = engine()
        e.load("A")
        e.load("B")
        assertEquals(listOf(100L), native.freedModels)
        assertEquals(EngineState.Ready("B"), e.state.value)
    }

    @Test fun loadingTheSameModelTwiceIsANoOp() = runBlocking {
        val e = engine()
        e.load("A")
        e.load("A")
        assertEquals(1, native.loadedPaths.size)
    }

    @Test fun generateSwitchesModelsOnItsOwn() = runBlocking {
        native.pieces = listOf("ok")
        val e = engine()
        e.load("A")
        val events = e.generate(request("B")).toList()
        assertTrue(events.last() is GenerationEvent.Done)
        assertEquals(EngineState.Ready("B"), e.state.value)
    }

    @Test fun unloadReturnsToIdle() = runBlocking {
        val e = engine()
        e.load("A")
        e.unload()
        assertEquals(EngineState.Idle, e.state.value)
        assertEquals(listOf(100L), native.freedModels)
    }

    @Test fun collectorCancellationFreesTheSession() = runBlocking {
        native.pieces = List(50) { "t$it" }
        val got = engine().generate(request()).take(2).toList()
        assertEquals(2, got.size)
        waitUntil("session to be freed") { native.sessionsFreed.get() == 1 }
    }

    @Test fun cancellingDuringPromptProcessingInterruptsNativeAndFreesTheSession() = runBlocking {
        native.blockPrefillUntilCancelled = true
        val e = engine()
        val job = launch(Dispatchers.Default) { e.generate(request()).collect { } }
        assertTrue(native.prefillStarted.await(3, TimeUnit.SECONDS))
        job.cancel()
        withTimeout(5000) { job.join() }
        waitUntil("session to be freed") { native.sessionsFreed.get() == 1 }
    }

    @Test fun mutexIsReleasedAfterCancellationSoTheNextReplyWorks() = runBlocking {
        native.blockPrefillUntilCancelled = true
        val e = engine()
        val job = launch(Dispatchers.Default) { e.generate(request()).collect { } }
        native.prefillStarted.await(3, TimeUnit.SECONDS)
        job.cancel()
        withTimeout(5000) { job.join() }
        native.blockPrefillUntilCancelled = false
        native.pieces = listOf("again")
        val events = withTimeout(5000) { e.generate(request()).toList() }
        assertTrue(events.last() is GenerationEvent.Done)
    }

    @Test fun prefillFailureIsReported() = runBlocking {
        native.prefillOk = false
        native.error = NativeError(NativeCodes.PROMPT_TOO_LONG, "9000 tokens")
        val failed = engine().generate(request()).toList().single() as GenerationEvent.Failed
        assertTrue(failed.error is InferenceError.Unsupported)
        assertEquals(1, native.sessionsFreed.get())
    }

    @Test fun failureAfterSomeTokensKeepsTokensThenFails() = runBlocking {
        native.pieces = listOf("a", "b")
        native.finalStatus = NativeCodes.FAILED
        native.error = NativeError(NativeCodes.FAILED, "Generation failed (decode code 1).")
        val events = engine().generate(request()).toList()
        assertEquals(listOf("a", "b"), events.filterIsInstance<GenerationEvent.Token>().map { it.text })
        assertTrue(events.last() is GenerationEvent.Failed)
    }

    @Test fun trimMemoryUnloadsAnIdleModel() = runBlocking {
        val e = engine()
        e.load("A")
        device.trim!!.invoke(80)
        waitUntil("model to be freed") { native.freedModels == listOf(100L) }
        assertEquals(EngineState.Idle, e.state.value)
    }

    @Test fun mildTrimLevelsAreIgnored() = runBlocking {
        val e = engine()
        e.load("A")
        device.trim!!.invoke(20)
        Thread.sleep(100)
        assertTrue(native.freedModels.isEmpty())
        assertFalse(e.state.value is EngineState.Idle)
    }

    @Test fun capabilitiesReportTrainedContextCappedAtDefault() = runBlocking {
        val e = engine()
        assertEquals(8192, e.capabilities("A").maxContext)
        native.meta = native.meta!!.copy(nCtxTrain = 4096)
        e.load("A")
        assertEquals(4096, e.capabilities("A").maxContext)
    }
}
