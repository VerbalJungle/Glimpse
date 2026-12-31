package org.glimpse.feature.overlay

import android.view.WindowInsets as PlatformWindowInsets
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.glimpse.core.model.BarcodeKind
import org.glimpse.core.model.BoxCorner
import org.glimpse.core.model.NormalizedPoint
import org.glimpse.core.model.OcrStatus
import kotlin.math.roundToInt

// Opaque high-contrast colors prevent Material 3 contentColorFor() from falling back to black on translucent surfaces.
private val OverlaySurfaceOpaque = Color(0xFF16161C)
private val OverlaySurfaceElevated = Color(0xFF22222B)
private val OverlayTextPrimary = Color.White
private val OverlayTextSecondary = Color(0xFFC8C8D4)
private val OverlayAccentContainer = Color(0xFF263B59)
private val OverlayErrorText = Color(0xFFFFB4AB)

@Composable
fun GlimpseOverlayScreen(
    controller: GlimpseOverlayController,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val dragPoints = remember { mutableStateListOf<NormalizedPoint>() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val view = LocalView.current
    val context = LocalContext.current
    val composeTopInsetPx = WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(density)
    val composeBottomInsetPx = WindowInsets.navigationBars.getBottom(density)
    val systemTopInsetPx = runCatching {
        val typeMask = PlatformWindowInsets.Type.statusBars() or PlatformWindowInsets.Type.displayCutout()
        val rootTop = view.rootWindowInsets?.getInsetsIgnoringVisibility(typeMask)?.top ?: 0
        val wmTop = context.getSystemService(WindowManager::class.java)
            ?.currentWindowMetrics
            ?.windowInsets
            ?.getInsetsIgnoringVisibility(typeMask)
            ?.top ?: 0
        maxOf(rootTop, wmTop)
    }.getOrDefault(0)
    val systemBottomInsetPx = runCatching {
        val typeMask = PlatformWindowInsets.Type.navigationBars()
        val rootBottom = view.rootWindowInsets?.getInsetsIgnoringVisibility(typeMask)?.bottom ?: 0
        val wmBottom = context.getSystemService(WindowManager::class.java)
            ?.currentWindowMetrics
            ?.windowInsets
            ?.getInsetsIgnoringVisibility(typeMask)
            ?.bottom ?: 0
        maxOf(rootBottom, wmBottom)
    }.getOrDefault(0)
    val topSafePadding = with(density) { maxOf(composeTopInsetPx, systemTopInsetPx).toDp() }
    val bottomSafePadding = with(density) { maxOf(composeBottomInsetPx, systemBottomInsetPx).toDp() }
    val hasAnySelection by rememberUpdatedState(
        state.selection != null || state.textSelection != null || state.selectedText.isNotBlank(),
    )
    val currentSelection by rememberUpdatedState(state.selection)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val blockedInfo = state.blockedInfo
        if (blockedInfo != null) {
            BlockedOverlayCard(
                blockedInfo = blockedInfo,
                onDismiss = controller::dismiss,
                onOpenAssistantSettings = controller::openAssistantSettings,
                modifier = Modifier.align(Alignment.Center),
            )
            return@Box
        }

        val bitmap = state.bitmap
        val imageBitmap = remember(bitmap) { bitmap?.asImageBitmap() }

        if (imageBitmap == null && state.isWaitingForCapture) {
            Surface(
                shape = CircleShape,
                color = OverlaySurfaceOpaque,
                contentColor = OverlayTextPrimary,
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    CircularProgressIndicator(
                        color = OverlayTextPrimary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.overlay_capturing_screen),
                        color = OverlayTextPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            return@Box
        }

        if (imageBitmap != null) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val tapPt = NormalizedPoint(
                                    x = (offset.x / w).coerceIn(0f, 1f),
                                    y = (offset.y / h).coerceIn(0f, 1f),
                                )
                                if (hasAnySelection) {
                                    val box = currentSelection?.boundingBox
                                    if (box == null || !box.contains(tapPt)) {
                                        controller.clearSelection()
                                    }
                                } else {
                                    controller.selectRegionAtTap(tapPt)
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        var isMovingBox = false
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pt = NormalizedPoint(
                                    x = (offset.x / w).coerceIn(0f, 1f),
                                    y = (offset.y / h).coerceIn(0f, 1f),
                                )
                                val activeBox = currentSelection?.boundingBox
                                if (activeBox != null && !activeBox.isEmpty && activeBox.contains(pt)) {
                                    isMovingBox = true
                                    dragPoints.clear()
                                } else {
                                    isMovingBox = false
                                    dragPoints.clear()
                                    dragPoints.add(pt)
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                if (isMovingBox) {
                                    controller.moveSelectionBox(dragAmount.x / w, dragAmount.y / h)
                                } else {
                                    val pt = NormalizedPoint(
                                        x = (change.position.x / w).coerceIn(0f, 1f),
                                        y = (change.position.y / h).coerceIn(0f, 1f),
                                    )
                                    dragPoints.add(pt)
                                }
                            },
                            onDragEnd = {
                                if (!isMovingBox && dragPoints.size >= 3) {
                                    controller.updateSelectionPath(dragPoints.toList())
                                }
                                isMovingBox = false
                                dragPoints.clear()
                            },
                            onDragCancel = {
                                isMovingBox = false
                                dragPoints.clear()
                            },
                        )
                    },
            ) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }

                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.overlay_screenshot_description),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )

                // Dim scrim + active selection cutout / freeform lasso stroke
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    val activeBox = state.selection?.boundingBox
                    if (activeBox != null && !activeBox.isEmpty) {
                        drawRect(color = Color.Black.copy(alpha = 0.45f))
                        val rect = Rect(
                            left = activeBox.left * size.width,
                            top = activeBox.top * size.height,
                            right = activeBox.right * size.width,
                            bottom = activeBox.bottom * size.height,
                        )
                        drawRoundRect(
                            color = Color.Transparent,
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(24f, 24f),
                            blendMode = BlendMode.Clear,
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.72f),
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(24f, 24f),
                            style = Stroke(width = 3f),
                        )

                        val armLen = minOf(56f, rect.width * 0.35f, rect.height * 0.35f).coerceAtLeast(18f)
                        val rCorner = 22f.coerceAtMost(armLen * 0.55f)
                        val bracketPath = Path().apply {
                            // Top-left
                            moveTo(rect.left, rect.top + armLen)
                            lineTo(rect.left, rect.top + rCorner)
                            quadraticTo(rect.left, rect.top, rect.left + rCorner, rect.top)
                            lineTo(rect.left + armLen, rect.top)
                            // Top-right
                            moveTo(rect.right - armLen, rect.top)
                            lineTo(rect.right - rCorner, rect.top)
                            quadraticTo(rect.right, rect.top, rect.right, rect.top + rCorner)
                            lineTo(rect.right, rect.top + armLen)
                            // Bottom-right
                            moveTo(rect.right, rect.bottom - armLen)
                            lineTo(rect.right, rect.bottom - rCorner)
                            quadraticTo(rect.right, rect.bottom, rect.right - rCorner, rect.bottom)
                            lineTo(rect.right - armLen, rect.bottom)
                            // Bottom-left
                            moveTo(rect.left + armLen, rect.bottom)
                            lineTo(rect.left + rCorner, rect.bottom)
                            quadraticTo(rect.left, rect.bottom, rect.left, rect.bottom - rCorner)
                            lineTo(rect.left, rect.bottom - armLen)
                        }
                        drawPath(
                            path = bracketPath,
                            color = Color.Black.copy(alpha = 0.38f),
                            style = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        drawPath(
                            path = bracketPath,
                            color = Color.White,
                            style = Stroke(width = 8.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    } else {
                        drawRect(color = Color.Black.copy(alpha = 0.14f))
                    }

                    if (dragPoints.size >= 2) {
                        val path = Path().apply {
                            moveTo(dragPoints.first().x * size.width, dragPoints.first().y * size.height)
                            for (i in 1 until dragPoints.size) {
                                lineTo(dragPoints[i].x * size.width, dragPoints[i].y * size.height)
                            }
                        }
                        drawPath(
                            path = path,
                            color = primaryColor,
                            style = Stroke(width = 10f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }

                // Recognized OCR text block highlights / in-place translated overlays
                val blocks = state.ocrResult?.blocks.orEmpty()
                val showTranslations = state.showTranslatedOverlay && state.translatedOverlayBlocks.isNotEmpty()
                if (showTranslations) {
                    val textMeasurer = rememberTextMeasurer()
                    for (tBlock in state.translatedOverlayBlocks) {
                        TranslatedParagraphOverlay(
                            block = tBlock,
                            containerWidthPx = widthPx,
                            containerHeightPx = heightPx,
                            textMeasurer = textMeasurer,
                            onTap = { controller.selectTextBlock(tBlock.translatedText) },
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                controller.copyText(tBlock.translatedText)
                            },
                        )
                    }
                } else if (state.showAllTextBoxes) {
                    blocks.forEachIndexed { index, block ->
                        val xPx = (block.bounds.left * widthPx).roundToInt()
                        val yPx = (block.bounds.top * heightPx).roundToInt()
                        val wDp = with(density) { (block.bounds.width * widthPx).toDp() }
                        val hDp = with(density) { (block.bounds.height * heightPx).toDp() }

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(xPx, yPx) }
                                .size(width = wDp.coerceAtLeast(16.dp), height = hDp.coerceAtLeast(16.dp))
                                .clip(RoundedCornerShape(4.dp))
                                .background(primaryColor.copy(alpha = 0.14f))
                                .border(1.dp, primaryColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                .pointerInput(block.id, block.bounds, index) {
                                    detectTapGestures(
                                        onTap = { controller.selectBlock(index) },
                                        onLongPress = { offset ->
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val normX = block.bounds.left +
                                                (offset.x / size.width.toFloat().coerceAtLeast(1f)) * block.bounds.width
                                            controller.selectWordAt(index, normX)
                                        },
                                    )
                                },
                        )
                    }
                }

                // Active multi-line text selection highlights & vertical caret bars
                val handleAnchors = state.handleAnchors
                if (!showTranslations && state.textHighlights.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        for (slice in state.textHighlights) {
                            val r = slice.bounds
                            drawRoundRect(
                                color = primaryColor.copy(alpha = 0.36f),
                                topLeft = Offset(r.left * size.width, r.top * size.height),
                                size = Size(r.width * size.width, r.height * size.height),
                                cornerRadius = CornerRadius(6f, 6f),
                            )
                        }
                        if (handleAnchors != null) {
                            drawLine(
                                color = primaryColor,
                                start = Offset(handleAnchors.start.x * size.width, handleAnchors.start.topY * size.height),
                                end = Offset(handleAnchors.start.x * size.width, handleAnchors.start.bottomY * size.height),
                                strokeWidth = 5f,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = primaryColor,
                                start = Offset(handleAnchors.end.x * size.width, handleAnchors.end.topY * size.height),
                                end = Offset(handleAnchors.end.x * size.width, handleAnchors.end.bottomY * size.height),
                                strokeWidth = 5f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                // Draggable 4-corner resize handles for active region box
                val activeRegionBox = state.selection?.boundingBox
                if (activeRegionBox != null && !activeRegionBox.isEmpty) {
                    BoxCornerHandle(
                        corner = BoxCorner.TOP_LEFT,
                        cornerX = activeRegionBox.left,
                        cornerY = activeRegionBox.top,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onDragUpdate = { pt -> controller.resizeSelectionCorner(BoxCorner.TOP_LEFT, pt) },
                    )
                    BoxCornerHandle(
                        corner = BoxCorner.TOP_RIGHT,
                        cornerX = activeRegionBox.right,
                        cornerY = activeRegionBox.top,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onDragUpdate = { pt -> controller.resizeSelectionCorner(BoxCorner.TOP_RIGHT, pt) },
                    )
                    BoxCornerHandle(
                        corner = BoxCorner.BOTTOM_LEFT,
                        cornerX = activeRegionBox.left,
                        cornerY = activeRegionBox.bottom,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onDragUpdate = { pt -> controller.resizeSelectionCorner(BoxCorner.BOTTOM_LEFT, pt) },
                    )
                    BoxCornerHandle(
                        corner = BoxCorner.BOTTOM_RIGHT,
                        cornerX = activeRegionBox.right,
                        cornerY = activeRegionBox.bottom,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                        onDragUpdate = { pt -> controller.resizeSelectionCorner(BoxCorner.BOTTOM_RIGHT, pt) },
                    )
                }

                // Draggable teardrop selection handles (hidden while a region box is active)
                if (!showTranslations && state.selection == null && handleAnchors != null) {
                    SelectionTeardropHandle(
                        isStart = true,
                        anchorX = handleAnchors.start.x,
                        anchorMidY = handleAnchors.start.midY,
                        anchorBottomY = handleAnchors.start.bottomY,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        color = primaryColor,
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller.beginHandleDrag(isStartHandle = true)
                        },
                        onDragUpdate = controller::updateHandleDrag,
                        onDragEnd = controller::endHandleDrag,
                    )
                    SelectionTeardropHandle(
                        isStart = false,
                        anchorX = handleAnchors.end.x,
                        anchorMidY = handleAnchors.end.midY,
                        anchorBottomY = handleAnchors.end.bottomY,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        color = primaryColor,
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller.beginHandleDrag(isStartHandle = false)
                        },
                        onDragUpdate = controller::updateHandleDrag,
                        onDragEnd = controller::endHandleDrag,
                    )
                }

                // Floating QR / Barcode action chips
                for (barcode in state.barcodes) {
                    val chipX = (barcode.bounds.centerX * widthPx).roundToInt() - 80
                    val chipY = (barcode.bounds.bottom * heightPx).roundToInt() + 8
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = OverlaySurfaceOpaque,
                        contentColor = OverlayTextPrimary,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = chipX.coerceIn(16, (widthPx.roundToInt() - 260).coerceAtLeast(16)),
                                    y = chipY.coerceIn(100, (heightPx.roundToInt() - 220).coerceAtLeast(100)),
                                )
                            }
                            .border(1.dp, primaryColor.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                            .clickable { controller.handleBarcodeClick(barcode) },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = if (barcode.kind == BarcodeKind.URL) Icons.Default.OpenInBrowser else Icons.Default.QrCode2,
                                contentDescription = null,
                                tint = OverlayTextPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = barcode.rawValue,
                                color = OverlayTextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                        }
                    }
                }
            }
        }

        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, top = topSafePadding + 12.dp, bottom = 12.dp)
                .align(Alignment.TopCenter),
        ) {
            FilledTonalIconButton(
                onClick = controller::dismiss,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = OverlaySurfaceOpaque,
                    contentColor = OverlayTextPrimary,
                ),
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.overlay_close))
            }

            OcrStatusPill(
                isScanning = state.isScanningOcr || state.isScanningBarcodes,
                ocrStatus = state.ocrResult?.status,
                blockCount = state.ocrResult?.blocks?.size ?: 0,
                inferenceTimeMs = state.ocrResult?.inferenceTimeMs ?: 0L,
                onClick = controller::openSettings,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 8.dp),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.hasInlineTranslator && !state.ocrResult?.blocks.isNullOrEmpty()) {
                    val isTranslatedActive = state.showTranslatedOverlay && state.translatedOverlayBlocks.isNotEmpty()
                    val translateLabel = stringResource(
                        when {
                            state.isTranslatingScreen -> R.string.overlay_action_translating_screen
                            isTranslatedActive -> R.string.overlay_action_show_original
                            else -> R.string.overlay_action_translate_screen
                        },
                    )
                    FilledTonalIconButton(
                        onClick = controller::translateScreen,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (isTranslatedActive) OverlayAccentContainer else OverlaySurfaceOpaque,
                            contentColor = OverlayTextPrimary,
                        ),
                        modifier = if (isTranslatedActive) {
                            Modifier.border(1.dp, primaryColor.copy(alpha = 0.7f), CircleShape)
                        } else {
                            Modifier
                        },
                    ) {
                        if (state.isTranslatingScreen) {
                            CircularProgressIndicator(
                                color = OverlayTextPrimary,
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = translateLabel,
                            )
                        }
                    }
                }
                FilledTonalIconButton(
                    onClick = controller::toggleAllTextBoxes,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (state.showAllTextBoxes) OverlayAccentContainer else OverlaySurfaceOpaque,
                        contentColor = OverlayTextPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.TextFields,
                        contentDescription = stringResource(R.string.overlay_toggle_text_highlights),
                    )
                }
            }
        }

        // Bottom floating contextual toolbar & active previews
        val isRegionSelected = state.selection != null
        val isTextSelected = !isRegionSelected && state.activeText.isNotBlank()
        val hasSelection = isRegionSelected || isTextSelected

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottomSafePadding + 14.dp),
        ) {
            state.feedbackMessage?.let { msg ->
                Surface(
                    shape = CircleShape,
                    color = OverlaySurfaceElevated,
                    contentColor = OverlayTextPrimary,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .clickable { controller.consumeFeedback() },
                ) {
                    Text(
                        text = msg,
                        color = OverlayTextPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            if (state.translationState !is TranslationUiState.Idle || state.uploadState !is UploadUiState.Idle) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = OverlaySurfaceOpaque,
                    contentColor = OverlayTextPrimary,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp),
                    ) {
                        when (val ts = state.translationState) {
                            TranslationUiState.Idle -> Unit
                            TranslationUiState.Loading -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = OverlayTextPrimary,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.overlay_translating),
                                        color = OverlayTextPrimary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            is TranslationUiState.Success -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = OverlayAccentContainer,
                                    contentColor = OverlayTextPrimary,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(10.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(max = 180.dp)
                                                .verticalScroll(rememberScrollState()),
                                        ) {
                                            Text(
                                                text = ts.result.translatedText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = OverlayTextPrimary,
                                            )
                                            Text(
                                                text = ts.result.providerName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = OverlayTextSecondary,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        FilledTonalIconButton(
                                            onClick = { controller.copyText(ts.result.translatedText) },
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = OverlaySurfaceOpaque,
                                                contentColor = OverlayTextPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ContentCopy,
                                                contentDescription = stringResource(R.string.overlay_copy_translation),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            is TranslationUiState.Error -> {
                                Text(
                                    text = ts.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OverlayErrorText,
                                )
                            }
                        }

                        when (val us = state.uploadState) {
                            UploadUiState.Idle -> Unit
                            UploadUiState.Uploading -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = OverlayTextPrimary,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.overlay_uploading_image),
                                        color = OverlayTextPrimary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            is UploadUiState.Error -> {
                                Text(
                                    text = us.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OverlayErrorText,
                                )
                            }
                        }
                    }
                }
            }

            if (state.selectedText.isNotBlank()) {
                var textFieldValue by remember(state.selectedText) {
                    mutableStateOf(TextFieldValue(state.selectedText))
                }
                val selectionColors = remember(primaryColor) {
                    TextSelectionColors(
                        handleColor = primaryColor,
                        backgroundColor = primaryColor.copy(alpha = 0.4f),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OverlaySurfaceOpaque.copy(alpha = 0.96f),
                    contentColor = OverlayTextPrimary,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                ) {
                    CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            BasicTextField(
                                value = textFieldValue,
                                onValueChange = { updated ->
                                    textFieldValue = updated
                                    val sel = updated.selection
                                    val sub = if (!sel.collapsed) {
                                        val start = sel.min.coerceIn(0, updated.text.length)
                                        val end = sel.max.coerceIn(start, updated.text.length)
                                        updated.text.substring(start, end)
                                    } else {
                                        null
                                    }
                                    controller.updateSubSelection(sub)
                                },
                                readOnly = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = OverlayTextPrimary,
                                ),
                                cursorBrush = SolidColor(primaryColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = hasSelection,
                transitionSpec = {
                    (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                        (fadeOut() + scaleOut(targetScale = 0.94f))
                },
                label = "overlayBottomBar",
            ) { showToolbar ->
                if (!showToolbar) {
                    if (state.isTranslatingScreen && state.translatedProgressTotal > 0) {
                        Surface(
                            shape = CircleShape,
                            color = OverlaySurfaceOpaque.copy(alpha = 0.94f),
                            contentColor = OverlayTextPrimary,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier.clickable(onClick = controller::translateScreen),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = OverlayTextPrimary,
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        R.string.overlay_translating_progress,
                                        state.translatedProgressDone,
                                        state.translatedProgressTotal,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OverlayTextPrimary,
                                )
                            }
                        }
                    } else if (state.showTranslatedOverlay && state.translatedOverlayBlocks.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = OverlaySurfaceOpaque.copy(alpha = 0.94f),
                            contentColor = OverlayTextPrimary,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Translate,
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.overlay_translated_banner),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OverlayTextPrimary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = OverlayAccentContainer,
                                    contentColor = OverlayTextPrimary,
                                    modifier = Modifier.clickable(onClick = controller::toggleTranslatedOverlay),
                                ) {
                                    Text(
                                        text = stringResource(R.string.overlay_original_button),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = OverlayTextPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    } else if (state.hasInlineTranslator && !state.ocrResult?.blocks.isNullOrEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = OverlaySurfaceOpaque.copy(alpha = 0.92f),
                                contentColor = OverlayTextSecondary,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                                modifier = Modifier.weight(1f, fill = false),
                            ) {
                                Text(
                                    text = stringResource(R.string.overlay_hint_circle_or_tap),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = OverlayTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = OverlayAccentContainer,
                                contentColor = OverlayTextPrimary,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.6f)),
                                modifier = Modifier.clickable(onClick = controller::translateScreen),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = null,
                                        tint = OverlayTextPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.overlay_action_translate),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = OverlayTextPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = OverlaySurfaceOpaque.copy(alpha = 0.92f),
                            contentColor = OverlayTextSecondary,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                        ) {
                            Text(
                                text = stringResource(R.string.overlay_hint_circle_or_tap),
                                style = MaterialTheme.typography.labelMedium,
                                color = OverlayTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                } else {
                    FloatingActionToolbar(
                        isRegionSelected = isRegionSelected,
                        hasText = state.activeText.isNotBlank(),
                        hasInlineTranslator = state.hasInlineTranslator,
                        browserImageSearchEnabled = state.browserImageSearchEnabled,
                        imageUploadAvailable = state.imageUploadAvailable,
                        aiAssistantEnabled = state.aiAssistantEnabled,
                        onCopy = { controller.copyText(state.activeText) },
                        onSearch = controller::searchSelectedText,
                        onTranslate = controller::translateSelectedText,
                        onTranslateRegion = controller::translateScreen,
                        onImageSearch = controller::searchSelectedImageInBrowser,
                        onUpload = controller::uploadSelectedCrop,
                        onAskAi = if (isRegionSelected) {
                            controller::askAiWithSelectedCrop
                        } else {
                            controller::askAiWithSelectedText
                        },
                        onSave = controller::saveSelectedCrop,
                        onShare = if (isRegionSelected) {
                            controller::shareSelectedCrop
                        } else {
                            controller::shareSelectedText
                        },
                        onClear = controller::clearSelection,
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingActionToolbar(
    isRegionSelected: Boolean,
    hasText: Boolean,
    hasInlineTranslator: Boolean,
    browserImageSearchEnabled: Boolean,
    imageUploadAvailable: Boolean,
    aiAssistantEnabled: Boolean,
    onCopy: () -> Unit,
    onSearch: () -> Unit,
    onTranslate: () -> Unit,
    onTranslateRegion: () -> Unit,
    onImageSearch: () -> Unit,
    onUpload: () -> Unit,
    onAskAi: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = OverlaySurfaceOpaque,
        contentColor = OverlayTextPrimary,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            if (!isRegionSelected) {
                FloatingToolbarAction(
                    icon = Icons.Default.ContentCopy,
                    label = stringResource(R.string.overlay_action_copy),
                    onClick = onCopy,
                )
                FloatingToolbarAction(
                    icon = Icons.Default.Search,
                    label = stringResource(R.string.overlay_action_search),
                    onClick = onSearch,
                )
                FloatingToolbarAction(
                    icon = Icons.Default.Translate,
                    label = stringResource(R.string.overlay_action_translate),
                    onClick = onTranslate,
                )
                if (aiAssistantEnabled) {
                    FloatingToolbarAction(
                        icon = Icons.Default.AutoAwesome,
                        label = stringResource(R.string.overlay_action_ai),
                        onClick = onAskAi,
                    )
                }
                FloatingToolbarAction(
                    icon = Icons.Default.Share,
                    label = stringResource(R.string.overlay_action_share),
                    onClick = onShare,
                )
            } else {
                if (hasText) {
                    FloatingToolbarAction(
                        icon = Icons.Default.ContentCopy,
                        label = stringResource(R.string.overlay_action_copy),
                        onClick = onCopy,
                    )
                    if (hasInlineTranslator) {
                        FloatingToolbarAction(
                            icon = Icons.Default.Translate,
                            label = stringResource(R.string.overlay_action_translate),
                            onClick = onTranslateRegion,
                        )
                    }
                }
                if (browserImageSearchEnabled) {
                    FloatingToolbarAction(
                        icon = Icons.Default.ImageSearch,
                        label = stringResource(R.string.overlay_action_image_search_short),
                        onClick = onImageSearch,
                    )
                }
                if (imageUploadAvailable) {
                    FloatingToolbarAction(
                        icon = Icons.Default.Upload,
                        label = stringResource(R.string.overlay_action_upload_short),
                        onClick = onUpload,
                    )
                }
                if (aiAssistantEnabled) {
                    FloatingToolbarAction(
                        icon = Icons.Default.AutoAwesome,
                        label = stringResource(R.string.overlay_action_ai),
                        onClick = onAskAi,
                    )
                }
                FloatingToolbarAction(
                    icon = Icons.Default.Download,
                    label = stringResource(R.string.overlay_action_save),
                    onClick = onSave,
                )
                FloatingToolbarAction(
                    icon = Icons.Default.Share,
                    label = stringResource(R.string.overlay_action_share),
                    onClick = onShare,
                )
            }

            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(Color.White.copy(alpha = 0.16f)),
            )
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.overlay_action_clear_selection),
                    tint = OverlayTextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun FloatingToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .widthIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = OverlayTextPrimary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = OverlayTextPrimary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TranslatedParagraphOverlay(
    block: TranslatedOverlayBlock,
    containerWidthPx: Float,
    containerHeightPx: Float,
    textMeasurer: TextMeasurer,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val density = LocalDensity.current
    val padPx = with(density) { 2.dp.toPx() }
    val innerPadHPx = with(density) { 4.dp.toPx() }
    val extraHeightPx = with(density) { 14.dp.toPx() }

    val minMarginPx = padPx
    val xPx = (block.bounds.left * containerWidthPx - padPx).coerceAtLeast(minMarginPx)
    val yPx = (block.bounds.top * containerHeightPx - padPx).coerceAtLeast(minMarginPx)
    val maxRightPx = (containerWidthPx - minMarginPx).coerceAtLeast(xPx + 1f)
    val maxBottomPx = (containerHeightPx - minMarginPx).coerceAtLeast(yPx + 1f)

    val boxWidthPx = (block.bounds.width * containerWidthPx + padPx * 2f)
        .coerceAtLeast(with(density) { 24.dp.toPx() })
        .coerceAtMost(maxRightPx - xPx)
    val boxHeightPx = (block.bounds.height * containerHeightPx + padPx * 2f)
        .coerceAtLeast(with(density) { 18.dp.toPx() })
        .coerceAtMost(maxBottomPx - yPx)

    val maxAllowedHeightPx = maxOf(boxHeightPx * 1.25f, boxHeightPx + extraHeightPx)
        .coerceAtMost(maxBottomPx - yPx)
        .coerceAtLeast(1f)

    val baseFontSizeSp = with(density) { (block.averageLineHeight * containerHeightPx * 0.78f).toSp() }
        .value
        .coerceIn(10f, 28f)

    val fittedFontSizeSp = remember(
        block.translatedText,
        boxWidthPx,
        maxAllowedHeightPx,
        baseFontSizeSp,
    ) {
        val availWidth = (boxWidthPx - innerPadHPx * 2f).roundToInt().coerceAtLeast(1)
        val availHeight = maxAllowedHeightPx.roundToInt().coerceAtLeast(1)
        val minSp = 9f
        var chosen = minSp
        var low = minSp
        var high = baseFontSizeSp
        if (baseFontSizeSp <= minSp) {
            minSp
        } else {
            val constraints = Constraints(maxWidth = availWidth, maxHeight = availHeight)
            val maxTest = textMeasurer.measure(
                text = block.translatedText,
                style = TextStyle(fontSize = baseFontSizeSp.sp, lineHeight = (baseFontSizeSp * 1.18f).sp),
                constraints = constraints,
                softWrap = true,
            )
            if (!maxTest.didOverflowHeight && !maxTest.didOverflowWidth) {
                baseFontSizeSp
            } else {
                repeat(5) {
                    val mid = (low + high) / 2f
                    val res = textMeasurer.measure(
                        text = block.translatedText,
                        style = TextStyle(fontSize = mid.sp, lineHeight = (mid * 1.18f).sp),
                        constraints = constraints,
                        softWrap = true,
                    )
                    if (!res.didOverflowHeight && !res.didOverflowWidth) {
                        chosen = mid
                        low = mid
                    } else {
                        high = mid
                    }
                }
                chosen
            }
        }
    }

    val boxWidthDp = with(density) { boxWidthPx.toDp() }
    val boxMinHeightDp = with(density) { boxHeightPx.toDp() }
    val boxMaxHeightDp = with(density) { maxAllowedHeightPx.toDp() }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color(block.backgroundColorArgb),
        contentColor = Color(block.textColorArgb),
        border = BorderStroke(0.75.dp, Color(block.borderColorArgb)),
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .width(boxWidthDp)
            .heightIn(min = boxMinHeightDp, max = boxMaxHeightDp)
            .pointerInput(block.id, block.translatedText) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        ) {
            Text(
                text = block.translatedText,
                color = Color(block.textColorArgb),
                fontSize = fittedFontSizeSp.sp,
                lineHeight = (fittedFontSizeSp * 1.18f).sp,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BoxCornerHandle(
    corner: BoxCorner,
    cornerX: Float,
    cornerY: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    onDragStart: () -> Unit,
    onDragUpdate: (NormalizedPoint) -> Unit,
) {
    val density = LocalDensity.current
    val touchSizeDp = 44.dp
    val halfTouchPx = with(density) { (touchSizeDp / 2).toPx() }
    val boxLeftPx = (cornerX * containerWidthPx - halfTouchPx).roundToInt()
    val boxTopPx = (cornerY * containerHeightPx - halfTouchPx).roundToInt()

    val currentCornerX by rememberUpdatedState(cornerX)
    val currentCornerY by rememberUpdatedState(cornerY)
    val currentWidthPx by rememberUpdatedState(containerWidthPx)
    val currentHeightPx by rememberUpdatedState(containerHeightPx)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragUpdate by rememberUpdatedState(onDragUpdate)

    Box(
        modifier = Modifier
            .offset { IntOffset(boxLeftPx, boxTopPx) }
            .size(touchSizeDp)
            .pointerInput(corner) {
                var dragX = 0f
                var dragY = 0f
                detectDragGestures(
                    onDragStart = {
                        dragX = currentCornerX * currentWidthPx
                        dragY = currentCornerY * currentHeightPx
                        currentOnDragStart()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                        val w = currentWidthPx.coerceAtLeast(1f)
                        val h = currentHeightPx.coerceAtLeast(1f)
                        currentOnDragUpdate(
                            NormalizedPoint(
                                x = (dragX / w).coerceIn(0f, 1f),
                                y = (dragY / h).coerceIn(0f, 1f),
                            ),
                        )
                    },
                )
            },
    )
}

@Composable
private fun SelectionTeardropHandle(
    isStart: Boolean,
    anchorX: Float,
    anchorMidY: Float,
    anchorBottomY: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    color: Color,
    onDragStart: () -> Unit,
    onDragUpdate: (NormalizedPoint) -> Unit,
    onDragEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val touchSizeDp = 44.dp
    val dropSizeDp = 22.dp
    val sidePadDp = 11.dp
    val touchSizePx = with(density) { touchSizeDp.toPx() }
    val dropSizePx = with(density) { dropSizeDp.toPx() }
    val sidePadPx = with(density) { sidePadDp.toPx() }

    val tipOffsetXInBox = if (isStart) touchSizePx - sidePadPx else sidePadPx
    val boxLeftPx = (anchorX * containerWidthPx - tipOffsetXInBox).roundToInt()
    val boxTopPx = (anchorBottomY * containerHeightPx).roundToInt()

    val currentAnchorX by rememberUpdatedState(anchorX)
    val currentAnchorMidY by rememberUpdatedState(anchorMidY)
    val currentWidthPx by rememberUpdatedState(containerWidthPx)
    val currentHeightPx by rememberUpdatedState(containerHeightPx)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragUpdate by rememberUpdatedState(onDragUpdate)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Box(
        modifier = Modifier
            .offset { IntOffset(boxLeftPx, boxTopPx) }
            .size(touchSizeDp)
            .pointerInput(isStart) {
                var dragX = 0f
                var dragY = 0f
                detectDragGestures(
                    onDragStart = {
                        dragX = currentAnchorX * currentWidthPx
                        dragY = currentAnchorMidY * currentHeightPx
                        currentOnDragStart()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                        val w = currentWidthPx.coerceAtLeast(1f)
                        val h = currentHeightPx.coerceAtLeast(1f)
                        currentOnDragUpdate(
                            NormalizedPoint(
                                x = (dragX / w).coerceIn(0f, 1f),
                                y = (dragY / h).coerceIn(0f, 1f),
                            ),
                        )
                    },
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = sidePadPx
            val radius = dropSizePx / 2f
            val center = Offset(left + radius, radius)
            val path = Path().apply {
                addOval(
                    Rect(
                        left = left,
                        top = 0f,
                        right = left + dropSizePx,
                        bottom = dropSizePx,
                    ),
                )
                if (isStart) {
                    // Sharp top-right corner pointing to start caret bottom.
                    moveTo(center.x, 0f)
                    lineTo(left + dropSizePx, 0f)
                    lineTo(left + dropSizePx, radius)
                    close()
                } else {
                    // Sharp top-left corner pointing to end caret bottom.
                    moveTo(left, 0f)
                    lineTo(center.x, 0f)
                    lineTo(left, radius)
                    close()
                }
            }
            drawPath(path = path, color = color)
            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(width = 3f, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
private fun OcrStatusPill(
    isScanning: Boolean,
    ocrStatus: OcrStatus?,
    blockCount: Int,
    inferenceTimeMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when {
        isScanning -> stringResource(R.string.overlay_ocr_analyzing)
        ocrStatus is OcrStatus.NativeRuntimeMissing -> stringResource(R.string.overlay_ocr_ncnn_missing)
        ocrStatus is OcrStatus.ModelFilesMissing -> stringResource(R.string.overlay_ocr_models_missing)
        ocrStatus is OcrStatus.Error -> stringResource(R.string.overlay_ocr_error)
        ocrStatus is OcrStatus.Ready -> {
            if (inferenceTimeMs > 0L) {
                pluralStringResource(
                    R.plurals.overlay_ocr_blocks_with_time,
                    blockCount,
                    blockCount,
                    inferenceTimeMs,
                )
            } else {
                pluralStringResource(
                    R.plurals.overlay_ocr_blocks,
                    blockCount,
                    blockCount,
                )
            }
        }
        else -> "Glimpse"
    }
    Surface(
        shape = CircleShape,
        color = OverlaySurfaceOpaque,
        contentColor = OverlayTextPrimary,
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            if (isScanning) {
                CircularProgressIndicator(
                    color = OverlayTextPrimary,
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = null,
                    tint = OverlayTextPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = OverlayTextPrimary,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BlockedOverlayCard(
    blockedInfo: BlockedInfo,
    onDismiss: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = OverlaySurfaceOpaque,
            contentColor = OverlayTextPrimary,
        ),
        modifier = modifier.padding(24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = blockedInfo.title,
                color = OverlayTextPrimary,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = blockedInfo.message,
                style = MaterialTheme.typography.bodyMedium,
                color = OverlayTextSecondary,
            )
            Spacer(Modifier.height(16.dp))
            if (blockedInfo.showAssistantSettingsAction) {
                Button(onClick = onOpenAssistantSettings) {
                    Text(stringResource(R.string.overlay_action_open_assistant_settings))
                }
                Spacer(Modifier.height(8.dp))
            }
            AssistChip(
                onClick = onDismiss,
                label = { Text(stringResource(R.string.overlay_close)) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = OverlaySurfaceElevated,
                    labelColor = OverlayTextPrimary,
                ),
            )
        }
    }
}
