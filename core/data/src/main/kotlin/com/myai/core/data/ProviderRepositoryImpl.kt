package com.myai.core.data

import com.myai.core.common.Ids
import com.myai.core.database.ModelDao
import com.myai.core.database.ProviderDao
import com.myai.core.database.toEntity
import com.myai.core.database.toModel
import com.myai.core.domain.ProviderRepository
import com.myai.core.domain.SecretStore
import com.myai.core.domain.ServerUrlPolicy
import com.myai.core.model.Provider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProviderRepositoryImpl @Inject constructor(
    private val providers: ProviderDao,
    private val models: ModelDao,
    private val secrets: SecretStore,
) : ProviderRepository {

    override fun observeAll(): Flow<List<Provider>> = providers.observeAll().map { l -> l.map { it.toModel() } }

    override suspend fun get(id: String): Provider? = providers.get(id)?.toModel()

    override suspend fun add(name: String, baseUrl: String, token: String?): Provider {
        ServerUrlPolicy.validate(baseUrl)?.let { throw IllegalArgumentException(it) }
        require(name.isNotBlank()) { "Please enter a name for the server." }
        val id = Ids.new()
        val alias = if (token.isNullOrBlank()) null else "provider_$id"
        if (alias != null) secrets.put(alias, token!!.trim())
        val p = Provider(id, name.trim(), baseUrl.trim().trimEnd('/'), alias)
        providers.upsert(p.toEntity())
        return p
    }

    override suspend fun delete(id: String) {
        providers.get(id)?.secretAlias?.let { secrets.delete(it) }
        models.deleteByProvider(id)
        providers.delete(id)
    }
}
