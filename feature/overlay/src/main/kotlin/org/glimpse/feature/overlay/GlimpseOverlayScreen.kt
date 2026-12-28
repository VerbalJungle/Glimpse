package org.glimpse.feature.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.glimpse.core.model.BarcodeKind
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlimpseOverlayScreen(
    controller: GlimpseOverlayController,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val dragPoints = remember { mutableStateListOf<NormalizedPoint>() }
    val primaryColor = MaterialTheme.colorScheme.primary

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
                        detectDragGestures(
                            onDragStart = { offset ->
                                val pt = NormalizedPoint(
                                    x = (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                                    y = (offset.y / size.height.toFloat()).coerceIn(0f, 1f),
                                )
                                dragPoints.clear()
                                dragPoints.add(pt)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pt = NormalizedPoint(
                                    x = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                    y = (change.position.y / size.height.toFloat()).coerceIn(0f, 1f),
                                )
                                dragPoints.add(pt)
                            },
                            onDragEnd = {
                                if (dragPoints.size >= 3) {
                                    controller.updateSelectionPath(dragPoints.toList())
                                }
                                dragPoints.clear()
                            },
                            onDragCancel = {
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
                            color = primaryColor,
                            topLeft = rect.topLeft,
                            size = rect.size,
                            cornerRadius = CornerRadius(24f, 24f),
                            style = Stroke(width = 6f),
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
                val showTranslations = state.showTranslatedOverlay && state.translatedBlocks.isNotEmpty()
                if (showTranslations) {
                    for (block in blocks) {
                        val translated = state.translatedBlocks[block.id] ?: continue
                        val xPx = (block.bounds.left * widthPx).roundToInt()
                        val yPx = (block.bounds.top * heightPx).roundToInt()
                        val wDp = with(density) { (block.bounds.width * widthPx).toDp() }
                        val hDp = with(density) { (block.bounds.height * heightPx).toDp() }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = OverlaySurfaceOpaque,
                            contentColor = OverlayTextPrimary,
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .offset { IntOffset(xPx, yPx) }
                                .widthIn(min = wDp.coerceAtLeast(24.dp), max = (wDp * 1.4f).coerceAtLeast(180.dp))
                                .border(1.dp, primaryColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                .clickable {
                                    controller.selectTextBlock(translated)
                                },
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .height(hDp.coerceAtLeast(18.dp)),
                            ) {
                                Text(
                                    text = translated,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OverlayTextPrimary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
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

                // Draggable teardrop selection handles
                if (!showTranslations && handleAnchors != null) {
                    SelectionTeardropHandle(
                        isStart = true,
                        anchorX = handleAnchors.start.x,
                        anchorMidY = handleAnchors.start.midY,
                        anchorBottomY = handleAnchors.start.bottomY,
                        containerWidthPx = widthPx,
                        containerHeightPx = heightPx,
                        color = primaryColor,
                        onDragStart = { controller.beginHandleDrag(isStartHandle = true) },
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
                        onDragStart = { controller.beginHandleDrag(isStartHandle = false) },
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
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
            )

            FilledTonalIconButton(
                onClick = controller::toggleAllTextBoxes,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = OverlaySurfaceOpaque,
                    contentColor = OverlayTextPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Default.TextFields,
                    contentDescription = stringResource(R.string.overlay_toggle_text_highlights),
                )
            }
        }

        // Bottom contextual action sheet
        val chipColors = AssistChipDefaults.assistChipColors(
            containerColor = OverlaySurfaceElevated,
            labelColor = OverlayTextPrimary,
            leadingIconContentColor = OverlayTextPrimary,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            state.feedbackMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OverlaySurfaceElevated,
                    contentColor = OverlayTextPrimary,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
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

            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = OverlaySurfaceOpaque,
                    contentColor = OverlayTextPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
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
                            shape = RoundedCornerShape(12.dp),
                            color = OverlaySurfaceElevated,
                            contentColor = OverlayTextPrimary,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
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
                                    maxLines = 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    } else {
                        Text(
                            text = stringResource(R.string.overlay_hint_circle_or_tap),
                            style = MaterialTheme.typography.bodySmall,
                            color = OverlayTextSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    when (val ts = state.translationState) {
                        TranslationUiState.Idle -> Unit
                        TranslationUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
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
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }

                    when (val us = state.uploadState) {
                        UploadUiState.Idle -> Unit
                        UploadUiState.Uploading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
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
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (state.activeText.isNotBlank()) {
                            AssistChip(
                                onClick = { controller.copyText(state.activeText) },
                                label = { Text(stringResource(R.string.overlay_action_copy)) },
                                leadingIcon = {
                                    Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
                                },
                                colors = chipColors,
                            )
                            AssistChip(
                                onClick = controller::translateSelectedText,
                                label = { Text(stringResource(R.string.overlay_action_translate)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Translate, null, Modifier.size(18.dp))
                                },
                                colors = chipColors,
                            )
                            AssistChip(
                                onClick = controller::searchSelectedText,
                                label = { Text(stringResource(R.string.overlay_action_search_browser)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                                },
                                colors = chipColors,
                            )
                        }
                        if (state.hasInlineTranslator && !state.ocrResult?.blocks.isNullOrEmpty()) {
                            AssistChip(
                                onClick = controller::translateScreen,
                                enabled = !state.isTranslatingScreen,
                                label = {
                                    Text(
                                        stringResource(
                                            when {
                                                state.isTranslatingScreen -> R.string.overlay_action_translating_screen
                                                state.showTranslatedOverlay && state.translatedBlocks.isNotEmpty() -> R.string.overlay_action_show_original
                                                else -> R.string.overlay_action_translate_screen
                                            },
                                        ),
                                    )
                                },
                                leadingIcon = {
                                    if (state.isTranslatingScreen) {
                                        CircularProgressIndicator(
                                            color = OverlayTextPrimary,
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(Icons.Default.Translate, null, Modifier.size(18.dp))
                                    }
                                },
                                colors = chipColors,
                            )
                        }
                        if (state.browserImageSearchEnabled) {
                            AssistChip(
                                onClick = controller::searchSelectedImageInBrowser,
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.overlay_action_image_search,
                                            state.browserImageSearchProviderName,
                                        ),
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.ImageSearch, null, Modifier.size(18.dp))
                                },
                                colors = chipColors,
                            )
                        }
                        AssistChip(
                            onClick = controller::shareSelectedCrop,
                            label = { Text(stringResource(R.string.overlay_action_share_crop)) },
                            leadingIcon = {
                                Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                            },
                            colors = chipColors,
                        )
                        if (state.imageUploadAvailable) {
                            AssistChip(
                                onClick = controller::uploadSelectedCrop,
                                label = { Text(stringResource(R.string.overlay_action_image_upload)) },
                                leadingIcon = {
                                    Icon(Icons.Default.Upload, null, Modifier.size(18.dp))
                                },
                                colors = chipColors,
                            )
                        }
                        if (state.selection != null || state.textSelection != null || state.selectedText.isNotBlank()) {
                            AssistChip(
                                onClick = controller::clearSelection,
                                label = { Text(stringResource(R.string.overlay_action_clear_selection)) },
                                colors = chipColors,
                            )
                        }
                    }
                }
            }
        }
    }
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
        modifier = Modifier.clickable(onClick = onClick),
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
