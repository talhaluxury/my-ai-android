package com.myai.inference.online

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
abstract class OnlineModule {
    @Binds
    @IntoMap
    @StringKey(EngineKeys.REMOTE)
    abstract fun bindEngine(engine: OnlineEngine): InferenceEngine
}
