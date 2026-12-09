package com.myai.core.data

import com.myai.core.domain.EngineRouter
import com.myai.core.inference.EngineKeys
import com.myai.core.inference.InferenceEngine
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EngineRouterImpl @Inject constructor(
    private val engines: @JvmSuppressWildcards Map<String, InferenceEngine>,
) : EngineRouter {
    override fun engineFor(model: ModelInfo): InferenceEngine {
        val key = when (model.source) {
            ModelSource.LOCAL_GGUF -> EngineKeys.LOCAL
            ModelSource.REMOTE -> EngineKeys.REMOTE
        }
        return engines[key] ?: error("No inference engine registered for $key")
    }
}
