package com.myai.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.myai.core.common.Ids
import com.myai.core.database.ModelDao
import com.myai.core.database.toEntity
import com.myai.core.database.toModel
import com.myai.core.domain.ModelRepository
import com.myai.core.domain.ProviderRepository
import com.myai.core.model.ModelInfo
import com.myai.core.model.ModelSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ModelRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ModelDao,
) : ModelRepository {

    override fun observeInstalled(): Flow<List<ModelInfo>> = dao.observeAll().map { l -> l.map { it.toModel() } }

    override suspend fun get(id: String): ModelInfo? = dao.get(id)?.toModel()

    override suspend fun registerLocal(uri: String, mmprojUri: String?): ModelInfo = withContext(Dispatchers.IO) {
        val u = Uri.parse(uri)
        val name = queryDisplayName(u) ?: "model.gguf"
        require(name.endsWith(".gguf", ignoreCase = true)) { "Please choose a .gguf model file." }
        val dest = File(modelsDir(), "${Ids.new()}.gguf")
        copyGguf(u, dest, "This file is not a valid GGUF model.")
        val info = register(dest, name)
        if (mmprojUri == null) info else try {
            attachMmproj(info.id, mmprojUri)
        } catch (e: Exception) {
            // Do not leave a half-imported model behind when its vision file was refused.
            remove(info.id, deleteFiles = true)
            throw e
        }
    }

    override suspend fun attachMmproj(modelId: String, mmprojUri: String): ModelInfo = withContext(Dispatchers.IO) {
        val entity = dao.get(modelId) ?: throw IllegalArgumentException("Model not found.")
        val model = entity.toModel()
        require(model.source == ModelSource.LOCAL_GGUF) { "Only on-device models can be given image support." }
        val u = Uri.parse(mmprojUri)
        val name = queryDisplayName(u) ?: "mmproj.gguf"
        require(name.endsWith(".gguf", ignoreCase = true)) { "Please choose the .gguf vision file (its name usually contains \"mmproj\")." }
        val dest = File(modelsDir(), "${Ids.new()}.mmproj.gguf")
        copyGguf(u, dest, "This file is not a valid GGUF vision file.")
        val updated = model.copy(mmprojPath = dest.absolutePath, supportsImages = true)
        dao.upsert(updated.toEntity())
        entity.mmprojPath?.let { runCatching { File(it).delete() } }  // replaced projector
        updated
    }

    override suspend fun removeMmproj(modelId: String): ModelInfo = withContext(Dispatchers.IO) {
        val entity = dao.get(modelId) ?: throw IllegalArgumentException("Model not found.")
        val updated = entity.toModel().copy(mmprojPath = null, supportsImages = false)
        dao.upsert(updated.toEntity())
        entity.mmprojPath?.let { runCatching { File(it).delete() } }
        updated
    }

    /** Copies a picked file into private storage after checking the GGUF magic bytes; deletes [dest] on any failure. */
    private fun copyGguf(source: Uri, dest: File, notGgufMessage: String) {
        try {
            val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the selected file.")
            input.use { src ->
                val head = readHead(src)
                require(head.contentEquals(GGUF_MAGIC)) { notGgufMessage }
                dest.outputStream().use { out ->
                    out.write(head)
                    src.copyTo(out, 1 shl 20)
                }
            }
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
    }

    override suspend fun registerLocalFile(path: String, displayName: String?): ModelInfo =
        withContext(Dispatchers.IO) {
            val f = File(path)
            require(f.isFile) { "Model file not found." }
            val ok = f.inputStream().use { readHead(it).contentEquals(GGUF_MAGIC) }
            if (!ok) {
                f.delete()
                throw IllegalArgumentException("The downloaded file is not a valid GGUF model.")
            }
            register(f, displayName ?: f.name)
        }

    override suspend fun registerRemote(providerId: String, remoteName: String): ModelInfo {
        val info = ModelInfo(
            id = Ids.new(),
            displayName = "$remoteName (your server)",
            source = ModelSource.REMOTE,
            contextLength = 4096,
            supportsImages = false,
            languageNotes = null,
            sizeBytes = null,
            license = null,
            providerId = providerId,
            remoteModelName = remoteName,
        )
        dao.upsert(info.toEntity())
        return info
    }

    override suspend fun remove(modelId: String, deleteFiles: Boolean) {
        val m = dao.get(modelId)
        dao.delete(modelId)
        if (m != null && deleteFiles) {
            withContext(Dispatchers.IO) {
                m.filePath?.let { runCatching { File(it).delete() } }
                m.mmprojPath?.let { runCatching { File(it).delete() } }
            }
        }
    }

    private suspend fun register(file: File, originalName: String): ModelInfo {
        val clean = originalName.removeSuffix(".gguf").removeSuffix(".GGUF")
        val info = ModelInfo(
            id = Ids.new(),
            displayName = clean,
            source = ModelSource.LOCAL_GGUF,
            contextLength = 2048,
            supportsImages = false,
            languageNotes = "Small models are weaker in Urdu and Roman Urdu than in English.",
            sizeBytes = file.length(),
            license = null,
            filePath = file.absolutePath,
            quantization = QUANT_REGEX.find(clean)?.value?.uppercase(),
        )
        dao.upsert(info.toEntity())
        return info
    }

    private fun modelsDir(): File = File(context.filesDir, "models").apply { mkdirs() }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun readHead(input: InputStream): ByteArray {
        val head = ByteArray(4)
        var read = 0
        while (read < 4) {
            val n = input.read(head, read, 4 - read)
            if (n < 0) break
            read += n
        }
        return head
    }

    private companion object {
        val GGUF_MAGIC = byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte())
        val QUANT_REGEX = Regex("(?i)(IQ\\d_[A-Z0-9_]+|Q\\d(_[A-Z0-9]+)*|BF16|F16|F32)")
    }
}
