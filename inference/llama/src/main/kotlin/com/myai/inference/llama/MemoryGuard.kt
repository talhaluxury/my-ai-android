package com.myai.inference.llama

import java.util.Locale

data class ModelMeta(
    val nCtxTrain: Long,
    val nLayer: Long,
    val nEmbd: Long,
    val nHead: Long,
    val nHeadKv: Long,
    val sizeBytes: Long,
    val nParams: Long,
)

data class MemoryStatus(val totalBytes: Long, val availBytes: Long)

/**
 * Conservative, heuristic checks that run BEFORE native allocation so a model that cannot fit produces a
 * clear message instead of the Android low-memory killer silently ending the app.
 *
 * These are estimates, not guarantees: weights are memory-mapped (so they page in lazily) and the KV-cache
 * formula assumes an f16 cache on a standard transformer. Values of 0 mean "unknown" and never block.
 * They have NOT been tuned on real devices yet (see docs/OFFLINE_ENGINE.md).
 */
object MemoryGuard {
    const val OVERHEAD_BYTES = 256L * 1024 * 1024
    const val MAX_MODEL_FRACTION_OF_RAM = 0.75

    /** K and V caches, f16: 2 tensors x 2 bytes x layers x context x (kv heads x head size). */
    fun kvCacheBytes(meta: ModelMeta, nCtx: Int): Long {
        if (meta.nLayer <= 0 || meta.nEmbd <= 0 || meta.nHead <= 0 || meta.nHeadKv <= 0 || nCtx <= 0) return 0
        val ctx = if (meta.nCtxTrain > 0) minOf(nCtx.toLong(), meta.nCtxTrain) else nCtx.toLong()
        val embdKv = meta.nEmbd / meta.nHead * meta.nHeadKv
        return 2L * 2L * meta.nLayer * ctx * embdKv
    }

    /** Null if OK, otherwise a user-readable reason. Cheap pre-check on the file size alone. */
    fun checkModelFile(fileBytes: Long, mem: MemoryStatus): String? {
        if (mem.totalBytes > 0 && fileBytes > (mem.totalBytes * MAX_MODEL_FRACTION_OF_RAM).toLong()) {
            return "this model file is ${gb(fileBytes)} but the phone has only ${gb(mem.totalBytes)} of memory. " +
                "Choose a smaller or more heavily quantised (for example Q4) model."
        }
        return null
    }

    /**
     * Null if OK. [modelAlreadyInMemory] is true once the weights are loaded: their pages are then already
     * counted as used, so only the KV cache and overhead are still needed.
     */
    fun checkContext(meta: ModelMeta, nCtx: Int, mem: MemoryStatus, modelAlreadyInMemory: Boolean): String? {
        if (mem.availBytes <= 0) return null
        val need = kvCacheBytes(meta, nCtx) + OVERHEAD_BYTES + if (modelAlreadyInMemory) 0 else meta.sizeBytes
        if (need > mem.availBytes) {
            return "running this model needs about ${gb(need)} but only ${gb(mem.availBytes)} is free right now. " +
                "Close other apps, lower the context size in Settings, or choose a smaller model."
        }
        return null
    }

    /** Extra working memory the image encoder needs on top of the projector weights. */
    const val VISION_OVERHEAD_BYTES = 256L * 1024 * 1024

    /**
     * Null if OK. The projector weights are really allocated (not memory-mapped), so they must fit in the memory
     * that is free right now. Unknown free memory (0) never blocks.
     */
    fun checkVision(mmprojBytes: Long, mem: MemoryStatus): String? {
        if (mem.availBytes <= 0) return null
        val need = mmprojBytes + VISION_OVERHEAD_BYTES
        if (need > mem.availBytes) {
            return "the image part of this model needs about ${gb(need)} but only ${gb(mem.availBytes)} is free " +
                "right now. Close other apps or choose a smaller vision model."
        }
        return null
    }

    fun effectiveThreads(requested: Int, cpuCores: Int): Int = requested.coerceIn(1, cpuCores.coerceAtLeast(1))

    private fun gb(bytes: Long) = String.format(Locale.ROOT, "%.1f GB", bytes / 1_000_000_000.0)
}
