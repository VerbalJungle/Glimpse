package org.glimpse.core.model

data class NormalizedPoint(
    val x: Float,
    val y: Float,
) {
    fun clamp(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f),
    )
}

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val isEmpty: Boolean get() = width <= 0f || height <= 0f
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun contains(point: NormalizedPoint): Boolean =
        point.x in left..right && point.y in top..bottom

    fun intersects(other: NormalizedRect): Boolean =
        !isEmpty && !other.isEmpty &&
            left < other.right && right > other.left &&
            top < other.bottom && bottom > other.top

    fun expanded(margin: Float): NormalizedRect = NormalizedRect(
        left = left - margin,
        top = top - margin,
        right = right + margin,
        bottom = bottom + margin,
    ).clamp()

    fun clamp(): NormalizedRect {
        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(0f, 1f)
        val b = bottom.coerceIn(0f, 1f)
        return NormalizedRect(
            left = minOf(l, r),
            top = minOf(t, b),
            right = maxOf(l, r),
            bottom = maxOf(t, b),
        )
    }

    companion object {
        val FULL = NormalizedRect(0f, 0f, 1f, 1f)
        val EMPTY = NormalizedRect(0f, 0f, 0f, 0f)

        fun fromPoints(points: List<NormalizedPoint>): NormalizedRect {
            if (points.isEmpty()) return EMPTY
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (p in points) {
                if (p.x < minX) minX = p.x
                if (p.y < minY) minY = p.y
                if (p.x > maxX) maxX = p.x
                if (p.y > maxY) maxY = p.y
            }
            return NormalizedRect(minX, minY, maxX, maxY).clamp()
        }
    }
}
