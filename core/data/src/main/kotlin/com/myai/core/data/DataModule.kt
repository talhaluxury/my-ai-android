package com.myai.core.data

import com.myai.core.domain.ConversationRepository
import com.myai.core.domain.EngineRouter
import com.myai.core.domain.MemoryRepository
import com.myai.core.domain.MessageRepository
import com.myai.core.domain.ModelDownloader
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.ProviderRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds abstract fun conversations(impl: ConversationRepositoryImpl): ConversationRepository
    @Binds abstract fun messages(impl: MessageRepositoryImpl): MessageRepository
    @Binds abstract fun models(impl: ModelRepositoryImpl): ModelRepository
    @Binds abstract fun providers(impl: ProviderRepositoryImpl): ProviderRepository
    @Binds abstract fun memory(impl: MemoryRepositoryImpl): MemoryRepository
    @Binds abstract fun downloader(impl: OkHttpModelDownloader): ModelDownloader
    @Binds abstract fun router(impl: EngineRouterImpl): EngineRouter
}
