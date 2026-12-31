package org.glimpse.core.model

import kotlin.math.pow
import kotlin.math.roundToInt

data class OverlayColorPalette(
    val backgroundColorArgb: Int,
    val textColorArgb: Int,
    val borderColorArgb: Int,
)

object OverlayColorSampler {
    private const val FALLBACK_BG = 0xFF16161C.toInt()
    private const val FALLBACK_TEXT = 0xFFFFFFFF.toInt()
    private const val FALLBACK_BORDER = 0x26FFFFFF

    private const val DARK_TEXT = 0xFF111116.toInt()
    private const val LIGHT_BORDER = 0x22000000
    private const val DARK_BORDER = 0x28FFFFFF

    fun choosePaletteFromBorderPixels(borderPixels: IntArray): OverlayColorPalette {
        if (borderPixels.isEmpty()) {
            return OverlayColorPalette(
                backgroundColorArgb = FALLBACK_BG,
                textColorArgb = FALLBACK_TEXT,
                borderColorArgb = FALLBACK_BORDER,
            )
        }

        val counts = HashMap<Int, Int>()
        val sumR = HashMap<Int, Long>()
        val sumG = HashMap<Int, Long>()
        val sumB = HashMap<Int, Long>()

        var bestBucket = 0
        var bestCount = -1

        for (argb in borderPixels) {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val bucket = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val count = (counts[bucket] ?: 0) + 1
            counts[bucket] = count
            sumR[bucket] = (sumR[bucket] ?: 0L) + r
            sumG[bucket] = (sumG[bucket] ?: 0L) + g
            sumB[bucket] = (sumB[bucket] ?: 0L) + b
            if (count > bestCount) {
                bestCount = count
                bestBucket = bucket
            }
        }

        val avgR = (sumR[bestBucket]!!.toFloat() / bestCount.toFloat()).roundToInt().coerceIn(0, 255)
        val avgG = (sumG[bestBucket]!!.toFloat() / bestCount.toFloat()).roundToInt().coerceIn(0, 255)
        val avgB = (sumB[bestBucket]!!.toFloat() / bestCount.toFloat()).roundToInt().coerceIn(0, 255)
        val bgArgb = (0xFF shl 24) or (avgR shl 16) or (avgG shl 8) or avgB

        val luminance = relativeLuminance(avgR, avgG, avgB)
        return if (luminance > 0.42f) {
            OverlayColorPalette(
                backgroundColorArgb = bgArgb,
                textColorArgb = DARK_TEXT,
                borderColorArgb = LIGHT_BORDER,
            )
        } else {
            OverlayColorPalette(
                backgroundColorArgb = bgArgb,
                textColorArgb = FALLBACK_TEXT,
                borderColorArgb = DARK_BORDER,
            )
        }
    }

    private fun relativeLuminance(r: Int, g: Int, b: Int): Float {
        val rl = linearizeChannel(r / 255f)
        val gl = linearizeChannel(g / 255f)
        val bl = linearizeChannel(b / 255f)
        return 0.2126f * rl + 0.7152f * gl + 0.0722f * bl
    }

    private fun linearizeChannel(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
}
