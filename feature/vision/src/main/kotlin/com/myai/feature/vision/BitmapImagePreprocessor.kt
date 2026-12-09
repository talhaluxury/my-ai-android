package com.myai.feature.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

/** Downscales a picked image and stores a JPEG copy in app-private storage. EXIF rotation is not applied. */
@Singleton
class BitmapImagePreprocessor @Inject constructor(
    @ApplicationContext private val context: Context,
) : ImagePreprocessor {

    override suspend fun prepare(uri: String, maxSidePx: Int): Attachment = withContext(Dispatchers.IO) {
        val u = Uri.parse(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Could not read the selected image." }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSidePx * 2) sample *= 2
        val decoded = context.contentResolver.openInputStream(u)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Could not decode the selected image.")

        val scale = maxSidePx.toFloat() / max(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1), true)
        } else decoded

        val id = Ids.new()
        val file = File(File(context.filesDir, "attachments").apply { mkdirs() }, "$id.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        Attachment(id, file.absolutePath, "image/jpeg", bitmap.width, bitmap.height)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class VisionModule {
    @Binds abstract fun preprocessor(impl: BitmapImagePreprocessor): ImagePreprocessor
}
