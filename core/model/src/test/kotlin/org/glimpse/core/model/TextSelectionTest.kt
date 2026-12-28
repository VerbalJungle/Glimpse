package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSelectionTest {

    @Test
    fun sortInReadingOrder_ordersLinesAndSameLineBlocksWithJitter() {
        val blocks = listOf(
            TextBlock("b3", "World", NormalizedRect(0.42f, 0.11f, 0.65f, 0.16f), 0.9f),
            TextBlock("b2", "Line2", NormalizedRect(0.10f, 0.30f, 0.40f, 0.35f), 0.9f),
            TextBlock("b1", "Hello", NormalizedRect(0.10f, 0.10f, 0.35f, 0.15f), 0.9f),
        )
        val sorted = TextSelectionEngine.sortInReadingOrder(blocks)
        assertEquals(listOf("b1", "b3", "b2"), sorted.map { it.id })
    }

    @Test
    fun spanForWordAt_selectsTappedWord() {
        val blocks = listOf(
            TextBlock("0", "Alpha Beta Gamma", NormalizedRect(0.1f, 0.1f, 0.9f, 0.15f), 0.9f),
        )
        // "Beta" sits around 0.375..0.625 horizontally (index 6..10 of 16)
        val span = TextSelectionEngine.spanForWordAt(blocks, 0, 0.5f)
        assertNotNull(span)
        assertEquals("Beta", TextSelectionEngine.extractText(blocks, span!!))
    }

    @Test
    fun extractTextAndHighlights_acrossThreeLinesAndSameLine() {
        val blocks = listOf(
            TextBlock("0", "Hello", NormalizedRect(0.10f, 0.10f, 0.30f, 0.15f), 0.9f),
            TextBlock("1", "world", NormalizedRect(0.32f, 0.10f, 0.52f, 0.15f), 0.9f),
            TextBlock("2", "Middle line", NormalizedRect(0.10f, 0.25f, 0.50f, 0.30f), 0.9f),
            TextBlock("3", "End here", NormalizedRect(0.10f, 0.40f, 0.50f, 0.45f), 0.9f),
        )
        // From "llo" (offset 2) in block 0 to "End" (offset 3) in block 3
        val span = TextSelectionSpan(
            start = TextCursor(blockIndex = 0, charOffset = 2),
            end = TextCursor(blockIndex = 3, charOffset = 3),
        )
        val text = TextSelectionEngine.extractText(blocks, span)
        assertEquals("llo world\nMiddle line\nEnd", text)

        val highlights = TextSelectionEngine.computeHighlights(blocks, span)
        assertEquals(4, highlights.size)
        assertEquals(0.10f + (2f / 5f) * 0.20f, highlights[0].bounds.left, 0.0001f)
        assertEquals(0.10f + (3f / 8f) * 0.40f, highlights[3].bounds.right, 0.0001f)
    }

    @Test
    fun spanFromAnchorAndMoving_handlesReverseDragAndPreventsCollapse() {
        val blocks = listOf(
            TextBlock("0", "First", NormalizedRect(0.1f, 0.1f, 0.4f, 0.15f), 0.9f),
            TextBlock("1", "Second", NormalizedRect(0.1f, 0.2f, 0.4f, 0.25f), 0.9f),
        )

        val reversed = TextSelectionEngine.spanFromAnchorAndMoving(
            blocks = blocks,
            anchor = TextCursor(1, 4),
            moving = TextCursor(0, 1),
        )
        assertEquals(TextCursor(0, 1), reversed.start)
        assertEquals(TextCursor(1, 4), reversed.end)

        val collapsed = TextSelectionEngine.spanFromAnchorAndMoving(
            blocks = blocks,
            anchor = TextCursor(0, 2),
            moving = TextCursor(0, 2),
        )
        assertTrue(!collapsed.isEmpty)
        assertEquals(TextCursor(0, 2), collapsed.start)
        assertEquals(TextCursor(0, 3), collapsed.end)

        val collapsedAtEnd = TextSelectionEngine.spanFromAnchorAndMoving(
            blocks = blocks,
            anchor = TextCursor(0, 5),
            moving = TextCursor(0, 5),
        )
        assertEquals(TextCursor(0, 4), collapsedAtEnd.start)
        assertEquals(TextCursor(0, 5), collapsedAtEnd.end)
    }

    @Test
    fun nearestCursor_snapsAcrossMarginsAndLineGaps() {
        val blocks = listOf(
            TextBlock("0", "Top", NormalizedRect(0.2f, 0.1f, 0.6f, 0.15f), 0.9f),
            TextBlock("1", "Bottom", NormalizedRect(0.2f, 0.4f, 0.8f, 0.45f), 0.9f),
        )
        // Far right margin on line 1
        assertEquals(TextCursor(0, 3), TextSelectionEngine.nearestCursor(blocks, NormalizedPoint(0.95f, 0.12f)))
        // Gap closer to line 2, left margin
        assertEquals(TextCursor(1, 0), TextSelectionEngine.nearestCursor(blocks, NormalizedPoint(0.05f, 0.35f)))
    }
}
