package com.myai.inference.llama

import com.myai.core.domain.ModelRepository
import com.myai.core.domain.SettingsRepository
import com.myai.core.inference.EngineCapabilities
import com.myai.core.inference.EngineState
import com.myai.core.inference.GenerationEvent
import com.myai.core.inference.GenerationRequest
import com.myai.core.inference.InferenceEngine
import com.myai.core.inference.InferenceError
import com.myai.core.inference.InferenceException
import com.myai.core.model.GenerationStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline engine: llama.cpp running GGUF models on the device CPU. One model is loaded at a time.
 *
 * Threading: all native calls run on one dedicated thread ("llama-inference"), serialised by [mutex]. The only
 * native call made from other threads is cancel, guarded by [Session]. Details: docs/OFFLINE_ENGINE.md.
 */
@Singleton
class LlamaEngine @Inject constructor(
    private val models: ModelRepository,
    private val settings: SettingsRepository,
    private val native: LlamaNative,
    private val device: DeviceInfo,
) : InferenceEngine {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "llama-inference").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    // Written only while [mutex] is held, on the inference thread. @Volatile because load() and
    // capabilities() peek at them from other threads.
    @Volatile private var modelPtr = 0L
    @Volatile private var loadedId: String? = null
    @Volatile private var meta: ModelMeta? = null

    // Vision projector state of the loaded model. Written only under [mutex], on the inference thread.
    // The projector is loaded lazily, on the first request that contains an image, so text-only chats with a
    // vision model do not pay its memory cost.
    @Volatile private var visionReady = false
    private var visionFailure: InferenceError? = null
    private var visionAttemptKey: String? = null

    @Volatile private var active: Session? = null

    init {
        device.registerTrimListener { level -> onTrim(level) }
    }

    override fun capabilities(modelId: String): EngineCapabilities {
        val trained = meta?.takeIf { loadedId == modelId }?.nCtxTrain?.takeIf { it > 0 }
        val max = (trained ?: DEFAULT_MAX_CONTEXT.toLong()).coerceAtMost(DEFAULT_MAX_CONTEXT.toLong()).toInt()
        // True only once the projector of this model is really loaded. Callers that must decide before the first
        // load (ReplyGenerator) use the stored ModelInfo instead; generate() still refuses images if loading fails.
        val images = visionReady && loadedId == modelId
        return EngineCapabilities(supportsImages = images, supportsStreaming = true, maxContext = max)
    }

    override suspend fun load(modelId: String) {
        // Switching models must not wait for a long reply to finish: stop it first.
        if (loadedId != null && loadedId != modelId) active?.cancel()
        mutex.withLock {
            withContext(dispatcher) { loadLocked(modelId) }
        }
    }

    override suspend fun unload() {
        active?.cancel()
        mutex.withLock {
            withContext(dispatcher) {
                freeLocked()
                _state.value = EngineState.Idle
            }
        }
    }

    /** Called with Android trim levels. Frees the model when the system is short of memory and we are idle. */
    internal fun onTrim(level: Int) {
        if (level != TRIM_RUNNING_CRITICAL && level < TRIM_BACKGROUND) return
        scope.launch(dispatcher) {
            if (!mutex.tryLock()) return@launch  // a reply is being generated: never pull the model away
            try {
                if (modelPtr != 0L) {
                    freeLocked()
                    _state.value = EngineState.Idle
                }
            } finally {
                mutex.unlock()
            }
        }
    }

    // ---- everything below runs on the inference thread with the mutex held ----

    private suspend fun loadLocked(modelId: String) {
        if (loadedId == modelId && modelPtr != 0L) return
        _state.value = EngineState.Loading(modelId)
        freeLocked()
        try {
            if (!device.supportsArm64) throw unsupported("Offline AI needs an ARM64 (arm64-v8a) device.")
            val info = models.get(modelId) ?: throw InferenceException(InferenceError.NoModel)
            val file = info.filePath?.let { File(it) }
            if (file == null || !file.isFile) throw unsupported("The model file is missing. Import it again in Models.")

            MemoryGuard.checkModelFile(file.length(), device.memory())?.let {
                throw InferenceException(InferenceError.OutOfMemory(it))
            }

            val ptr = try {
                native.loadModel(file.absolutePath)
            } catch (e: LinkageError) {
                // UnsatisfiedLinkError, or NoClassDefFoundError after a failed System.loadLibrary.
                throw unsupported("The native llama.cpp library is not available on this device.")
            }
            if (ptr == 0L) throw InferenceException(NativeErrorMapper.toInferenceError(native.lastError()))

            // Until the engine adopts it, ptr must be freed on every exit (including cancellation).
            var adopted = false
            try {
                val m = native.modelInfo(ptr)
                if (m != null) {
                    val nCtx = settings.settings.first().contextWindow
                    MemoryGuard.checkContext(m, nCtx, device.memory(), modelAlreadyInMemory = false)?.let {
                        throw InferenceException(InferenceError.OutOfMemory(it))
                    }
                }
                modelPtr = ptr
                loadedId = modelId
                meta = m
                adopted = true
            } finally {
                if (!adopted) native.freeModel(ptr)
            }
            _state.value = EngineState.Ready(modelId)
        } catch (e: InferenceException) {
            _state.value = EngineState.Error(e.error)
            throw e
        } catch (e: CancellationException) {
            _state.value = EngineState.Idle
            throw e
        } catch (e: OutOfMemoryError) {
            val err = InferenceError.OutOfMemory("the phone ran out of memory while loading the model.")
            _state.value = EngineState.Error(err)
            throw InferenceException(err)
        } catch (e: Throwable) {
            val err = InferenceError.Unknown("The offline engine failed to load the model (${e.javaClass.simpleName}).")
            _state.value = EngineState.Error(err)
            throw InferenceException(err)
        }
    }

    private fun freeLocked() {
        if (modelPtr != 0L) native.freeModel(modelPtr)  // also frees the vision projector, if any
        modelPtr = 0L
        loadedId = null
        meta = null
        visionReady = false
        visionFailure = null
        visionAttemptKey = null
    }

    /**
     * Makes sure the loaded model has a working vision projector. Null = ready, otherwise the reason it is not.
     * A failed attempt is remembered for the same projector file so every message does not retry a slow load,
     * but replacing the file (Models > add image support) makes the next request try again.
     */
    private suspend fun ensureVisionLocked(modelId: String, threads: Int): InferenceError? {
        if (visionReady) return null
        val info = models.get(modelId) ?: return InferenceError.NoModel
        val projector = info.mmprojPath?.let { File(it) }
        if (projector == null || !projector.isFile) {
            return unsupported("This model has no vision file (mmproj). Open Models and add the matching mmproj .gguf.").error
        }
        val key = "${projector.absolutePath}|${projector.length()}|${projector.lastModified()}"
        if (visionAttemptKey == key) visionFailure?.let { return it }
        visionAttemptKey = key
        visionFailure = null

        MemoryGuard.checkVision(projector.length(), device.memory())?.let {
            return InferenceError.OutOfMemory(it).also { e -> visionFailure = e }
        }
        val ok = try {
            native.loadMmproj(modelPtr, projector.absolutePath, MemoryGuard.effectiveThreads(threads, device.cpuCores))
        } catch (e: LinkageError) {
            return InferenceError.Unsupported("The native llama.cpp library is not available on this device.")
                .also { visionFailure = it }
        }
        if (!ok || !native.supportsVision(modelPtr)) {
            val err = native.lastError()
            val reason = when (val mapped = NativeErrorMapper.toInferenceError(err)) {
                is InferenceError.OutOfMemory -> mapped
                else -> InferenceError.Unsupported(
                    "Image support could not be loaded" +
                        (err.message.trim().takeIf { it.isNotEmpty() }?.let { ": $it" } ?: ".") +
                        " The mmproj file must come from the same model as the .gguf it is added to.",
                )
            }
            visionFailure = reason
            return reason
        }
        visionReady = true
        return null
    }

    override fun generate(request: GenerationRequest): Flow<GenerationEvent> = flow {
        mutex.withLock {
            // Also switches models if a different one is loaded (e.g. another chat used another model).
            try {
                loadLocked(request.modelId)
            } catch (e: InferenceException) {
                emit(GenerationEvent.Failed(e.error))
                return@withLock
            }

            val s = settings.settings.first()
            val nCtx = request.params.contextWindow
            val currentMeta = meta
            if (currentMeta != null) {
                val problem = MemoryGuard.checkContext(currentMeta, nCtx, device.memory(), modelAlreadyInMemory = true)
                if (problem != null) {
                    emit(GenerationEvent.Failed(InferenceError.OutOfMemory(problem)))
                    return@withLock
                }
            }

            val imagePaths = request.turns.flatMap { it.imagePaths }
            val marker = if (imagePaths.isEmpty()) "" else native.mediaMarker()
            if (imagePaths.isNotEmpty()) {
                val problem = when {
                    marker.isBlank() -> unsupported("This build of the app does not include image support.").error
                    imagePaths.any { !File(it).isFile } ->
                        unsupported("An attached image file is missing. Attach the picture again.").error
                    else -> ensureVisionLocked(request.modelId, s.threads)
                }
                if (problem != null) {
                    emit(GenerationEvent.Failed(problem))
                    return@withLock
                }
            }

            val prompt = native.formatPrompt(
                modelPtr,
                request.turns.map { it.role.name.lowercase() },
                request.turns.map { ImagePrompt.content(it.text, it.imagePaths.size, marker) },
            )
            val handle = native.createSession(
                modelPtr,
                prompt,
                nCtx,
                MemoryGuard.effectiveThreads(s.threads, device.cpuCores),
                request.params.temperature,
                request.params.topP,
                (System.nanoTime() and 0x7FFFFFFF).toInt(),
                request.params.maxNewTokens,
            )
            if (handle == 0L) {
                emit(GenerationEvent.Failed(NativeErrorMapper.toInferenceError(native.lastError())))
                return@withLock
            }
            if (imagePaths.isNotEmpty() && !native.setImages(handle, imagePaths)) {
                val err = native.lastError()
                native.free(handle)
                emit(GenerationEvent.Failed(NativeErrorMapper.toInferenceError(err)))
                return@withLock
            }

            val session = Session(native, handle)
            active = session
            // Cancelling the collector must interrupt a native call that is already running (prompt processing
            // can take many seconds). The inference thread is blocked inside that call, so a watcher on a
            // different dispatcher sets the native abort flag as soon as this coroutine is cancelled.
            // (invokeOnCompletion would not do: it only fires once the coroutine has finished.)
            coroutineScope {
                val finished = AtomicBoolean(false)
                val watcher = launch(Dispatchers.Default) {
                    try {
                        awaitCancellation()
                    } finally {
                        if (!finished.get()) session.cancel()
                    }
                }
                try {
                    stream(session, request)
                } finally {
                    finished.set(true)
                    watcher.cancel()
                    if (active === session) active = null
                    session.close()
                }
            }
        }
    }.flowOn(dispatcher)

    /** Prompt processing, token streaming, stop sequences, final status. The session is closed by the caller. */
    private suspend fun FlowCollector<GenerationEvent>.stream(session: Session, request: GenerationRequest) {
        val handle = session.handle
        val hasImages = request.turns.any { it.imagePaths.isNotEmpty() }
        if (!native.prefill(handle)) {
            val err = native.lastError()
            currentCoroutineContext().ensureActive()  // cancelled by the collector: end silently
            emit(GenerationEvent.Failed(failureFor(err, hasImages)))
            return
        }

        val filter = StopSequenceFilter(request.params.stopSequences)
        var firstTokenAt = 0L
        var stoppedByFilter = false
        while (true) {
            currentCoroutineContext().ensureActive()
            val chunk = native.next(handle) ?: break
            if (firstTokenAt == 0L) firstTokenAt = System.nanoTime()
            val text = filter.feed(chunk)
            if (text.isNotEmpty()) emit(GenerationEvent.Token(text))
            if (filter.stopped) {
                stoppedByFilter = true
                break
            }
        }
        val tail = filter.flush()
        if (tail.isNotEmpty()) emit(GenerationEvent.Token(tail))

        val status = if (stoppedByFilter) NativeCodes.NONE else native.status(handle)
        if (status != NativeCodes.NONE) {
            currentCoroutineContext().ensureActive()
            emit(GenerationEvent.Failed(failureFor(native.lastError(), hasImages)))
            return
        }

        val st = native.stats(handle)
        val secs = if (firstTokenAt == 0L) 0f else (System.nanoTime() - firstTokenAt) / 1_000_000_000f
        val tps = if (secs > 0f) st[1] / secs else 0f
        emit(GenerationEvent.Done(GenerationStats(st[0], st[1], tps)))
    }

    /** A native CANCELLED that the collector did not ask for means unload/switch stopped the reply. */
    private fun failureFor(err: NativeError, hasImages: Boolean = false): InferenceError =
        when {
            err.code == NativeCodes.CANCELLED ->
                InferenceError.Unknown("Generation was stopped because the model was unloaded or switched.")
            err.code == NativeCodes.PROMPT_TOO_LONG && hasImages -> InferenceError.Unsupported(
                "The picture and the chat do not fit the context window. Raise the context size in Settings " +
                    "(4096 is a good start for pictures), use a smaller picture, or start a new chat.",
            )
            else -> NativeErrorMapper.toInferenceError(err)
        }

    private fun unsupported(msg: String) = InferenceException(InferenceError.Unsupported(msg))

    /** Makes cancel-vs-free race-free: a handle is never cancelled after it was freed. */
    private class Session(private val native: LlamaNative, val handle: Long) {
        private val lock = Any()
        private var closed = false

        fun cancel() = synchronized(lock) { if (!closed) native.cancel(handle) }

        fun close() = synchronized(lock) {
            if (!closed) {
                closed = true
                native.free(handle)
            }
        }
    }

    private companion object {
        const val DEFAULT_MAX_CONTEXT = 8192

        // android.content.ComponentCallbacks2 values, duplicated so this class needs no Android imports.
        const val TRIM_RUNNING_CRITICAL = 15
        const val TRIM_BACKGROUND = 40
    }
}
