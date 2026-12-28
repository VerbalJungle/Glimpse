package org.glimpse.core.model

import kotlin.math.abs
import kotlin.math.roundToInt

data class TextCursor(
    val blockIndex: Int,
    val charOffset: Int,
) : Comparable<TextCursor> {
    override fun compareTo(other: TextCursor): Int {
        val blockCmp = blockIndex.compareTo(other.blockIndex)
        return if (blockCmp != 0) blockCmp else charOffset.compareTo(other.charOffset)
    }
}

data class TextSelectionSpan(
    val start: TextCursor,
    val end: TextCursor,
) {
    fun normalized(): TextSelectionSpan =
        if (start <= end) this else TextSelectionSpan(start = end, end = start)

    val isEmpty: Boolean
        get() {
            val n = normalized()
            return n.start == n.end
        }
}

data class TextHighlightSlice(
    val blockIndex: Int,
    val bounds: NormalizedRect,
)

data class SelectionHandleAnchor(
    val x: Float,
    val topY: Float,
    val bottomY: Float,
) {
    val midY: Float get() = (topY + bottomY) / 2f
}

data class SelectionHandleAnchors(
    val start: SelectionHandleAnchor,
    val end: SelectionHandleAnchor,
)

object TextSelectionEngine {

    fun isSameVisualLine(a: TextBlock, b: TextBlock): Boolean {
        val minH = minOf(a.bounds.height, b.bounds.height)
        if (minH <= 0f) return false
        val overlap = minOf(a.bounds.bottom, b.bounds.bottom) - maxOf(a.bounds.top, b.bounds.top)
        return overlap >= minH * 0.45f || abs(a.bounds.centerY - b.bounds.centerY) <= minH * 0.5f
    }

    fun sortInReadingOrder(blocks: List<TextBlock>): List<TextBlock> {
        if (blocks.size <= 1) return blocks
        val byTop = blocks.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
        val lines = mutableListOf<MutableList<TextBlock>>()
        for (block in byTop) {
            val matchingLine = lines.firstOrNull { line ->
                val representative = line.first()
                isSameVisualLine(representative, block)
            }
            if (matchingLine != null) {
                matchingLine.add(block)
            } else {
                lines.add(mutableListOf(block))
            }
        }
        return lines
            .sortedBy { line -> line.map { it.bounds.centerY }.average() }
            .flatMap { line -> line.sortedBy { it.bounds.left } }
    }

    fun charOffsetToX(block: TextBlock, charOffset: Int): Float {
        if (block.text.isEmpty()) return block.bounds.left
        val frac = charOffset.coerceIn(0, block.text.length).toFloat() / block.text.length.toFloat()
        return block.bounds.left + frac * block.bounds.width
    }

    fun xToCharOffset(block: TextBlock, x: Float): Int {
        if (block.text.isEmpty()) return 0
        if (x <= block.bounds.left) return 0
        if (x >= block.bounds.right) return block.text.length
        val width = block.bounds.width
        if (width <= 0f) return 0
        return (((x - block.bounds.left) / width) * block.text.length)
            .roundToInt()
            .coerceIn(0, block.text.length)
    }

    fun spanForBlock(blocks: List<TextBlock>, blockIndex: Int): TextSelectionSpan? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        if (block.text.isEmpty()) return null
        return TextSelectionSpan(
            start = TextCursor(blockIndex, 0),
            end = TextCursor(blockIndex, block.text.length),
        )
    }

    fun spanForWordAt(
        blocks: List<TextBlock>,
        blockIndex: Int,
        normalizedX: Float,
    ): TextSelectionSpan? {
        val block = blocks.getOrNull(blockIndex) ?: return null
        val text = block.text
        if (text.isEmpty()) return null

        var index = xToCharOffset(block, normalizedX).coerceIn(0, text.lastIndex)
        if (text[index].isWhitespace()) {
            index = when {
                index > 0 && !text[index - 1].isWhitespace() -> index - 1
                index < text.lastIndex && !text[index + 1].isWhitespace() -> index + 1
                else -> return spanForBlock(blocks, blockIndex)
            }
        }

        var wordStart = index
        while (wordStart > 0 && !text[wordStart - 1].isWhitespace()) {
            wordStart--
        }
        var wordEnd = index + 1
        while (wordEnd < text.length && !text[wordEnd].isWhitespace()) {
            wordEnd++
        }

        return if (wordStart < wordEnd) {
            TextSelectionSpan(
                start = TextCursor(blockIndex, wordStart),
                end = TextCursor(blockIndex, wordEnd),
            )
        } else {
            spanForBlock(blocks, blockIndex)
        }
    }

    fun spanForRegion(blocks: List<TextBlock>, region: SelectionRegion): TextSelectionSpan? {
        var firstIdx = -1
        var lastIdx = -1
        for (i in blocks.indices) {
            val block = blocks[i]
            if (block.text.isNotBlank() && block.bounds.intersects(region.boundingBox)) {
                if (firstIdx == -1) firstIdx = i
                lastIdx = i
            }
        }
        if (firstIdx == -1 || lastIdx == -1) return null
        return TextSelectionSpan(
            start = TextCursor(firstIdx, 0),
            end = TextCursor(lastIdx, blocks[lastIdx].text.length),
        )
    }

    fun nearestCursor(blocks: List<TextBlock>, point: NormalizedPoint): TextCursor? {
        if (blocks.isEmpty()) return null

        // Direct hit inside any block bounds (prefer smallest area when overlapping).
        val containing = blocks.indices.filter { blocks[it].bounds.contains(point) }
        if (containing.isNotEmpty()) {
            val bestIdx = containing.minBy { idx ->
                val b = blocks[idx].bounds
                b.width * b.height
            }
            return TextCursor(bestIdx, xToCharOffset(blocks[bestIdx], point.x))
        }

        // Group reading-order blocks into visual lines.
        val lines = mutableListOf<MutableList<Int>>()
        for (i in blocks.indices) {
            val block = blocks[i]
            val currentLine = lines.lastOrNull()
            if (currentLine != null && isSameVisualLine(blocks[currentLine.first()], block)) {
                currentLine.add(i)
            } else {
                lines.add(mutableListOf(i))
            }
        }

        val bestLine = lines.minWith(
            compareBy(
                { line ->
                    val top = line.minOf { blocks[it].bounds.top }
                    val bottom = line.maxOf { blocks[it].bounds.bottom }
                    when {
                        point.y < top -> top - point.y
                        point.y > bottom -> point.y - bottom
                        else -> 0f
                    }
                },
                { line ->
                    val avgCenterY = line.map { blocks[it].bounds.centerY }.average()
                    abs(point.y - avgCenterY)
                },
            ),
        )

        val bestIdx = bestLine.minWith(
            compareBy(
                { idx ->
                    val b = blocks[idx].bounds
                    when {
                        point.x < b.left -> b.left - point.x
                        point.x > b.right -> point.x - b.right
                        else -> 0f
                    }
                },
                { idx -> abs(point.x - blocks[idx].bounds.centerX) },
            ),
        )

        return TextCursor(bestIdx, xToCharOffset(blocks[bestIdx], point.x))
    }

    fun spanFromAnchorAndMoving(
        blocks: List<TextBlock>,
        anchor: TextCursor,
        moving: TextCursor,
    ): TextSelectionSpan {
        val normalized = TextSelectionSpan(anchor, moving).normalized()
        if (!normalized.isEmpty) return normalized

        val block = blocks.getOrNull(normalized.start.blockIndex) ?: return normalized
        val len = block.text.length
        if (len == 0) return normalized

        val offset = normalized.start.charOffset.coerceIn(0, len)
        return if (offset < len) {
            TextSelectionSpan(
                start = TextCursor(normalized.start.blockIndex, offset),
                end = TextCursor(normalized.start.blockIndex, offset + 1),
            )
        } else {
            TextSelectionSpan(
                start = TextCursor(normalized.start.blockIndex, (offset - 1).coerceAtLeast(0)),
                end = TextCursor(normalized.start.blockIndex, offset),
            )
        }
    }

    fun extractText(blocks: List<TextBlock>, span: TextSelectionSpan): String {
        if (blocks.isEmpty()) return ""
        val n = span.normalized()
        val startBlockIdx = n.start.blockIndex.coerceIn(0, blocks.lastIndex)
        val endBlockIdx = n.end.blockIndex.coerceIn(startBlockIdx, blocks.lastIndex)

        val sb = StringBuilder()
        var prevIdx = -1
        for (i in startBlockIdx..endBlockIdx) {
            val block = blocks[i]
            val text = block.text
            if (text.isEmpty()) continue
            val startChar = if (i == startBlockIdx) n.start.charOffset.coerceIn(0, text.length) else 0
            val endChar = if (i == endBlockIdx) n.end.charOffset.coerceIn(startChar, text.length) else text.length
            if (startChar >= endChar) continue
            val slice = text.substring(startChar, endChar)
            if (prevIdx != -1) {
                sb.append(if (isSameVisualLine(blocks[prevIdx], block)) ' ' else '\n')
            }
            sb.append(slice)
            prevIdx = i
        }
        return sb.toString().trim()
    }

    fun computeHighlights(blocks: List<TextBlock>, span: TextSelectionSpan): List<TextHighlightSlice> {
        if (blocks.isEmpty()) return emptyList()
        val n = span.normalized()
        val startBlockIdx = n.start.blockIndex.coerceIn(0, blocks.lastIndex)
        val endBlockIdx = n.end.blockIndex.coerceIn(startBlockIdx, blocks.lastIndex)

        val result = mutableListOf<TextHighlightSlice>()
        for (i in startBlockIdx..endBlockIdx) {
            val block = blocks[i]
            val len = block.text.length
            if (len == 0) continue
            val startChar = if (i == startBlockIdx) n.start.charOffset.coerceIn(0, len) else 0
            val endChar = if (i == endBlockIdx) n.end.charOffset.coerceIn(startChar, len) else len
            if (startChar >= endChar) continue
            val bounds = NormalizedRect(
                left = charOffsetToX(block, startChar),
                top = block.bounds.top,
                right = charOffsetToX(block, endChar),
                bottom = block.bounds.bottom,
            )
            result.add(TextHighlightSlice(blockIndex = i, bounds = bounds))
        }
        return result
    }

    fun computeHandleAnchors(blocks: List<TextBlock>, span: TextSelectionSpan): SelectionHandleAnchors? {
        if (blocks.isEmpty()) return null
        val n = span.normalized()
        if (n.isEmpty) return null
        val startBlock = blocks.getOrNull(n.start.blockIndex) ?: return null
        val endBlock = blocks.getOrNull(n.end.blockIndex) ?: return null
        return SelectionHandleAnchors(
            start = SelectionHandleAnchor(
                x = charOffsetToX(startBlock, n.start.charOffset),
                topY = startBlock.bounds.top,
                bottomY = startBlock.bounds.bottom,
            ),
            end = SelectionHandleAnchor(
                x = charOffsetToX(endBlock, n.end.charOffset),
                topY = endBlock.bounds.top,
                bottomY = endBlock.bounds.bottom,
            ),
        )
    }
}
