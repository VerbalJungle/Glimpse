package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayColorSamplerTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun lightBackgroundChoosesDarkText() {
        val pixels = IntArray(20) { rgb(245, 245, 248) }
        val palette = OverlayColorSampler.choosePaletteFromBorderPixels(pixels)
        assertEquals(rgb(245, 245, 248), palette.backgroundColorArgb)
        assertEquals(0xFF111116.toInt(), palette.textColorArgb)
    }

    @Test
    fun darkBackgroundChoosesWhiteText() {
        val pixels = IntArray(20) { rgb(22, 24, 30) }
        val palette = OverlayColorSampler.choosePaletteFromBorderPixels(pixels)
        assertEquals(rgb(22, 24, 30), palette.backgroundColorArgb)
        assertEquals(0xFFFFFFFF.toInt(), palette.textColorArgb)
    }

    @Test
    fun modeIgnoresOutlierPixels() {
        val pixels = IntArray(20) { i ->
            if (i < 3) rgb(255, 0, 0) else rgb(250, 250, 250)
        }
        val palette = OverlayColorSampler.choosePaletteFromBorderPixels(pixels)
        assertEquals(rgb(250, 250, 250), palette.backgroundColorArgb)
        assertEquals(0xFF111116.toInt(), palette.textColorArgb)
    }

    @Test
    fun emptyPixelsFallBackToDarkOpaqueSurface() {
        val palette = OverlayColorSampler.choosePaletteFromBorderPixels(IntArray(0))
        assertEquals(0xFF16161C.toInt(), palette.backgroundColorArgb)
        assertEquals(0xFFFFFFFF.toInt(), palette.textColorArgb)
    }
}
