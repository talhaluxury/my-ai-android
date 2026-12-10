package com.myai.core.data

import android.content.Context
import com.myai.core.domain.DownloadState
import com.myai.core.domain.ModelDownloader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads a .gguf file from a URL the user supplies. This is plain file download, not an AI service.
 * Resumes from a ".part" file using HTTP Range requests. https:// only.
 */
@Singleton
class OkHttpModelDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
) : ModelDownloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false) // never downgrade https to http
        .build()

    override fun download(url: String, sha256: String?): Flow<DownloadState> = flow {
        if (!url.startsWith("https://", ignoreCase = true)) {
            emit(DownloadState.Failed("Only https:// links are allowed for model downloads."))
            return@flow
        }
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val name = fileNameFrom(url)
        val part = File(dir, "${url.hashCode()}_$name.part") // never resume another link's file
        val existing = if (part.exists()) part.length() else 0L

        val request = try {
            Request.Builder().url(url).apply {
                if (existing > 0) header("Range", "bytes=$existing-")
            }.build()
        } catch (e: IllegalArgumentException) {
            emit(DownloadState.Failed("That is not a valid download link."))
            return@flow
        }
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { if (it != null) call.cancel() }
        try {
            call.execute().use { resp ->
                if (resp.code == 416) {
                    part.delete()
                    emit(DownloadState.Failed("The partial file was invalid. Please try again."))
                    return@flow
                }
                if (!resp.isSuccessful) {
                    emit(DownloadState.Failed("The server answered with HTTP ${resp.code}."))
                    return@flow
                }
                val body = resp.body
                if (body == null) {
                    emit(DownloadState.Failed("The server sent an empty response."))
                    return@flow
                }
                val resumed = resp.code == 206
                val bodyLen = body.contentLength()
                val total = if (bodyLen > 0) bodyLen + (if (resumed) existing else 0L) else -1L
                if (bodyLen > 0 && bodyLen > dir.usableSpace) {
                    emit(DownloadState.Failed("Not enough free storage for this model."))
                    return@flow
                }
                var done = if (resumed) existing else 0L
                var lastEmit = 0L
                FileOutputStream(part, resumed).use { out ->
                    val buf = ByteArray(64 * 1024)
                    val input = body.byteStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 250) {
                            lastEmit = now
                            emit(DownloadState.Progress(done, total))
                        }
                    }
                }
                emit(DownloadState.Progress(done, if (total > 0) total else done))
            }

            if (!sha256.isNullOrBlank() && !sha256Hex(part).equals(sha256.trim(), ignoreCase = true)) {
                part.delete()
                emit(DownloadState.Failed("The file's SHA-256 checksum does not match. The download was deleted."))
                return@flow
            }
            var target = File(dir, name)
            if (target.exists()) target = File(dir, "${System.currentTimeMillis()}_$name")
            if (!part.renameTo(target)) {
                emit(DownloadState.Failed("Could not save the downloaded file."))
                return@flow
            }
            emit(DownloadState.Done(target.absolutePath))
        } catch (e: IOException) {
            if (currentCoroutineContext()[Job]?.isActive != false) {
                emit(DownloadState.Failed(e.message ?: "Download failed. Run it again to resume."))
            }
        } finally {
            handle?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    private fun fileNameFrom(url: String): String {
        val raw = url.substringBefore('?').substringAfterLast('/').ifBlank { "model.gguf" }
        val safe = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (safe.endsWith(".gguf", ignoreCase = true)) safe else "$safe.gguf"
    }

    private fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { s ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
