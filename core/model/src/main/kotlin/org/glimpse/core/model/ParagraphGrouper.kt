package org.glimpse.core.model

import kotlin.math.abs

data class TextParagraph(
    val id: String,
    val originalText: String,
    val bounds: NormalizedRect,
    val lineCount: Int,
    val averageLineHeight: Float,
    val sourceBlockIds: List<String>,
)

object ParagraphGrouper {
    private val NUMBERED_LIST_REGEX = Regex("""^\d+[.)]\s+""")

    fun group(
        blocks: List<TextBlock>,
        filterTranslatable: Boolean = true,
    ): List<TextParagraph> {
        val filtered = blocks.filter { block ->
            if (block.text.isBlank()) return@filter false
            if (!filterTranslatable) return@filter true
            block.text.count { it.isLetter() } >= 2
        }
        if (filtered.isEmpty()) return emptyList()

        val sorted = TextSelectionEngine.sortInReadingOrder(filtered)
        val lines = buildVisualLines(sorted)
        val paragraphs = mutableListOf<MutableParagraph>()

        for (line in lines) {
            val match = if (startsWithListBullet(line.text)) {
                null
            } else {
                paragraphs.lastOrNull { para -> canMergeIntoParagraph(para, line) }
            }
            if (match != null) {
                match.addLine(line)
            } else {
                paragraphs.add(MutableParagraph(line))
            }
        }

        return paragraphs.map { it.toTextParagraph() }
    }

    private fun buildVisualLines(sorted: List<TextBlock>): List<VisualLine> {
        val lines = mutableListOf<VisualLine>()
        for (block in sorted) {
            val prevLine = lines.lastOrNull()
            if (prevLine != null && canMergeSameLine(prevLine.lastBlock, block)) {
                prevLine.addBlock(block)
            } else {
                lines.add(VisualLine(block))
            }
        }
        return lines
    }

    private fun canMergeSameLine(prev: TextBlock, next: TextBlock): Boolean {
        if (!TextSelectionEngine.isSameVisualLine(prev, next)) return false
        val avgH = (prev.bounds.height + next.bounds.height) / 2f
        val gap = next.bounds.left - prev.bounds.right
        val maxGap = maxOf(avgH * 1.8f, 0.045f)
        return gap in (-avgH * 0.5f)..maxGap
    }

    private fun canMergeIntoParagraph(para: MutableParagraph, line: VisualLine): Boolean {
        val minH = minOf(para.averageLineHeight, line.averageLineHeight)
        val maxH = maxOf(para.averageLineHeight, line.averageLineHeight)
        if (minH <= 0f || maxH / minH > 1.45f) return false

        val lastBounds = para.lastLine.bounds
        val nextBounds = line.bounds
        val verticalGap = nextBounds.top - lastBounds.bottom
        if (verticalGap < -minH * 0.35f || verticalGap > maxH * 0.95f) return false

        val overlapW = minOf(nextBounds.right, para.bounds.right) - maxOf(nextBounds.left, para.bounds.left)
        val minW = minOf(nextBounds.width, para.bounds.width)
        val hasOverlap = minW > 0f && (overlapW / minW) >= 0.45f

        val leftDelta = abs(nextBounds.left - para.bounds.left)
        val isLeftAligned = leftDelta <= maxOf(maxH * 1.6f, 0.04f) &&
            leftDelta <= 0.18f &&
            nextBounds.right <= para.bounds.right + maxOf(maxH * 3f, 0.12f)

        return hasOverlap || isLeftAligned
    }

    private fun startsWithListBullet(text: String): Boolean {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("•") ||
            trimmed.startsWith("·") ||
            trimmed.startsWith("▪") ||
            trimmed.startsWith("- ") ||
            trimmed.startsWith("* ") ||
            NUMBERED_LIST_REGEX.containsMatchIn(trimmed)
    }

    internal fun joinLines(previous: String, next: String): String {
        val p = previous.trimEnd()
        val n = next.trimStart()
        if (p.isEmpty()) return n
        if (n.isEmpty()) return p
        val shouldDehyphenate = p.length >= 2 &&
            p.endsWith('-') &&
            !p.endsWith("--") &&
            !p[p.lastIndex - 1].isWhitespace() &&
            n.first().isLowerCase()
        return if (shouldDehyphenate) {
            p.dropLast(1) + n
        } else {
            "$p $n"
        }
    }

    private fun union(a: NormalizedRect, b: NormalizedRect): NormalizedRect = NormalizedRect(
        left = minOf(a.left, b.left),
        top = minOf(a.top, b.top),
        right = maxOf(a.right, b.right),
        bottom = maxOf(a.bottom, b.bottom),
    ).clamp()

    private class VisualLine(first: TextBlock) {
        val blocks = mutableListOf(first)
        var bounds: NormalizedRect = first.bounds
        private var heightSum: Float = first.bounds.height

        val lastBlock: TextBlock get() = blocks.last()
        val averageLineHeight: Float get() = heightSum / blocks.size.toFloat()
        val text: String get() = blocks.joinToString(" ") { it.text.trim() }

        fun addBlock(block: TextBlock) {
            blocks.add(block)
            bounds = union(bounds, block.bounds)
            heightSum += block.bounds.height
        }
    }

    private class MutableParagraph(firstLine: VisualLine) {
        val lines = mutableListOf(firstLine)
        var bounds: NormalizedRect = firstLine.bounds
        private var heightSum: Float = firstLine.averageLineHeight

        val lastLine: VisualLine get() = lines.last()
        val averageLineHeight: Float get() = heightSum / lines.size.toFloat()

        fun addLine(line: VisualLine) {
            lines.add(line)
            bounds = union(bounds, line.bounds)
            heightSum += line.averageLineHeight
        }

        fun toTextParagraph(): TextParagraph {
            val firstId = lines.first().blocks.first().id
            var merged = lines.first().text
            for (i in 1 until lines.size) {
                merged = joinLines(merged, lines[i].text)
            }
            return TextParagraph(
                id = "p_$firstId",
                originalText = merged,
                bounds = bounds,
                lineCount = lines.size,
                averageLineHeight = averageLineHeight,
                sourceBlockIds = lines.flatMap { line -> line.blocks.map { it.id } },
            )
        }
    }
}
