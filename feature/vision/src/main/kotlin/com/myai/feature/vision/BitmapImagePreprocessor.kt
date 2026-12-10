package com.myai.feature.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.myai.core.common.Ids
import com.myai.core.domain.ImagePreprocessor
import com.myai.core.model.Attachment
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Prepares a picked image for a local vision model: decodes it (sub-sampled, so a 50 MP photo never has to fit in
 * memory), applies the EXIF rotation (phones store portrait photos sideways), shrinks it to [maxSidePx] on the long
 * side, flattens transparency onto white and stores a JPEG copy in app-private storage.
 * The original picture is never modified and nothing is sent anywhere.
 */
@Singleton
class BitmapImagePreprocessor @Inject constructor(
    @ApplicationContext private val context: Context,
) : ImagePreprocessor {

    override suspend fun prepare(uri: String, maxSidePx: Int): Attachment = withContext(Dispatchers.IO) {
        require(maxSidePx >= 64) { "Image size limit too small." }
        val u = Uri.parse(uri)
        val resolver = context.contentResolver

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        } catch (e: java.io.IOException) {
            throw IllegalArgumentException("Could not open the selected picture.")
        } catch (e: SecurityException) {
            throw IllegalArgumentException("Could not open the selected picture (no permission).")
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "That file is not a picture this app can read. Use a JPEG, PNG or WebP image."
        }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSidePx) sample *= 2

        val orientation = try {
            resolver.openInputStream(u)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL  // no EXIF (PNG, screenshots) or unreadable: use the pixels as they are
        }

        val file = File(attachmentsDir(), "${Ids.new()}.jpg")
        var decoded: Bitmap? = null
        var result: Bitmap? = null
        try {
            decoded = try {
                resolver.openInputStream(u)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
            } catch (e: OutOfMemoryError) {
                throw IllegalArgumentException("The picture is too large to open. Try a smaller one.")
            } ?: throw IllegalArgumentException("Could not decode the selected picture.")

            val scale = (maxSidePx.toFloat() / max(decoded.width, decoded.height)).coerceAtMost(1f)
            val matrix = Matrix().apply {
                orient(this, orientation)
                postScale(scale, scale)
            }
            val upright = try {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } catch (e: OutOfMemoryError) {
                throw IllegalArgumentException("The picture is too large to process. Try a smaller one.")
            }
            // JPEG has no alpha: draw on white so transparent areas of a PNG do not turn black.
            val flat = Bitmap.createBitmap(upright.width, upright.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply {
                drawColor(Color.WHITE)
                drawBitmap(upright, 0f, 0f, null)
            }
            if (upright !== decoded) upright.recycle()
            result = flat
            file.outputStream().use { out ->
                require(flat.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) { "Could not save the picture." }
            }
            Attachment(file.nameWithoutExtension, file.absolutePath, "image/jpeg", flat.width, flat.height)
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            decoded?.recycle()
            result?.recycle()
        }
    }

    override suspend fun discard(attachment: Attachment) {
        withContext(Dispatchers.IO) {
            val f = File(attachment.localPath)
            // Only ever delete our own copies.
            if (f.parentFile?.canonicalPath == attachmentsDir().canonicalPath) f.delete()
        }
    }

    private fun attachmentsDir(): File = File(context.filesDir, "attachments").apply { mkdirs() }

    private fun orient(m: Matrix, orientation: Int) {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> Unit
        }
    }

    private companion object {
        const val JPEG_QUALITY = 90
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class VisionModule {
    @Binds abstract fun preprocessor(impl: BitmapImagePreprocessor): ImagePreprocessor
}
