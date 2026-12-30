package org.glimpse.core.model

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapRegionAnalyzerTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun fillRect(pixels: IntArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        for (y in y0..y1) {
            val row = y * w
            for (x in x0..x1) {
                pixels[row + x] = color
            }
        }
    }

    @Test
    fun detectsFullWidthPhotoOnDarkFeedIncludingSkyTap() {
        val w = 200
        val h = 400
        val darkFeed = rgb(18, 18, 22)
        val sky = rgb(120, 180, 240)
        val ground = rgb(60, 130, 50)
        val pixels = IntArray(w * h) { darkFeed }

        // Full-width photo spanning y=100..260 (uniform sky on top half, textured landscape below).
        fillRect(pixels, w, 0, 100, 199, 189, sky)
        for (x in 0 until w) {
            val horizonY = 175 + ((x * 7) % 14)
            for (y in horizonY..260) {
                pixels[y * w + x] = rgb(
                    r = 45 + (x * 13 + y * 7) % 45,
                    g = 105 + (x * 11 + y * 5) % 55,
                    b = 35 + (x * 3 + y * 9) % 35,
                )
            }
        }

        // Tap inside uniform sky area.
        val result = TapRegionAnalyzer.detect(pixels, w, h, NormalizedPoint(0.5f, 130f / h))
        assertNotNull("Expected detected box for full-width photo", result)
        result!!
        assertTrue("Expected left near 0, got ${result.left}", result.left <= 0.03f)
        assertTrue("Expected right near 1, got ${result.right}", result.right >= 0.97f)
        assertTrue("Expected top near 0.25, got ${result.top}", result.top in 0.22f..0.28f)
        assertTrue("Expected bottom near 0.65, got ${result.bottom}", result.bottom in 0.62f..0.68f)
    }

    @Test
    fun detectsSinglePhotoInTwoColumnGrid() {
        val w = 200
        val h = 300
        val bg = rgb(245, 245, 245)
        val pixels = IntArray(w * h) { bg }

        // Left photo: x=10..92, y=60..160
        fillRect(pixels, w, 10, 60, 92, 160, rgb(210, 90, 70))
        // Right photo: x=108..190, y=60..160
        fillRect(pixels, w, 108, 60, 190, 160, rgb(40, 110, 180))

        val result = TapRegionAnalyzer.detect(pixels, w, h, NormalizedPoint(150f / w, 110f / h))
        assertNotNull("Expected detected box for right grid photo", result)
        result!!
        assertTrue("left=${result.left}", result.left in 0.50f..0.58f)
        assertTrue("right=${result.right}", result.right in 0.92f..0.99f)
        assertTrue("top=${result.top}", result.top in 0.17f..0.23f)
        assertTrue("bottom=${result.bottom}", result.bottom in 0.50f..0.57f)
    }

    @Test
    fun detectsInsetCardOnLightBackground() {
        val w = 200
        val h = 300
        val bg = rgb(248, 248, 250)
        val card = rgb(36, 44, 62)
        val pixels = IntArray(w * h) { bg }

        fillRect(pixels, w, 24, 90, 175, 210, card)

        val result = TapRegionAnalyzer.detect(pixels, w, h, NormalizedPoint(0.5f, 0.5f))
        assertNotNull("Expected detected box for inset card", result)
        result!!
        assertTrue("left=${result.left}", result.left in 0.09f..0.15f)
        assertTrue("right=${result.right}", result.right in 0.85f..0.91f)
        assertTrue("top=${result.top}", result.top in 0.27f..0.33f)
        assertTrue("bottom=${result.bottom}", result.bottom in 0.67f..0.73f)
    }

    @Test
    fun fallsBackToColorRegionForIsolatedCircle() {
        val w = 200
        val h = 200
        val bg = rgb(250, 250, 250)
        val blob = rgb(220, 40, 40)
        val pixels = IntArray(w * h) { bg }

        val cx = 100
        val cy = 100
        val radius = 32
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                if (dx * dx + dy * dy <= radius * radius) {
                    pixels[y * w + x] = blob
                }
            }
        }

        val result = TapRegionAnalyzer.detect(pixels, w, h, NormalizedPoint(0.5f, 0.5f))
        assertNotNull("Expected fallback color-region box for circle", result)
        result!!
        assertTrue("left=${result.left}", result.left in 0.28f..0.38f)
        assertTrue("right=${result.right}", result.right in 0.62f..0.72f)
        assertTrue("top=${result.top}", result.top in 0.28f..0.38f)
        assertTrue("bottom=${result.bottom}", result.bottom in 0.62f..0.72f)
    }

    @Test
    fun returnsNullOnUniformBlankScreen() {
        val w = 200
        val h = 300
        val pixels = IntArray(w * h) { rgb(240, 240, 240) }
        val result = TapRegionAnalyzer.detect(pixels, w, h, NormalizedPoint(0.5f, 0.5f))
        assertNull("Expected null for uniform blank screen", result)
    }
}
