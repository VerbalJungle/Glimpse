package org.glimpse.feature.search

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.NormalizedRect
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }

    fun shareText(text: String, chooserTitle: String): Result<Unit> =
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }

    suspend fun saveCropToGallery(bitmap: Bitmap, rect: NormalizedRect?): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val nowMs = System.currentTimeMillis()
                val nowSec = nowMs / 1000L
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
                val filename = "Glimpse_$timestamp.png"
                val resolver = context.contentResolver
                val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Glimpse")
                    put(MediaStore.MediaColumns.DATE_ADDED, nowSec)
                    put(MediaStore.MediaColumns.DATE_MODIFIED, nowSec)
                    put(MediaStore.MediaColumns.DATE_TAKEN, nowMs)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(collection, values)
                    ?: error("Could not create MediaStore entry")

                val cropped = BitmapCropper.crop(bitmap, rect)
                try {
                    val out = resolver.openOutputStream(itemUri)
                        ?: error("Could not open MediaStore output stream")
                    out.use { stream ->
                        check(cropped.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                            "Could not compress PNG"
                        }
                    }
                } catch (err: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    throw err
                } finally {
                    if (cropped !== bitmap && !cropped.isRecycled) {
                        cropped.recycle()
                    }
                }

                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(itemUri, done, null, null)
                itemUri
            }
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
