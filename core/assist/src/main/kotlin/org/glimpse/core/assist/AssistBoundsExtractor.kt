package org.glimpse.core.assist

import android.app.assist.AssistStructure
import android.view.View
import org.glimpse.core.model.AssistBoundsCandidate
import org.glimpse.core.model.NormalizedRect
import kotlin.math.abs

/**
 * Extracts only layout geometry and coarse view-type flags from [AssistStructure].
 * Intentionally never reads text, hints, autofill values, or extras.
 */
object AssistBoundsExtractor {
    private const val MAX_CANDIDATES = 200
    private const val DEDUP_EPSILON = 0.01f

    private val IMAGE_CLASS_KEYWORDS = listOf(
        "image",
        "photo",
        "media",
        "video",
        "surfaceview",
        "textureview",
        "playerview",
        "drawee",
        "avatar",
        "thumbnail",
    )

    private val IMAGE_HTML_TAGS = setOf(
        "img",
        "video",
        "picture",
        "canvas",
        "figure",
    )

    private val LEAF_CONTROL_KEYWORDS = listOf(
        "textview",
        "edittext",
        "button",
        "checkbox",
        "switch",
        "radiobutton",
    )

    private val CONTAINER_KEYWORDS = listOf(
        "webview",
        "scrollview",
        "nestedscrollview",
        "recyclerview",
        "listview",
        "viewpager",
        "drawerlayout",
        "coordinatorlayout",
        "decorview",
    )

    fun extract(
        structure: AssistStructure?,
        displayWidth: Int,
        displayHeight: Int,
    ): List<AssistBoundsCandidate> {
        if (structure == null || displayWidth <= 0 || displayHeight <= 0) return emptyList()

        val candidates = ArrayList<AssistBoundsCandidate>()
        val windowCount = structure.windowNodeCount
        for (i in 0 until windowCount) {
            val windowNode = structure.getWindowNodeAt(i) ?: continue
            val root = windowNode.rootViewNode ?: continue
            traverse(
                node = root,
                originX = windowNode.left,
                originY = windowNode.top,
                clipLeft = 0,
                clipTop = 0,
                clipRight = displayWidth,
                clipBottom = displayHeight,
                displayWidth = displayWidth,
                displayHeight = displayHeight,
                out = candidates,
            )
            if (candidates.size >= MAX_CANDIDATES) break
        }
        return candidates
    }

    private fun traverse(
        node: AssistStructure.ViewNode,
        originX: Int,
        originY: Int,
        clipLeft: Int,
        clipTop: Int,
        clipRight: Int,
        clipBottom: Int,
        displayWidth: Int,
        displayHeight: Int,
        out: MutableList<AssistBoundsCandidate>,
    ) {
        if (out.size >= MAX_CANDIDATES) return
        if (node.visibility != View.VISIBLE || node.alpha <= 0.01f) return

        val absLeft = originX + node.left
        val absTop = originY + node.top
        val absRight = absLeft + node.width
        val absBottom = absTop + node.height

        val visLeft = maxOf(absLeft, clipLeft)
        val visTop = maxOf(absTop, clipTop)
        val visRight = minOf(absRight, clipRight)
        val visBottom = minOf(absBottom, clipBottom)
        if (visRight <= visLeft || visBottom <= visTop) return

        val className = node.className?.lowercase().orEmpty()
        val htmlTag = node.htmlInfo?.tag?.lowercase().orEmpty()
        val childCount = node.childCount

        val isImageLike = IMAGE_HTML_TAGS.contains(htmlTag) ||
            IMAGE_CLASS_KEYWORDS.any { className.contains(it) }
        val isPureControlLeaf = childCount == 0 &&
            LEAF_CONTROL_KEYWORDS.any { className.contains(it) }
        val isLargeContainer = childCount > 0 &&
            CONTAINER_KEYWORDS.any { className.contains(it) }

        if (!isPureControlLeaf && (!isLargeContainer || isImageLike)) {
            val rect = NormalizedRect(
                left = visLeft.toFloat() / displayWidth.toFloat(),
                top = visTop.toFloat() / displayHeight.toFloat(),
                right = visRight.toFloat() / displayWidth.toFloat(),
                bottom = visBottom.toFloat() / displayHeight.toFloat(),
            ).clamp()

            if (!rect.isEmpty) {
                val duplicateIdx = out.indexOfFirst { existing ->
                    abs(existing.bounds.left - rect.left) < DEDUP_EPSILON &&
                        abs(existing.bounds.top - rect.top) < DEDUP_EPSILON &&
                        abs(existing.bounds.right - rect.right) < DEDUP_EPSILON &&
                        abs(existing.bounds.bottom - rect.bottom) < DEDUP_EPSILON
                }
                if (duplicateIdx == -1) {
                    out.add(AssistBoundsCandidate(bounds = rect, isImageLike = isImageLike))
                } else if (isImageLike && !out[duplicateIdx].isImageLike) {
                    out[duplicateIdx] = AssistBoundsCandidate(bounds = rect, isImageLike = true)
                }
            }
        }

        val childOriginX = absLeft - node.scrollX
        val childOriginY = absTop - node.scrollY
        for (i in 0 until childCount) {
            if (out.size >= MAX_CANDIDATES) break
            val child = node.getChildAt(i) ?: continue
            traverse(
                node = child,
                originX = childOriginX,
                originY = childOriginY,
                clipLeft = visLeft,
                clipTop = visTop,
                clipRight = visRight,
                clipBottom = visBottom,
                displayWidth = displayWidth,
                displayHeight = displayHeight,
                out = out,
            )
        }
    }
}
