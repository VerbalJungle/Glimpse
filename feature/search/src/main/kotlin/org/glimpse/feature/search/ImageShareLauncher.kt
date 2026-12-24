package org.glimpse.feature.search

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.NormalizedRect
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

object BitmapCropper {
    fun crop(bitmap: Bitmap, rect: NormalizedRect?): Bitmap {
        if (rect == null || rect.isEmpty) return bitmap
        val clamped = rect.clamp()
        val x = (clamped.left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val y = (clamped.top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val w = (clamped.width * bitmap.width).roundToInt().coerceIn(1, bitmap.width - x)
        val h = (clamped.height * bitmap.height).roundToInt().coerceIn(1, bitmap.height - y)
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    fun toPngBytes(bitmap: Bitmap): ByteArray {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }
}

class ImageShareLauncher(private val context: Context) {

    suspend fun writeCropToCacheUri(bitmap: Bitmap, rect: NormalizedRect?): Uri =
        withContext(Dispatchers.IO) {
            val cropped = BitmapCropper.crop(bitmap, rect)
            try {
                val dir = sharedCropDir(context).apply { mkdirs() }
                val file = File(dir, CROP_FILENAME)
                file.outputStream().use { out ->
                    cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val authority = "${context.packageName}.cropprovider"
                FileProvider.getUriForFile(context, authority, file)
            } finally {
                if (cropped !== bitmap && !cropped.isRecycled) {
                    cropped.recycle()
                }
            }
        }

    suspend fun shareCrop(bitmap: Bitmap, rect: NormalizedRect?, chooserTitle: String): Result<Unit> =
        runCatching {
            val uri = writeCropToCacheUri(bitmap, rect)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }

    fun clearSharedCropCache() {
        val dir = sharedCropDir(context)
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    companion object {
        const val CROP_DIR_NAME = "shared_crops"
        const val CROP_FILENAME = "glimpse_crop.png"

        private fun sharedCropDir(context: Context): File = File(context.cacheDir, CROP_DIR_NAME)
    }
}
