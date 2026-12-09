package com.myai.core.data

import com.myai.core.common.Ids
import com.myai.core.database.MemoryFactDao
import com.myai.core.database.MemoryFactEntity
import com.myai.core.database.toModel
import com.myai.core.domain.MemoryRepository
import com.myai.core.model.MemoryFact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MemoryRepositoryImpl @Inject constructor(
    private val dao: MemoryFactDao,
) : MemoryRepository {
    override fun observeFacts(): Flow<List<MemoryFact>> = dao.observeAll().map { l -> l.map { it.toModel() } }

    override suspend fun getEnabled(): List<MemoryFact> = dao.getEnabled().map { it.toModel() }

    override suspend fun add(content: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        dao.upsert(MemoryFactEntity(Ids.new(), text.take(300), null, true, System.currentTimeMillis()))
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) = dao.setEnabled(id, enabled)
    override suspend fun delete(id: String) = dao.delete(id)
    override suspend fun deleteAll() = dao.deleteAll()
}
