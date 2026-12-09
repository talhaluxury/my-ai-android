package com.myai.core.datastore

import com.myai.core.domain.SecretStore
import com.myai.core.domain.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DatastoreModule {
    @Binds abstract fun settings(impl: SettingsStore): SettingsRepository
    @Binds abstract fun secrets(impl: KeystoreSecretStore): SecretStore
}
