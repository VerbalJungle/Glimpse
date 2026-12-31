package org.glimpse.feature.overlay

import android.graphics.Bitmap
import org.glimpse.core.model.NormalizedRect
import org.glimpse.core.model.OverlayColorPalette
import org.glimpse.core.model.OverlayColorSampler
import kotlin.math.roundToInt

object BitmapColorSampler {
    private const val SAMPLES_PER_EDGE = 16
    private const val BORDER_OFFSET_PX = 3

    fun sampleParagraphPalette(bitmap: Bitmap?, bounds: NormalizedRect): OverlayColorPalette {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) {
            return OverlayColorSampler.choosePaletteFromBorderPixels(IntArray(0))
        }

        val w = bitmap.width
        val h = bitmap.height
        val clamped = bounds.clamp()
        val left = (clamped.left * (w - 1)).roundToInt().coerceIn(0, w - 1)
        val top = (clamped.top * (h - 1)).roundToInt().coerceIn(0, h - 1)
        val right = (clamped.right * (w - 1)).roundToInt().coerceIn(left, w - 1)
        val bottom = (clamped.bottom * (h - 1)).roundToInt().coerceIn(top, h - 1)

        val outLeft = (left - BORDER_OFFSET_PX).coerceIn(0, w - 1)
        val outRight = (right + BORDER_OFFSET_PX).coerceIn(0, w - 1)
        val outTop = (top - BORDER_OFFSET_PX).coerceIn(0, h - 1)
        val outBottom = (bottom + BORDER_OFFSET_PX).coerceIn(0, h - 1)

        val samples = IntArray(SAMPLES_PER_EDGE * 4)
        var idx = 0

        for (i in 0 until SAMPLES_PER_EDGE) {
            val t = i.toFloat() / (SAMPLES_PER_EDGE - 1).toFloat()
            val x = (left + t * (right - left)).roundToInt().coerceIn(0, w - 1)
            val y = (top + t * (bottom - top)).roundToInt().coerceIn(0, h - 1)

            samples[idx++] = bitmap.getPixel(x, outTop)
            samples[idx++] = bitmap.getPixel(x, outBottom)
            samples[idx++] = bitmap.getPixel(outLeft, y)
            samples[idx++] = bitmap.getPixel(outRight, y)
        }

        return OverlayColorSampler.choosePaletteFromBorderPixels(samples)
    }
}
