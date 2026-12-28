package org.glimpse.feature.search

import android.app.LocaleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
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
        val locCtx = localizedContext()
        val url = provider.searchPageUrl.trim()
        require(
            url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("http://", ignoreCase = true),
        ) { locCtx.getString(R.string.search_image_url_invalid) }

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

        val providerName = if (provider.id == BrowserImageSearchProvider.CUSTOM_ID) {
            locCtx.getString(R.string.search_custom_provider)
        } else {
            provider.name
        }
        val message = if (savedToGallery) {
            locCtx.getString(R.string.search_crop_ready_upload, providerName)
        } else {
            locCtx.getString(R.string.search_crop_copied_paste, providerName)
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun localizedContext(): Context {
        val appLocales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        val config = Configuration(context.resources.configuration)
        if (appLocales != null && !appLocales.isEmpty) {
            config.setLocales(appLocales)
        } else {
            config.setLocales(Resources.getSystem().configuration.locales)
        }
        return context.createConfigurationContext(config)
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
