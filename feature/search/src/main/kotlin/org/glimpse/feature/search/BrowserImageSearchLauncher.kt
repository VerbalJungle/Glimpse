package org.glimpse.feature.search

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.BrowserImageSearchProvider
import org.glimpse.core.model.NormalizedRect

interface ImageSearchLauncher {
    suspend fun launch(
        bitmap: Bitmap,
        rect: NormalizedRect?,
        provider: BrowserImageSearchProvider,
        browserPackage: String,
        saveToGallery: Boolean,
    ): Result<Unit>

    fun clearTemporaryGalleryCrop()
}

class BrowserImageSearchLauncher(
    private val context: Context,
    private val imageShareLauncher: ImageShareLauncher,
    private val browserLauncher: BrowserTextSearchLauncher,
    private val browserDiscoveryManager: BrowserDiscoveryManager,
) : ImageSearchLauncher {

    override suspend fun launch(
        bitmap: Bitmap,
        rect: NormalizedRect?,
        provider: BrowserImageSearchProvider,
        browserPackage: String,
        saveToGallery: Boolean,
    ): Result<Unit> = runCatching {
        val url = provider.searchPageUrl.trim()
        require(
            url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("http://", ignoreCase = true),
        ) { "Bildsuche-URL muss mit https:// oder http:// beginnen." }

        val contentUri = imageShareLauncher.writeCropToCacheUri(bitmap, rect)

        val targetPkg = browserPackage.trim().ifEmpty {
            browserDiscoveryManager.resolveDefaultBrowserPackage().orEmpty()
        }
        if (targetPkg.isNotEmpty()) {
            runCatching {
                context.grantUriPermission(targetPkg, contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, "Glimpse", contentUri))

        val savedToGallery = if (saveToGallery) {
            saveCropToGallery(bitmap, rect)
        } else {
            false
        }

        browserLauncher.openUrl(url, browserPackage).getOrThrow()

        val message = if (savedToGallery) {
            "Ausschnitt bereit – in ${provider.name} auf Upload tippen (1. Bild)"
        } else {
            "Ausschnitt kopiert – in ${provider.name} einfügen"
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun clearTemporaryGalleryCrop() {
        val resolver = context.contentResolver
        runCatching {
            val imagesCollection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            resolver.delete(
                imagesCollection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(GALLERY_FILENAME),
            )
        }
        // Clean up any legacy file saved in MediaStore.Downloads by earlier builds.
        runCatching {
            val downloadsCollection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            resolver.delete(
                downloadsCollection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(GALLERY_FILENAME),
            )
        }
    }

    private suspend fun saveCropToGallery(bitmap: Bitmap, rect: NormalizedRect?): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                clearTemporaryGalleryCrop()

                val nowMs = System.currentTimeMillis()
                val nowSec = nowMs / 1000L
                val resolver = context.contentResolver
                val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, GALLERY_FILENAME)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Glimpse")
                    put(MediaStore.MediaColumns.DATE_ADDED, nowSec)
                    put(MediaStore.MediaColumns.DATE_MODIFIED, nowSec)
                    put(MediaStore.MediaColumns.DATE_TAKEN, nowMs)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(collection, values) ?: return@runCatching false

                val cropped = BitmapCropper.crop(bitmap, rect)
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
                    } ?: return@runCatching false
                } finally {
                    if (cropped !== bitmap && !cropped.isRecycled) {
                        cropped.recycle()
                    }
                }

                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(itemUri, done, null, null)
                true
            }.getOrDefault(false)
        }

    companion object {
        private const val GALLERY_FILENAME = "Glimpse_Crop.png"
    }
}
