package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {

    @Test
    fun fromPoints_computesClampedBoundingBox() {
        val points = listOf(
            NormalizedPoint(-0.1f, 0.2f),
            NormalizedPoint(0.5f, 0.8f),
            NormalizedPoint(1.2f, 0.4f),
        )
        val rect = NormalizedRect.fromPoints(points)
        assertEquals(0f, rect.left, 0.0001f)
        assertEquals(0.2f, rect.top, 0.0001f)
        assertEquals(1f, rect.right, 0.0001f)
        assertEquals(0.8f, rect.bottom, 0.0001f)
        assertEquals(1f, rect.width, 0.0001f)
        assertEquals(0.6f, rect.height, 0.0001f)
    }

    @Test
    fun fromPoints_emptyReturnsEmptyRect() {
        val rect = NormalizedRect.fromPoints(emptyList())
        assertTrue(rect.isEmpty)
        assertEquals(NormalizedRect.EMPTY, rect)
    }

    @Test
    fun intersects_detectsOverlapAndSeparation() {
        val a = NormalizedRect(0.1f, 0.1f, 0.4f, 0.4f)
        val b = NormalizedRect(0.3f, 0.3f, 0.6f, 0.6f)
        val c = NormalizedRect(0.5f, 0.5f, 0.9f, 0.9f)
        assertTrue(a.intersects(b))
        assertTrue(b.intersects(c))
        assertFalse(a.intersects(c))
    }

    @Test
    fun expanded_clampsToBounds() {
        val a = NormalizedRect(0.02f, 0.02f, 0.98f, 0.98f)
        val expanded = a.expanded(0.1f)
        assertEquals(0f, expanded.left, 0.0001f)
        assertEquals(0f, expanded.top, 0.0001f)
        assertEquals(1f, expanded.right, 0.0001f)
        assertEquals(1f, expanded.bottom, 0.0001f)
    }
}
