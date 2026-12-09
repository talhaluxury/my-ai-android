package com.myai.feature.voice

import com.myai.core.domain.VoiceInput
import com.myai.core.domain.VoiceOutput
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class VoiceModule {
    @Binds abstract fun input(impl: AndroidVoiceInput): VoiceInput
    @Binds abstract fun output(impl: AndroidVoiceOutput): VoiceOutput
}
