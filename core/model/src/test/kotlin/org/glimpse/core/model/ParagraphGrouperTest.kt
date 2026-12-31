package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ParagraphGrouperTest {

    private fun block(id: String, text: String, l: Float, t: Float, r: Float, b: Float): TextBlock =
        TextBlock(
            id = id,
            text = text,
            bounds = NormalizedRect(l, t, r, b),
            confidence = 0.99f,
        )

    @Test
    fun mergesWrappedParagraphAndDehyphenates() {
        val blocks = listOf(
            block("1", "This is a long sen-", 0.1f, 0.20f, 0.9f, 0.23f),
            block("2", "tence wrapped onto", 0.1f, 0.24f, 0.85f, 0.27f),
            block("3", "a third line.", 0.1f, 0.28f, 0.55f, 0.31f),
        )
        val paragraphs = ParagraphGrouper.group(blocks)
        assertEquals(1, paragraphs.size)
        assertEquals("This is a long sentence wrapped onto a third line.", paragraphs[0].originalText)
        assertEquals(3, paragraphs[0].lineCount)
        assertEquals(listOf("1", "2", "3"), paragraphs[0].sourceBlockIds)
    }

    @Test
    fun keepsHeadingSeparateFromBodyText() {
        val blocks = listOf(
            block("h1", "Big Headline", 0.1f, 0.10f, 0.8f, 0.16f), // height 0.06
            block("b1", "Smaller body line", 0.1f, 0.17f, 0.8f, 0.195f), // height 0.025 (ratio 2.4)
        )
        val paragraphs = ParagraphGrouper.group(blocks)
        assertEquals(2, paragraphs.size)
        assertEquals("Big Headline", paragraphs[0].originalText)
        assertEquals("Smaller body line", paragraphs[1].originalText)
    }

    @Test
    fun keepsTwoColumnLayoutSeparate() {
        val blocks = listOf(
            block("l1", "Left column one", 0.05f, 0.20f, 0.42f, 0.23f),
            block("r1", "Right column one", 0.58f, 0.20f, 0.95f, 0.23f),
            block("l2", "Left column two", 0.05f, 0.24f, 0.42f, 0.27f),
            block("r2", "Right column two", 0.58f, 0.24f, 0.95f, 0.27f),
        )
        val paragraphs = ParagraphGrouper.group(blocks)
        assertEquals(2, paragraphs.size)
        assertEquals("Left column one Left column two", paragraphs[0].originalText)
        assertEquals("Right column one Right column two", paragraphs[1].originalText)
    }

    @Test
    fun splitsParagraphsOnLargeGapAndBullets() {
        val blocks = listOf(
            block("1", "First paragraph", 0.1f, 0.10f, 0.7f, 0.13f),
            block("2", "Second paragraph", 0.1f, 0.25f, 0.7f, 0.28f),
            block("3", "• Item one", 0.1f, 0.29f, 0.6f, 0.32f),
            block("4", "• Item two", 0.1f, 0.33f, 0.6f, 0.36f),
            block("5", "1. Numbered", 0.1f, 0.37f, 0.6f, 0.40f),
        )
        val paragraphs = ParagraphGrouper.group(blocks)
        assertEquals(5, paragraphs.size)
    }

    @Test
    fun filtersNumericNoiseWhenRequested() {
        val blocks = listOf(
            block("time", "12:45", 0.05f, 0.02f, 0.15f, 0.04f),
            block("batt", "94%", 0.85f, 0.02f, 0.95f, 0.04f),
            block("num", "42", 0.50f, 0.10f, 0.56f, 0.13f),
            block("word", "Hello", 0.10f, 0.20f, 0.40f, 0.23f),
        )
        val filtered = ParagraphGrouper.group(blocks, filterTranslatable = true)
        assertEquals(1, filtered.size)
        assertEquals("Hello", filtered[0].originalText)

        val unfiltered = ParagraphGrouper.group(blocks, filterTranslatable = false)
        assertEquals(4, unfiltered.size)
    }
}
