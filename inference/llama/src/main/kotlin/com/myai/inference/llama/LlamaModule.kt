package com.myai.inference.llama

import com.myai.core.inference.EngineKeys
import com.myai.core.inference.InferenceEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.StringKey

@Module
@InstallIn(SingletonComponent::class)
abstract class LlamaModule {
    @Binds
    @IntoMap
    @StringKey(EngineKeys.LOCAL)
    abstract fun bindEngine(engine: LlamaEngine): InferenceEngine

    @Binds
    abstract fun bindNative(impl: JniLlamaNative): LlamaNative

    @Binds
    abstract fun bindDeviceInfo(impl: AndroidDeviceInfo): DeviceInfo
}
