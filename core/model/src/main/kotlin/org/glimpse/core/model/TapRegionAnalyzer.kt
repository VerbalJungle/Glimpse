package org.glimpse.core.model

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin classical CV detector that finds the tightest rectangular UI/image region
 * (or, as a fallback, color-coherent foreground blob) surrounding a user tap point.
 */
object TapRegionAnalyzer {
    private const val MIN_DIMENSION = 24
    private const val EDGE_THRESHOLD = 30
    private const val STRONG_EDGE_THRESHOLD = 48
    private const val OUTSIDE_DIFF_THRESHOLD = 16
    private const val EDGE_COVERAGE_WITH_UNIFORM_OUTSIDE = 0.35f
    private const val UNIFORM_OUTSIDE_COVERAGE = 0.78f
    private const val STRONG_EDGE_COVERAGE = 0.88f
    private const val INTERIOR_CONTRAST_THRESHOLD = 22f
    private const val INTERIOR_EDGE_DENSITY_THRESHOLD = 0.03f

    private const val GROW_STEP_DIST = 32
    private const val GROW_SEED_DIST = 68
    private const val GROW_MAX_FRACTION = 0.65f

    fun detect(
        pixels: IntArray,
        width: Int,
        height: Int,
        tapPoint: NormalizedPoint,
    ): NormalizedRect? {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION || pixels.size < width * height) {
            return null
        }

        val pt = tapPoint.clamp()
        val tx = (pt.x * (width - 1)).roundToInt().coerceIn(0, width - 1)
        val ty = (pt.y * (height - 1)).roundToInt().coerceIn(0, height - 1)

        val gradX = IntArray(width * height)
        val gradY = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 1 until width) {
                gradX[rowOffset + x] = colorDist(pixels[rowOffset + x], pixels[rowOffset + x - 1])
            }
        }
        for (y in 1 until height) {
            val rowOffset = y * width
            val prevOffset = rowOffset - width
            for (x in 0 until width) {
                gradY[rowOffset + x] = colorDist(pixels[rowOffset + x], pixels[prevOffset + x])
            }
        }

        detectRectangularRegion(pixels, gradX, gradY, width, height, tx, ty)?.let { return it }
        return detectColorRegion(pixels, width, height, tx, ty)
    }

    private data class EdgeScanResult(
        val position: Int,
        val foundInterior: Boolean,
    )

    private fun detectRectangularRegion(
        pixels: IntArray,
        gradX: IntArray,
        gradY: IntArray,
        width: Int,
        height: Int,
        tx: Int,
        ty: Int,
    ): NormalizedRect? {
        val bandH = maxOf(12, height / 28)
        val initY0 = (ty - bandH).coerceAtLeast(0)
        val initY1 = (ty + bandH).coerceAtMost(height - 1)

        // Pass 1: horizontal scan over local band around tap Y.
        val left1 = scanLeft(pixels, gradX, width, height, tx, initY0, initY1).position
        val right1 = scanRight(pixels, gradX, width, height, tx, initY0, initY1).position

        // Pass 2: vertical scan across Pass-1 horizontal span.
        val top2 = scanUp(pixels, gradY, width, height, ty, left1, right1).position
        val bottom2 = scanDown(pixels, gradY, width, height, ty, left1, right1).position

        // Pass 3: refine horizontal bounds across Pass-2 vertical span.
        val leftRes = scanLeft(pixels, gradX, width, height, tx, top2, bottom2)
        val rightRes = scanRight(pixels, gradX, width, height, tx, top2, bottom2)

        // Pass 4: refine vertical bounds across Pass-3 horizontal span.
        val topRes = scanUp(pixels, gradY, width, height, ty, leftRes.position, rightRes.position)
        val bottomRes = scanDown(pixels, gradY, width, height, ty, leftRes.position, rightRes.position)

        val l = leftRes.position
        val r = rightRes.position
        val t = topRes.position
        val b = bottomRes.position
        if (r <= l || b <= t) return null

        val normW = (r - l + 1).toFloat() / width.toFloat()
        val normH = (b - t + 1).toFloat() / height.toFloat()
        val area = normW * normH

        if (normW < 0.06f || normH < 0.04f || area > 0.82f) return null
        if (normW > 0.95f && normH > 0.90f) return null

        val interiorSides =
            (if (leftRes.foundInterior) 1 else 0) +
                (if (rightRes.foundInterior) 1 else 0) +
                (if (topRes.foundInterior) 1 else 0) +
                (if (bottomRes.foundInterior) 1 else 0)
        if (interiorSides < 2) return null

        val hasContrast = hasBoundaryContrast(
            pixels = pixels,
            width = width,
            height = height,
            l = l,
            r = r,
            t = t,
            b = b,
            leftHit = leftRes.foundInterior,
            rightHit = rightRes.foundInterior,
            topHit = topRes.foundInterior,
            bottomHit = bottomRes.foundInterior,
        )
        val hasInteriorEdges = interiorEdgeDensity(gradX, gradY, width, l, r, t, b) >= INTERIOR_EDGE_DENSITY_THRESHOLD
        if (!hasContrast && !hasInteriorEdges) return null

        return NormalizedRect(
            left = l.toFloat() / width.toFloat(),
            top = t.toFloat() / height.toFloat(),
            right = (r + 1).toFloat() / width.toFloat(),
            bottom = (b + 1).toFloat() / height.toFloat(),
        ).clamp()
    }

    private fun scanLeft(
        pixels: IntArray,
        gradX: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        y0: Int,
        y1: Int,
    ): EdgeScanResult {
        val span = (y1 - y0 + 1)
        val margin = (span * 0.06f).roundToInt().coerceAtLeast(0)
        val sY = (y0 + margin).coerceAtMost(y1)
        val eY = (y1 - margin).coerceAtLeast(sY)
        val sampleCount = (eY - sY + 1).coerceAtLeast(1)

        var x = (startX - 1).coerceAtMost(width - 1)
        while (x >= 1) {
            var edges = 0
            var strongEdges = 0
            var outsideUniform = 0
            var outsideChecked = 0
            for (y in sY..eY) {
                val g = gradX[y * width + x]
                if (g >= EDGE_THRESHOLD) edges++
                if (g >= STRONG_EDGE_THRESHOLD) strongEdges++
                if (x >= 4 && y < eY) {
                    outsideChecked++
                    val out2 = pixels[y * width + (x - 2)]
                    val perpDiff = colorDist(out2, pixels[y * width + (x - 3)])
                    val alongDiff = colorDist(out2, pixels[(y + 1) * width + (x - 2)])
                    if (perpDiff <= OUTSIDE_DIFF_THRESHOLD && alongDiff <= OUTSIDE_DIFF_THRESHOLD) {
                        outsideUniform++
                    }
                }
            }
            val edgeCov = edges.toFloat() / sampleCount.toFloat()
            val strongCov = strongEdges.toFloat() / sampleCount.toFloat()
            val outUnif = if (outsideChecked > 0) outsideUniform.toFloat() / outsideChecked.toFloat() else 0f
            if ((edgeCov >= EDGE_COVERAGE_WITH_UNIFORM_OUTSIDE && outUnif >= UNIFORM_OUTSIDE_COVERAGE) ||
                strongCov >= STRONG_EDGE_COVERAGE
            ) {
                return EdgeScanResult(position = x, foundInterior = true)
            }
            x--
        }
        return EdgeScanResult(position = 0, foundInterior = false)
    }

    private fun scanRight(
        pixels: IntArray,
        gradX: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        y0: Int,
        y1: Int,
    ): EdgeScanResult {
        val span = (y1 - y0 + 1)
        val margin = (span * 0.06f).roundToInt().coerceAtLeast(0)
        val sY = (y0 + margin).coerceAtMost(y1)
        val eY = (y1 - margin).coerceAtLeast(sY)
        val sampleCount = (eY - sY + 1).coerceAtLeast(1)

        var x = (startX + 1).coerceAtLeast(0)
        while (x < width - 1) {
            var edges = 0
            var strongEdges = 0
            var outsideUniform = 0
            var outsideChecked = 0
            val nextX = x + 1
            for (y in sY..eY) {
                // gradX at (x + 1) measures diff between x (inside) and x + 1 (outside).
                val g = gradX[y * width + nextX]
                if (g >= EDGE_THRESHOLD) edges++
                if (g >= STRONG_EDGE_THRESHOLD) strongEdges++
                if (x + 3 < width && y < eY) {
                    outsideChecked++
                    val out2 = pixels[y * width + (x + 2)]
                    val perpDiff = colorDist(out2, pixels[y * width + (x + 3)])
                    val alongDiff = colorDist(out2, pixels[(y + 1) * width + (x + 2)])
                    if (perpDiff <= OUTSIDE_DIFF_THRESHOLD && alongDiff <= OUTSIDE_DIFF_THRESHOLD) {
                        outsideUniform++
                    }
                }
            }
            val edgeCov = edges.toFloat() / sampleCount.toFloat()
            val strongCov = strongEdges.toFloat() / sampleCount.toFloat()
            val outUnif = if (outsideChecked > 0) outsideUniform.toFloat() / outsideChecked.toFloat() else 0f
            if ((edgeCov >= EDGE_COVERAGE_WITH_UNIFORM_OUTSIDE && outUnif >= UNIFORM_OUTSIDE_COVERAGE) ||
                strongCov >= STRONG_EDGE_COVERAGE
            ) {
                return EdgeScanResult(position = x, foundInterior = true)
            }
            x++
        }
        return EdgeScanResult(position = width - 1, foundInterior = false)
    }

    private fun scanUp(
        pixels: IntArray,
        gradY: IntArray,
        width: Int,
        height: Int,
        startY: Int,
        x0: Int,
        x1: Int,
    ): EdgeScanResult {
        val span = (x1 - x0 + 1)
        val margin = (span * 0.06f).roundToInt().coerceAtLeast(0)
        val sX = (x0 + margin).coerceAtMost(x1)
        val eX = (x1 - margin).coerceAtLeast(sX)
        val sampleCount = (eX - sX + 1).coerceAtLeast(1)

        var y = (startY - 1).coerceAtMost(height - 1)
        while (y >= 1) {
            val rowOffset = y * width
            var edges = 0
            var strongEdges = 0
            var outsideUniform = 0
            var outsideChecked = 0
            val outRow2 = (y - 2) * width
            val outRow3 = (y - 3) * width
            for (x in sX..eX) {
                val g = gradY[rowOffset + x]
                if (g >= EDGE_THRESHOLD) edges++
                if (g >= STRONG_EDGE_THRESHOLD) strongEdges++
                if (y >= 4 && x < eX) {
                    outsideChecked++
                    val out2 = pixels[outRow2 + x]
                    val perpDiff = colorDist(out2, pixels[outRow3 + x])
                    val alongDiff = colorDist(out2, pixels[outRow2 + x + 1])
                    if (perpDiff <= OUTSIDE_DIFF_THRESHOLD && alongDiff <= OUTSIDE_DIFF_THRESHOLD) {
                        outsideUniform++
                    }
                }
            }
            val edgeCov = edges.toFloat() / sampleCount.toFloat()
            val strongCov = strongEdges.toFloat() / sampleCount.toFloat()
            val outUnif = if (outsideChecked > 0) outsideUniform.toFloat() / outsideChecked.toFloat() else 0f
            if ((edgeCov >= EDGE_COVERAGE_WITH_UNIFORM_OUTSIDE && outUnif >= UNIFORM_OUTSIDE_COVERAGE) ||
                strongCov >= STRONG_EDGE_COVERAGE
            ) {
                return EdgeScanResult(position = y, foundInterior = true)
            }
            y--
        }
        return EdgeScanResult(position = 0, foundInterior = false)
    }

    private fun scanDown(
        pixels: IntArray,
        gradY: IntArray,
        width: Int,
        height: Int,
        startY: Int,
        x0: Int,
        x1: Int,
    ): EdgeScanResult {
        val span = (x1 - x0 + 1)
        val margin = (span * 0.06f).roundToInt().coerceAtLeast(0)
        val sX = (x0 + margin).coerceAtMost(x1)
        val eX = (x1 - margin).coerceAtLeast(sX)
        val sampleCount = (eX - sX + 1).coerceAtLeast(1)

        var y = (startY + 1).coerceAtLeast(0)
        while (y < height - 1) {
            val nextRowOffset = (y + 1) * width
            var edges = 0
            var strongEdges = 0
            var outsideUniform = 0
            var outsideChecked = 0
            val outRow2 = (y + 2) * width
            val outRow3 = (y + 3) * width
            for (x in sX..eX) {
                val g = gradY[nextRowOffset + x]
                if (g >= EDGE_THRESHOLD) edges++
                if (g >= STRONG_EDGE_THRESHOLD) strongEdges++
                if (y + 3 < height && x < eX) {
                    outsideChecked++
                    val out2 = pixels[outRow2 + x]
                    val perpDiff = colorDist(out2, pixels[outRow3 + x])
                    val alongDiff = colorDist(out2, pixels[outRow2 + x + 1])
                    if (perpDiff <= OUTSIDE_DIFF_THRESHOLD && alongDiff <= OUTSIDE_DIFF_THRESHOLD) {
                        outsideUniform++
                    }
                }
            }
            val edgeCov = edges.toFloat() / sampleCount.toFloat()
            val strongCov = strongEdges.toFloat() / sampleCount.toFloat()
            val outUnif = if (outsideChecked > 0) outsideUniform.toFloat() / outsideChecked.toFloat() else 0f
            if ((edgeCov >= EDGE_COVERAGE_WITH_UNIFORM_OUTSIDE && outUnif >= UNIFORM_OUTSIDE_COVERAGE) ||
                strongCov >= STRONG_EDGE_COVERAGE
            ) {
                return EdgeScanResult(position = y, foundInterior = true)
            }
            y++
        }
        return EdgeScanResult(position = height - 1, foundInterior = false)
    }

    private fun hasBoundaryContrast(
        pixels: IntArray,
        width: Int,
        height: Int,
        l: Int,
        r: Int,
        t: Int,
        b: Int,
        leftHit: Boolean,
        rightHit: Boolean,
        topHit: Boolean,
        bottomHit: Boolean,
    ): Boolean {
        var totalDiff = 0L
        var count = 0
        if (leftHit && l >= 2 && l + 1 < width) {
            val step = maxOf(1, (b - t) / 16)
            var y = t
            while (y <= b) {
                totalDiff += colorDist(pixels[y * width + (l + 1)], pixels[y * width + (l - 2)])
                count++
                y += step
            }
        }
        if (rightHit && r + 2 < width && r >= 1) {
            val step = maxOf(1, (b - t) / 16)
            var y = t
            while (y <= b) {
                totalDiff += colorDist(pixels[y * width + (r - 1)], pixels[y * width + (r + 2)])
                count++
                y += step
            }
        }
        if (topHit && t >= 2 && t + 1 < height) {
            val step = maxOf(1, (r - l) / 16)
            var x = l
            while (x <= r) {
                totalDiff += colorDist(pixels[(t + 1) * width + x], pixels[(t - 2) * width + x])
                count++
                x += step
            }
        }
        if (bottomHit && b + 2 < height && b >= 1) {
            val step = maxOf(1, (r - l) / 16)
            var x = l
            while (x <= r) {
                totalDiff += colorDist(pixels[(b - 1) * width + x], pixels[(b + 2) * width + x])
                count++
                x += step
            }
        }
        if (count == 0) return false
        return (totalDiff.toFloat() / count.toFloat()) >= INTERIOR_CONTRAST_THRESHOLD
    }

    private fun interiorEdgeDensity(
        gradX: IntArray,
        gradY: IntArray,
        width: Int,
        l: Int,
        r: Int,
        t: Int,
        b: Int,
    ): Float {
        val innerL = (l + 2).coerceAtMost(r)
        val innerR = (r - 2).coerceAtLeast(innerL)
        val innerT = (t + 2).coerceAtMost(b)
        val innerB = (b - 2).coerceAtLeast(innerT)
        val stepX = maxOf(1, (innerR - innerL) / 32)
        val stepY = maxOf(1, (innerB - innerT) / 32)
        var strong = 0
        var total = 0
        var y = innerT
        while (y <= innerB) {
            val rowOffset = y * width
            var x = innerL
            while (x <= innerR) {
                total++
                if (gradX[rowOffset + x] >= EDGE_THRESHOLD || gradY[rowOffset + x] >= EDGE_THRESHOLD) {
                    strong++
                }
                x += stepX
            }
            y += stepY
        }
        return if (total > 0) strong.toFloat() / total.toFloat() else 0f
    }

    private fun detectColorRegion(
        pixels: IntArray,
        width: Int,
        height: Int,
        tx: Int,
        ty: Int,
    ): NormalizedRect? {
        val total = width * height
        val maxVisited = (total * GROW_MAX_FRACTION).toInt()
        val visited = BooleanArray(total)
        val queue = IntArray(maxVisited + 4)

        val seedIdx = ty * width + tx
        val seedColor = pixels[seedIdx]
        var head = 0
        var tail = 0
        visited[seedIdx] = true
        queue[tail++] = seedIdx

        var minX = tx
        var maxX = tx
        var minY = ty
        var maxY = ty

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % width
            val y = idx / width
            val curColor = pixels[idx]

            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0) {
                val nIdx = idx - 1
                if (!visited[nIdx] && canGrow(pixels[nIdx], curColor, seedColor)) {
                    visited[nIdx] = true
                    if (tail >= maxVisited) return null
                    queue[tail++] = nIdx
                }
            }
            if (x + 1 < width) {
                val nIdx = idx + 1
                if (!visited[nIdx] && canGrow(pixels[nIdx], curColor, seedColor)) {
                    visited[nIdx] = true
                    if (tail >= maxVisited) return null
                    queue[tail++] = nIdx
                }
            }
            if (y > 0) {
                val nIdx = idx - width
                if (!visited[nIdx] && canGrow(pixels[nIdx], curColor, seedColor)) {
                    visited[nIdx] = true
                    if (tail >= maxVisited) return null
                    queue[tail++] = nIdx
                }
            }
            if (y + 1 < height) {
                val nIdx = idx + width
                if (!visited[nIdx] && canGrow(pixels[nIdx], curColor, seedColor)) {
                    visited[nIdx] = true
                    if (tail >= maxVisited) return null
                    queue[tail++] = nIdx
                }
            }
        }

        val box = NormalizedRect(
            left = minX.toFloat() / width.toFloat(),
            top = minY.toFloat() / height.toFloat(),
            right = (maxX + 1).toFloat() / width.toFloat(),
            bottom = (maxY + 1).toFloat() / height.toFloat(),
        ).expanded(0.01f)

        val area = box.width * box.height
        return if (box.width >= 0.05f && box.height >= 0.04f && area <= 0.70f) box else null
    }

    private fun canGrow(neighbor: Int, current: Int, seed: Int): Boolean =
        colorDist(neighbor, current) <= GROW_STEP_DIST && colorDist(neighbor, seed) <= GROW_SEED_DIST

    private fun colorDist(a: Int, b: Int): Int {
        val dr = abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
        val dg = abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
        val db = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db
    }
}
