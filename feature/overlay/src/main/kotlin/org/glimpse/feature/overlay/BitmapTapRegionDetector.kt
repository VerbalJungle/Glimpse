package org.glimpse.feature.overlay

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.NormalizedPoint
import org.glimpse.core.model.NormalizedRect
import org.glimpse.core.model.TapRegionAnalyzer
import kotlin.math.roundToInt

object BitmapTapRegionDetector {
    private const val MAX_ANALYSIS_WIDTH = 360
    private const val MIN_ANALYSIS_HEIGHT = 24

    suspend fun detect(bitmap: Bitmap, tapPoint: NormalizedPoint): NormalizedRect? =
        withContext(Dispatchers.Default) {
            if (bitmap.isRecycled || bitmap.width < MIN_ANALYSIS_HEIGHT || bitmap.height < MIN_ANALYSIS_HEIGHT) {
                return@withContext null
            }

            val targetWidth = minOf(bitmap.width, MAX_ANALYSIS_WIDTH)
            val aspect = bitmap.height.toFloat() / bitmap.width.toFloat()
            val targetHeight = (targetWidth * aspect).roundToInt().coerceAtLeast(MIN_ANALYSIS_HEIGHT)

            val scaled = if (targetWidth != bitmap.width || targetHeight != bitmap.height) {
                Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
            } else {
                bitmap
            }

            try {
                val pixels = IntArray(targetWidth * targetHeight)
                scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
                TapRegionAnalyzer.detect(pixels, targetWidth, targetHeight, tapPoint)
            } finally {
                if (scaled !== bitmap && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        }
}
