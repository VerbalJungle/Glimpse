package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RegionBoxTest {

    @Test
    fun movePreservesSizeAndClampsAtEdges() {
        val rect = NormalizedRect(0.2f, 0.3f, 0.5f, 0.6f)

        val moved = RegionBoxEngine.move(rect, 0.1f, -0.1f)
        assertEquals(0.3f, moved.left, 1e-5f)
        assertEquals(0.2f, moved.top, 1e-5f)
        assertEquals(0.3f, moved.width, 1e-5f)
        assertEquals(0.3f, moved.height, 1e-5f)

        val clampedBottomRight = RegionBoxEngine.move(rect, 0.9f, 0.9f)
        assertEquals(0.7f, clampedBottomRight.left, 1e-5f)
        assertEquals(0.7f, clampedBottomRight.top, 1e-5f)
        assertEquals(1.0f, clampedBottomRight.right, 1e-5f)
        assertEquals(1.0f, clampedBottomRight.bottom, 1e-5f)

        val clampedTopLeft = RegionBoxEngine.move(rect, -0.8f, -0.8f)
        assertEquals(0.0f, clampedTopLeft.left, 1e-5f)
        assertEquals(0.0f, clampedTopLeft.top, 1e-5f)
        assertEquals(0.3f, clampedTopLeft.right, 1e-5f)
        assertEquals(0.3f, clampedTopLeft.bottom, 1e-5f)
    }

    @Test
    fun resizeAllCornersKeepsOppositeAnchoredAndEnforcesMinimums() {
        val rect = NormalizedRect(0.2f, 0.2f, 0.6f, 0.6f)

        val tl = RegionBoxEngine.resizeCorner(rect, BoxCorner.TOP_LEFT, NormalizedPoint(0.9f, 0.9f))
        assertEquals(0.6f, tl.right, 1e-5f)
        assertEquals(0.6f, tl.bottom, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_WIDTH, tl.width, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_HEIGHT, tl.height, 1e-5f)

        val tr = RegionBoxEngine.resizeCorner(rect, BoxCorner.TOP_RIGHT, NormalizedPoint(0.1f, 0.9f))
        assertEquals(0.2f, tr.left, 1e-5f)
        assertEquals(0.6f, tr.bottom, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_WIDTH, tr.width, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_HEIGHT, tr.height, 1e-5f)

        val bl = RegionBoxEngine.resizeCorner(rect, BoxCorner.BOTTOM_LEFT, NormalizedPoint(0.9f, 0.1f))
        assertEquals(0.6f, bl.right, 1e-5f)
        assertEquals(0.2f, bl.top, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_WIDTH, bl.width, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_HEIGHT, bl.height, 1e-5f)

        val br = RegionBoxEngine.resizeCorner(rect, BoxCorner.BOTTOM_RIGHT, NormalizedPoint(0.1f, 0.1f))
        assertEquals(0.2f, br.left, 1e-5f)
        assertEquals(0.2f, br.top, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_WIDTH, br.width, 1e-5f)
        assertEquals(RegionBoxEngine.MIN_BOX_HEIGHT, br.height, 1e-5f)
    }

    @Test
    fun pickBestAssistCandidatePrefersImageLikeAndFiltersHugeContainers() {
        val fullWebView = AssistBoundsCandidate(
            bounds = NormalizedRect(0.0f, 0.1f, 1.0f, 0.9f), // area 0.80, non-image
            isImageLike = false,
        )
        val cardContainer = AssistBoundsCandidate(
            bounds = NormalizedRect(0.05f, 0.2f, 0.95f, 0.7f), // area 0.45, non-image
            isImageLike = false,
        )
        val photo = AssistBoundsCandidate(
            bounds = NormalizedRect(0.1f, 0.25f, 0.9f, 0.55f), // area 0.24, image
            isImageLike = true,
        )

        val tapInsidePhoto = NormalizedPoint(0.5f, 0.4f)
        assertEquals(photo.bounds, RegionBoxEngine.pickBestAssistCandidate(listOf(fullWebView, cardContainer, photo), tapInsidePhoto))

        val tapOnlyInWebView = NormalizedPoint(0.5f, 0.85f)
        assertNull(RegionBoxEngine.pickBestAssistCandidate(listOf(fullWebView, cardContainer, photo), tapOnlyInWebView))

        val tapInCard = NormalizedPoint(0.5f, 0.65f)
        val cardMatch = RegionBoxEngine.pickBestAssistCandidate(listOf(fullWebView, cardContainer, photo), tapInCard)
        assertNotNull(cardMatch)
        assertEquals(cardContainer.bounds, cardMatch)

        val tapOutsideAll = NormalizedPoint(0.5f, 0.02f)
        assertNull(RegionBoxEngine.pickBestAssistCandidate(listOf(fullWebView, cardContainer, photo), tapOutsideAll))
    }
}
