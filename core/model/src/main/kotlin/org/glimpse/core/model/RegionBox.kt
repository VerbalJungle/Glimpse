package org.glimpse.core.model

enum class BoxCorner {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

data class AssistBoundsCandidate(
    val bounds: NormalizedRect,
    val isImageLike: Boolean,
)

object RegionBoxEngine {
    const val MIN_BOX_WIDTH = 0.05f
    const val MIN_BOX_HEIGHT = 0.03f

    fun move(rect: NormalizedRect, deltaX: Float, deltaY: Float): NormalizedRect {
        val clamped = rect.clamp()
        val w = clamped.width.coerceIn(0f, 1f)
        val h = clamped.height.coerceIn(0f, 1f)
        val newLeft = (clamped.left + deltaX).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val newTop = (clamped.top + deltaY).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return NormalizedRect(
            left = newLeft,
            top = newTop,
            right = newLeft + w,
            bottom = newTop + h,
        )
    }

    fun resizeCorner(
        rect: NormalizedRect,
        corner: BoxCorner,
        target: NormalizedPoint,
        minWidth: Float = MIN_BOX_WIDTH,
        minHeight: Float = MIN_BOX_HEIGHT,
    ): NormalizedRect {
        val clamped = rect.clamp()
        val pt = target.clamp()
        val effectiveMinW = minWidth.coerceIn(0f, 1f)
        val effectiveMinH = minHeight.coerceIn(0f, 1f)

        return when (corner) {
            BoxCorner.TOP_LEFT -> NormalizedRect(
                left = pt.x.coerceIn(0f, (clamped.right - effectiveMinW).coerceAtLeast(0f)),
                top = pt.y.coerceIn(0f, (clamped.bottom - effectiveMinH).coerceAtLeast(0f)),
                right = clamped.right,
                bottom = clamped.bottom,
            )

            BoxCorner.TOP_RIGHT -> NormalizedRect(
                left = clamped.left,
                top = pt.y.coerceIn(0f, (clamped.bottom - effectiveMinH).coerceAtLeast(0f)),
                right = pt.x.coerceIn((clamped.left + effectiveMinW).coerceAtMost(1f), 1f),
                bottom = clamped.bottom,
            )

            BoxCorner.BOTTOM_LEFT -> NormalizedRect(
                left = pt.x.coerceIn(0f, (clamped.right - effectiveMinW).coerceAtLeast(0f)),
                top = clamped.top,
                right = clamped.right,
                bottom = pt.y.coerceIn((clamped.top + effectiveMinH).coerceAtMost(1f), 1f),
            )

            BoxCorner.BOTTOM_RIGHT -> NormalizedRect(
                left = clamped.left,
                top = clamped.top,
                right = pt.x.coerceIn((clamped.left + effectiveMinW).coerceAtMost(1f), 1f),
                bottom = pt.y.coerceIn((clamped.top + effectiveMinH).coerceAtMost(1f), 1f),
            )
        }.clamp()
    }

    fun pickBestAssistCandidate(
        candidates: List<AssistBoundsCandidate>,
        tapPoint: NormalizedPoint,
    ): NormalizedRect? {
        if (candidates.isEmpty()) return null
        val pt = tapPoint.clamp()
        val eligible = candidates.filter { candidate ->
            val b = candidate.bounds
            val area = b.width * b.height
            b.contains(pt) &&
                b.width >= 0.06f &&
                b.height >= 0.04f &&
                area <= 0.85f &&
                !(b.width > 0.94f && b.height > 0.90f)
        }
        if (eligible.isEmpty()) return null

        val imageMatch = eligible
            .filter { it.isImageLike }
            .minByOrNull { it.bounds.width * it.bounds.height }
        if (imageMatch != null) return imageMatch.bounds.clamp()

        return eligible
            .filter { it.bounds.width * it.bounds.height <= 0.65f }
            .minByOrNull { it.bounds.width * it.bounds.height }
            ?.bounds
            ?.clamp()
    }
}
