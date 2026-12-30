package org.glimpse.core.assist

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import org.glimpse.feature.overlay.GlimpseOverlayController
import org.glimpse.feature.overlay.GlimpseOverlayScreen
import kotlin.math.max

class GlimpseShareActivity : ComponentActivity() {

    private lateinit var controller: GlimpseOverlayController
    private var loadedBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        controller = GlimpseRuntimeRegistry.createOverlayController(
            context = this,
            onDismiss = { finish() },
            onOpenSettings = {
                GlimpseRuntimeRegistry.openSettings(this)
                finish()
            },
        )

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                GlimpseOverlayScreen(controller = controller)
            }
        }

        val imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            ?: intent.data
        if (imageUri == null) {
            controller.setBlocked(getString(R.string.share_no_image_provided))
            return
        }

        GlimpseRuntimeRegistry.require().imageShareLauncher.clearSharedCropCache()

        val decoded = decodeSampledBitmap(imageUri, MAX_DIMENSION_PX)
        if (decoded == null) {
            controller.setBlocked(getString(R.string.share_image_load_failed))
            return
        }

        loadedBitmap = decoded
        controller.startWithBitmap(decoded)
    }

    override fun onDestroy() {
        if (::controller.isInitialized) {
            controller.destroy()
        }
        loadedBitmap?.takeIf { !it.isRecycled }?.recycle()
        loadedBitmap = null
        super.onDestroy()
    }

    private fun decodeSampledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (max(bounds.outWidth, bounds.outHeight) / sampleSize > maxDimension) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private const val MAX_DIMENSION_PX = 2048
    }
}
