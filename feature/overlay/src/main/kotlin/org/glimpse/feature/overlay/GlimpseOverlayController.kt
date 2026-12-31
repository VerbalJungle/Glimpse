package org.glimpse.feature.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.glimpse.core.model.AssistBoundsCandidate
import org.glimpse.core.model.BarcodeKind
import org.glimpse.core.model.BoxCorner
import org.glimpse.core.model.BrowserImageSearchProvider
import org.glimpse.core.model.DetectedBarcode
import org.glimpse.core.model.GlimpseSettings
import org.glimpse.core.model.NormalizedPoint
import org.glimpse.core.model.NormalizedRect
import org.glimpse.core.model.OcrResult
import org.glimpse.core.model.ParagraphGrouper
import org.glimpse.core.model.RegionBoxEngine
import org.glimpse.core.model.SelectionHandleAnchors
import org.glimpse.core.model.SelectionRegion
import org.glimpse.core.model.TextCursor
import org.glimpse.core.model.TextHighlightSlice
import org.glimpse.core.model.TextSelectionEngine
import org.glimpse.core.model.TextSelectionSpan
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult
import org.glimpse.feature.barcode.BarcodeScanner
import org.glimpse.feature.ocr.OcrEngine
import org.glimpse.feature.search.AiAppLauncher
import org.glimpse.feature.search.BitmapCropper
import org.glimpse.feature.search.BrowserTextSearchLauncher
import org.glimpse.feature.search.ImageSearchLauncher
import org.glimpse.feature.search.ImageShareLauncher
import org.glimpse.feature.search.ReverseImageUploader
import org.glimpse.feature.translate.TranslationDiscoveryManager

data class BlockedInfo(
    val title: String,
    val message: String,
    val showAssistantSettingsAction: Boolean = false,
)

sealed interface TranslationUiState {
    data object Idle : TranslationUiState
    data object Loading : TranslationUiState
    data class Success(val result: TranslationResult) : TranslationUiState
    data class Error(val message: String) : TranslationUiState
}

sealed interface UploadUiState {
    data object Idle : UploadUiState
    data object Uploading : UploadUiState
    data class Error(val message: String) : UploadUiState
}

data class TranslatedOverlayBlock(
    val id: String,
    val originalText: String,
    val translatedText: String,
    val bounds: NormalizedRect,
    val lineCount: Int,
    val averageLineHeight: Float,
    val backgroundColorArgb: Int,
    val textColorArgb: Int,
    val borderColorArgb: Int,
)

data class GlimpseOverlayState(
    val bitmap: Bitmap? = null,
    val isWaitingForCapture: Boolean = false,
    val blockedInfo: BlockedInfo? = null,
    val isScanningOcr: Boolean = false,
    val isScanningBarcodes: Boolean = false,
    val ocrResult: OcrResult? = null,
    val barcodes: List<DetectedBarcode> = emptyList(),
    val selection: SelectionRegion? = null,
    val textSelection: TextSelectionSpan? = null,
    val textHighlights: List<TextHighlightSlice> = emptyList(),
    val handleAnchors: SelectionHandleAnchors? = null,
    val selectedText: String = "",
    val subSelectedText: String? = null,
    val translationState: TranslationUiState = TranslationUiState.Idle,
    val translatedOverlayBlocks: List<TranslatedOverlayBlock> = emptyList(),
    val isTranslatingScreen: Boolean = false,
    val translatedProgressDone: Int = 0,
    val translatedProgressTotal: Int = 0,
    val showTranslatedOverlay: Boolean = false,
    val hasInlineTranslator: Boolean = false,
    val uploadState: UploadUiState = UploadUiState.Idle,
    val showAllTextBoxes: Boolean = true,
    val feedbackMessage: String? = null,
    val browserImageSearchEnabled: Boolean = false,
    val browserImageSearchProviderName: String = "",
    val imageUploadAvailable: Boolean = false,
    val aiAssistantEnabled: Boolean = false,
) {
    val activeText: String
        get() = subSelectedText?.takeIf { it.isNotBlank() } ?: selectedText
}

class GlimpseOverlayController(
    context: Context,
    private val ocrEngine: OcrEngine,
    private val barcodeScanner: BarcodeScanner,
    private val translationManager: TranslationDiscoveryManager,
    private val browserLauncher: BrowserTextSearchLauncher,
    private val imageSearchLauncher: ImageSearchLauncher,
    private val imageShareLauncher: ImageShareLauncher,
    private val aiAppLauncher: AiAppLauncher,
    private val reverseImageUploader: ReverseImageUploader,
    private val settingsProvider: () -> GlimpseSettings,
    private val onDismiss: () -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onOpenAssistantSettings: (() -> Unit)? = null,
) {
    @Volatile
    private var localizedContext: Context = context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var analysisJob: Job? = null
    private var feedbackJob: Job? = null
    private var tapDetectJob: Job? = null
    private var screenTranslateJob: Job? = null
    private var translatedScopeRect: NormalizedRect? = null
    private var assistCandidates: List<AssistBoundsCandidate> = emptyList()
    private var dragAnchorCursor: TextCursor? = null

    private val _state = MutableStateFlow(
        GlimpseOverlayState(
            browserImageSearchEnabled = settingsProvider().enableBrowserImageSearch,
            browserImageSearchProviderName = resolveImageSearchProviderName(settingsProvider()),
            imageUploadAvailable = reverseImageUploader.isAvailable &&
                settingsProvider().enableReverseImageUpload,
            aiAssistantEnabled = settingsProvider().enableAiAssistant,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        ),
    )
    val state: StateFlow<GlimpseOverlayState> = _state.asStateFlow()

    fun updateLocalizedContext(newContext: Context) {
        localizedContext = newContext
        _state.update {
            it.copy(browserImageSearchProviderName = resolveImageSearchProviderName(settingsProvider()))
        }
    }

    private fun resolveImageSearchProviderName(settings: GlimpseSettings): String {
        val provider = settings.effectiveImageSearchProvider()
        return if (provider.id == BrowserImageSearchProvider.CUSTOM_ID) {
            localizedContext.getString(R.string.overlay_custom_provider)
        } else {
            provider.name
        }
    }

    private fun checkInlineTranslatorAvailable(): Boolean = runCatching {
        translationManager.resolveInlineProvider(settingsProvider().preferredTranslationProviderId) != null
    }.getOrDefault(false)

    fun setAssistCandidates(candidates: List<AssistBoundsCandidate>) {
        assistCandidates = candidates
    }

    fun setWaitingForCapture() {
        analysisJob?.cancel()
        analysisJob = null
        feedbackJob?.cancel()
        feedbackJob = null
        tapDetectJob?.cancel()
        tapDetectJob = null
        screenTranslateJob?.cancel()
        screenTranslateJob = null
        translatedScopeRect = null
        assistCandidates = emptyList()
        dragAnchorCursor = null
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            isWaitingForCapture = true,
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = resolveImageSearchProviderName(settings),
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
            aiAssistantEnabled = settings.enableAiAssistant,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        )
    }

    fun setBlocked(
        title: String,
        message: String,
        showAssistantSettingsAction: Boolean = false,
    ) {
        analysisJob?.cancel()
        analysisJob = null
        _state.update {
            it.copy(
                bitmap = null,
                isWaitingForCapture = false,
                blockedInfo = BlockedInfo(
                    title = title,
                    message = message,
                    showAssistantSettingsAction = showAssistantSettingsAction,
                ),
                isScanningOcr = false,
                isScanningBarcodes = false,
            )
        }
    }

    fun setBlocked(reason: String) {
        setBlocked(
            title = localizedContext.getString(R.string.overlay_blocked_default_title),
            message = reason,
            showAssistantSettingsAction = false,
        )
    }

    fun resetForHide() {
        analysisJob?.cancel()
        analysisJob = null
        feedbackJob?.cancel()
        feedbackJob = null
        tapDetectJob?.cancel()
        tapDetectJob = null
        screenTranslateJob?.cancel()
        screenTranslateJob = null
        translatedScopeRect = null
        assistCandidates = emptyList()
        dragAnchorCursor = null
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = resolveImageSearchProviderName(settings),
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
            aiAssistantEnabled = settings.enableAiAssistant,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        )
    }

    fun startWithBitmap(bitmap: Bitmap) {
        analysisJob?.cancel()
        screenTranslateJob?.cancel()
        screenTranslateJob = null
        translatedScopeRect = null
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            bitmap = bitmap,
            isWaitingForCapture = false,
            blockedInfo = null,
            isScanningOcr = true,
            isScanningBarcodes = true,
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = resolveImageSearchProviderName(settings),
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
            aiAssistantEnabled = settings.enableAiAssistant,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        )

        analysisJob = scope.launch {
            val ocrDeferred = async { ocrEngine.recognize(bitmap) }
            val barcodeDeferred = async { barcodeScanner.scan(bitmap) }

            val barcodes = barcodeDeferred.await()
            _state.update { it.copy(barcodes = barcodes, isScanningBarcodes = false) }

            val ocr = ocrDeferred.await()
            val sortedBlocks = TextSelectionEngine.sortInReadingOrder(ocr.blocks)
            val sortedOcr = ocr.copy(blocks = sortedBlocks)
            _state.update { current ->
                if (current.selectedText.isBlank() && current.selection != null) {
                    val span = TextSelectionEngine.spanForRegion(sortedBlocks, current.selection)
                    current.copy(
                        ocrResult = sortedOcr,
                        isScanningOcr = false,
                        textSelection = span,
                        textHighlights = span?.let { TextSelectionEngine.computeHighlights(sortedBlocks, it) }.orEmpty(),
                        handleAnchors = span?.let { TextSelectionEngine.computeHandleAnchors(sortedBlocks, it) },
                        selectedText = span?.let { TextSelectionEngine.extractText(sortedBlocks, it) }.orEmpty(),
                        subSelectedText = null,
                    )
                } else {
                    current.copy(
                        ocrResult = sortedOcr,
                        isScanningOcr = false,
                    )
                }
            }
        }
    }

    fun updateSelectionPath(points: List<NormalizedPoint>) {
        if (points.size < 2) return
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        val region = SelectionRegion.fromPath(points)
        val blocks = _state.value.ocrResult?.blocks.orEmpty()
        val span = TextSelectionEngine.spanForRegion(blocks, region)
        _state.update {
            it.copy(
                selection = region,
                textSelection = span,
                textHighlights = span?.let { s -> TextSelectionEngine.computeHighlights(blocks, s) }.orEmpty(),
                handleAnchors = span?.let { s -> TextSelectionEngine.computeHandleAnchors(blocks, s) },
                selectedText = span?.let { s -> TextSelectionEngine.extractText(blocks, s) }.orEmpty(),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
                uploadState = UploadUiState.Idle,
            )
        }
    }

    private fun applyRegionBox(rect: NormalizedRect) {
        val region = SelectionRegion.fromRect(rect)
        val blocks = _state.value.ocrResult?.blocks.orEmpty()
        val span = TextSelectionEngine.spanForRegion(blocks, region)
        _state.update {
            it.copy(
                selection = region,
                textSelection = span,
                textHighlights = span?.let { s -> TextSelectionEngine.computeHighlights(blocks, s) }.orEmpty(),
                handleAnchors = span?.let { s -> TextSelectionEngine.computeHandleAnchors(blocks, s) },
                selectedText = span?.let { s -> TextSelectionEngine.extractText(blocks, s) }.orEmpty(),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
                uploadState = UploadUiState.Idle,
            )
        }
    }

    fun moveSelectionBox(deltaX: Float, deltaY: Float) {
        val current = _state.value.selection ?: return
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        applyRegionBox(RegionBoxEngine.move(current.boundingBox, deltaX, deltaY))
    }

    fun resizeSelectionCorner(corner: BoxCorner, target: NormalizedPoint) {
        val current = _state.value.selection ?: return
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        applyRegionBox(RegionBoxEngine.resizeCorner(current.boundingBox, corner, target))
    }

    fun selectRegionAtTap(point: NormalizedPoint) {
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null

        val assistMatch = RegionBoxEngine.pickBestAssistCandidate(assistCandidates, point)
        if (assistMatch != null) {
            applyRegionBox(assistMatch)
            return
        }

        val snapshotBitmap = _state.value.bitmap ?: return
        tapDetectJob = scope.launch {
            val detected = BitmapTapRegionDetector.detect(snapshotBitmap, point) ?: return@launch
            val latest = _state.value
            if (latest.bitmap === snapshotBitmap &&
                latest.selection == null &&
                latest.textSelection == null &&
                latest.selectedText.isBlank()
            ) {
                applyRegionBox(detected)
            }
        }
    }

    fun clearSelection() {
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        _state.update {
            it.copy(
                selection = null,
                textSelection = null,
                textHighlights = emptyList(),
                handleAnchors = null,
                selectedText = "",
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
                uploadState = UploadUiState.Idle,
            )
        }
    }

    fun selectBlock(blockIndex: Int) {
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        val blocks = _state.value.ocrResult?.blocks.orEmpty()
        val span = TextSelectionEngine.spanForBlock(blocks, blockIndex) ?: return
        _state.update {
            it.copy(
                selection = null,
                textSelection = span,
                textHighlights = TextSelectionEngine.computeHighlights(blocks, span),
                handleAnchors = TextSelectionEngine.computeHandleAnchors(blocks, span),
                selectedText = TextSelectionEngine.extractText(blocks, span),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
            )
        }
    }

    fun selectWordAt(blockIndex: Int, normalizedX: Float) {
        tapDetectJob?.cancel()
        tapDetectJob = null
        dragAnchorCursor = null
        val blocks = _state.value.ocrResult?.blocks.orEmpty()
        val span = TextSelectionEngine.spanForWordAt(blocks, blockIndex, normalizedX) ?: return
        _state.update {
            it.copy(
                selection = null,
                textSelection = span,
                textHighlights = TextSelectionEngine.computeHighlights(blocks, span),
                handleAnchors = TextSelectionEngine.computeHandleAnchors(blocks, span),
                selectedText = TextSelectionEngine.extractText(blocks, span),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
            )
        }
    }

    fun beginHandleDrag(isStartHandle: Boolean) {
        val currentSpan = _state.value.textSelection?.normalized() ?: return
        dragAnchorCursor = if (isStartHandle) currentSpan.end else currentSpan.start
        _state.update { it.copy(selection = null) }
    }

    fun updateHandleDrag(point: NormalizedPoint) {
        val anchor = dragAnchorCursor ?: return
        val blocks = _state.value.ocrResult?.blocks.orEmpty()
        if (blocks.isEmpty()) return
        val moving = TextSelectionEngine.nearestCursor(blocks, point) ?: return
        val span = TextSelectionEngine.spanFromAnchorAndMoving(blocks, anchor, moving)
        _state.update {
            it.copy(
                textSelection = span,
                textHighlights = TextSelectionEngine.computeHighlights(blocks, span),
                handleAnchors = TextSelectionEngine.computeHandleAnchors(blocks, span),
                selectedText = TextSelectionEngine.extractText(blocks, span),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
            )
        }
    }

    fun endHandleDrag() {
        dragAnchorCursor = null
    }

    fun updateSubSelection(subText: String?) {
        val cleaned = subText?.takeIf { it.isNotBlank() }
        _state.update { current ->
            if (current.subSelectedText == cleaned) {
                current
            } else {
                current.copy(
                    subSelectedText = cleaned,
                    translationState = TranslationUiState.Idle,
                )
            }
        }
    }

    fun selectTextBlock(text: String) {
        dragAnchorCursor = null
        _state.update {
            it.copy(
                selection = null,
                textSelection = null,
                textHighlights = emptyList(),
                handleAnchors = null,
                selectedText = text.trim(),
                subSelectedText = null,
                translationState = TranslationUiState.Idle,
            )
        }
    }

    fun updateSelectedText(text: String) {
        _state.update { it.copy(selectedText = text) }
    }

    fun toggleAllTextBoxes() {
        _state.update { it.copy(showAllTextBoxes = !it.showAllTextBoxes) }
    }

    fun toggleTranslatedOverlay() {
        _state.update {
            if (it.translatedOverlayBlocks.isEmpty()) it else it.copy(showTranslatedOverlay = !it.showTranslatedOverlay)
        }
    }

    private fun showFeedback(message: String) {
        feedbackJob?.cancel()
        _state.update { it.copy(feedbackMessage = message) }
        feedbackJob = scope.launch {
            delay(2500L)
            _state.update { current ->
                if (current.feedbackMessage == message) current.copy(feedbackMessage = null) else current
            }
        }
    }

    fun copyText(text: String) {
        if (text.isBlank()) return
        val clipboard = localizedContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Glimpse", text))
        showFeedback(localizedContext.getString(R.string.overlay_copied_to_clipboard))
    }

    fun searchSelectedText() {
        val query = _state.value.activeText.trim()
        if (query.isEmpty()) return
        val settings = settingsProvider()
        val template = settings.effectiveSearchUrlTemplate()
        browserLauncher.search(template, query, settings.selectedBrowserPackage)
            .onSuccess { onDismiss() }
            .onFailure { err ->
                showFeedback(err.message ?: localizedContext.getString(R.string.overlay_search_open_failed))
            }
    }

    fun shareSelectedText() {
        val text = _state.value.activeText.trim()
        if (text.isEmpty()) return
        imageShareLauncher.shareText(
            text = text,
            chooserTitle = localizedContext.getString(R.string.overlay_share_text_title),
        )
            .onSuccess { onDismiss() }
            .onFailure { err ->
                showFeedback(err.message ?: localizedContext.getString(R.string.overlay_share_failed))
            }
    }

    fun askAiWithSelectedText() {
        val text = _state.value.activeText.trim()
        if (text.isEmpty()) return
        val settings = settingsProvider()
        if (!settings.enableAiAssistant) return
        aiAppLauncher.sendText(
            text = text,
            promptPrefix = settings.aiPromptPrefix,
            targetPackage = settings.selectedAiAppPackage,
            chooserTitle = localizedContext.getString(R.string.overlay_ai_chooser_title),
        )
            .onSuccess { onDismiss() }
            .onFailure { err ->
                showFeedback(err.message ?: localizedContext.getString(R.string.overlay_ai_open_failed))
            }
    }

    fun askAiWithSelectedCrop() {
        val bitmap = _state.value.bitmap ?: return
        val settings = settingsProvider()
        if (!settings.enableAiAssistant) return
        val rect = _state.value.selection?.boundingBox
        val extractedText = _state.value.activeText.trim()
        scope.launch {
            aiAppLauncher.sendCrop(
                bitmap = bitmap,
                rect = rect,
                extractedText = extractedText,
                promptPrefix = settings.aiPromptPrefix,
                targetPackage = settings.selectedAiAppPackage,
                chooserTitle = localizedContext.getString(R.string.overlay_ai_chooser_title),
            )
                .onSuccess { onDismiss() }
                .onFailure { err ->
                    showFeedback(err.message ?: localizedContext.getString(R.string.overlay_ai_open_failed))
                }
        }
    }

    fun translateSelectedText() {
        val text = _state.value.activeText.trim()
        if (text.isEmpty()) return
        val settings = settingsProvider()
        val provider = translationManager.resolveProvider(settings.preferredTranslationProviderId)
        if (provider == null) {
            _state.update {
                it.copy(
                    translationState = TranslationUiState.Error(
                        localizedContext.getString(R.string.overlay_no_translation_provider),
                    ),
                )
            }
            return
        }

        _state.update { it.copy(translationState = TranslationUiState.Loading) }
        scope.launch {
            val request = TranslationRequest(
                text = text,
                sourceLang = "auto",
                targetLang = settings.targetLanguageCode,
            )
            provider.translate(request)
                .onSuccess { result ->
                    if (!provider.info.supportsDirectResult) {
                        onDismiss()
                    } else {
                        _state.update { it.copy(translationState = TranslationUiState.Success(result)) }
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            translationState = TranslationUiState.Error(
                                err.message ?: localizedContext.getString(R.string.overlay_translation_failed),
                            ),
                        )
                    }
                }
        }
    }

    fun translateScreen() {
        val current = _state.value
        if (current.isTranslatingScreen) {
            screenTranslateJob?.cancel()
            screenTranslateJob = null
            _state.update { it.copy(isTranslatingScreen = false) }
            return
        }

        val scopeRect = current.selection?.boundingBox
        if (current.translatedOverlayBlocks.isNotEmpty() && translatedScopeRect == scopeRect) {
            toggleTranslatedOverlay()
            return
        }

        val allBlocks = current.ocrResult?.blocks.orEmpty().filter { it.text.isNotBlank() }
        val candidateBlocks = if (scopeRect != null) {
            allBlocks.filter { it.bounds.intersects(scopeRect) }
        } else {
            allBlocks
        }
        val paragraphs = ParagraphGrouper.group(candidateBlocks, filterTranslatable = true)
            .ifEmpty { ParagraphGrouper.group(candidateBlocks, filterTranslatable = false) }
        if (paragraphs.isEmpty()) {
            showFeedback(localizedContext.getString(R.string.overlay_no_text_to_translate))
            return
        }

        val settings = settingsProvider()
        val provider = translationManager.resolveInlineProvider(settings.preferredTranslationProviderId)
        if (provider == null) {
            _state.update { it.copy(hasInlineTranslator = false) }
            showFeedback(localizedContext.getString(R.string.overlay_no_inline_translator))
            return
        }

        val bitmapSnapshot = current.bitmap
        translatedScopeRect = scopeRect
        _state.update {
            it.copy(
                isTranslatingScreen = true,
                showTranslatedOverlay = true,
                translatedOverlayBlocks = emptyList(),
                translatedProgressDone = 0,
                translatedProgressTotal = paragraphs.size,
            )
        }

        screenTranslateJob = scope.launch {
            val palettes = withContext(Dispatchers.Default) {
                paragraphs.map { para ->
                    BitmapColorSampler.sampleParagraphPalette(bitmapSnapshot, para.bounds)
                }
            }
            val requests = paragraphs.map { para ->
                TranslationRequest(
                    text = para.originalText,
                    sourceLang = "auto",
                    targetLang = settings.targetLanguageCode,
                )
            }
            var firstError: String? = null
            var receivedAny = false

            provider.translateBatchStreaming(requests) { index, result ->
                val para = paragraphs[index]
                val palette = palettes[index]
                var overlayBlock: TranslatedOverlayBlock? = null
                result.onSuccess { tr ->
                    if (tr.translatedText.isNotBlank()) {
                        receivedAny = true
                        overlayBlock = TranslatedOverlayBlock(
                            id = para.id,
                            originalText = para.originalText,
                            translatedText = tr.translatedText,
                            bounds = para.bounds,
                            lineCount = para.lineCount,
                            averageLineHeight = para.averageLineHeight,
                            backgroundColorArgb = palette.backgroundColorArgb,
                            textColorArgb = palette.textColorArgb,
                            borderColorArgb = palette.borderColorArgb,
                        )
                    }
                }.onFailure { err ->
                    if (firstError == null) {
                        firstError = err.message
                    }
                }

                _state.update { stateNow ->
                    stateNow.copy(
                        translatedOverlayBlocks = overlayBlock?.let { stateNow.translatedOverlayBlocks + it }
                            ?: stateNow.translatedOverlayBlocks,
                        translatedProgressDone = stateNow.translatedProgressDone + 1,
                    )
                }
            }

            if (!receivedAny) {
                translatedScopeRect = null
                _state.update {
                    it.copy(
                        isTranslatingScreen = false,
                        showTranslatedOverlay = false,
                    )
                }
                showFeedback(firstError ?: localizedContext.getString(R.string.overlay_screen_translation_failed))
            } else {
                _state.update { it.copy(isTranslatingScreen = false) }
            }
        }
    }

    fun searchSelectedImageInBrowser() {
        val bitmap = _state.value.bitmap ?: return
        val settings = settingsProvider()
        if (!settings.enableBrowserImageSearch) return
        val provider = settings.effectiveImageSearchProvider()
        val rect = _state.value.selection?.boundingBox
        scope.launch {
            imageSearchLauncher.launch(
                bitmap = bitmap,
                rect = rect,
                provider = provider,
                browserPackage = settings.selectedBrowserPackage,
                saveToGallery = settings.saveCropToGalleryForBrowserUpload,
            ).onSuccess {
                onDismiss()
            }.onFailure { err ->
                showFeedback(err.message ?: localizedContext.getString(R.string.overlay_image_search_open_failed))
            }
        }
    }

    fun saveSelectedCrop() {
        val bitmap = _state.value.bitmap ?: return
        val rect = _state.value.selection?.boundingBox
        scope.launch {
            imageShareLauncher.saveCropToGallery(bitmap, rect)
                .onSuccess {
                    showFeedback(localizedContext.getString(R.string.overlay_saved_to_gallery))
                }
                .onFailure { err ->
                    showFeedback(err.message ?: localizedContext.getString(R.string.overlay_save_failed))
                }
        }
    }

    fun shareSelectedCrop() {
        val bitmap = _state.value.bitmap ?: return
        val rect = _state.value.selection?.boundingBox
        scope.launch {
            imageShareLauncher.shareCrop(bitmap, rect, localizedContext.getString(R.string.overlay_action_share_crop))
                .onSuccess { onDismiss() }
                .onFailure { err ->
                    showFeedback(err.message ?: localizedContext.getString(R.string.overlay_share_failed))
                }
        }
    }

    fun uploadSelectedCrop() {
        val bitmap = _state.value.bitmap ?: return
        val settings = settingsProvider()
        if (!reverseImageUploader.isAvailable || !settings.enableReverseImageUpload) {
            return
        }
        val config = settings.effectiveUploadConfig()
        if (config.endpointUrl.isBlank()) {
            _state.update {
                it.copy(uploadState = UploadUiState.Error(localizedContext.getString(R.string.overlay_no_upload_endpoint)))
            }
            return
        }
        val rect = _state.value.selection?.boundingBox
        _state.update { it.copy(uploadState = UploadUiState.Uploading) }
        scope.launch {
            val cropped = BitmapCropper.crop(bitmap, rect)
            val pngBytes = try {
                BitmapCropper.toPngBytes(cropped)
            } finally {
                if (cropped !== bitmap && !cropped.isRecycled) {
                    cropped.recycle()
                }
            }
            reverseImageUploader.uploadAndGetResultUrl(pngBytes, config)
                .onSuccess { url ->
                    _state.update { it.copy(uploadState = UploadUiState.Idle) }
                    browserLauncher.openUrl(url, settings.selectedBrowserPackage)
                        .onSuccess { onDismiss() }
                        .onFailure { err ->
                            _state.update {
                                it.copy(
                                    uploadState = UploadUiState.Error(
                                        err.message ?: localizedContext.getString(R.string.overlay_browser_error),
                                    ),
                                )
                            }
                        }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            uploadState = UploadUiState.Error(
                                err.message ?: localizedContext.getString(R.string.overlay_upload_failed),
                            ),
                        )
                    }
                }
        }
    }

    fun handleBarcodeClick(barcode: DetectedBarcode) {
        if (barcode.kind == BarcodeKind.URL) {
            browserLauncher.openUrl(barcode.rawValue, settingsProvider().selectedBrowserPackage)
                .onSuccess { onDismiss() }
                .onFailure { err ->
                    showFeedback(err.message ?: localizedContext.getString(R.string.overlay_url_open_failed))
                }
        } else {
            copyText(barcode.rawValue)
        }
    }

    fun consumeFeedback() {
        feedbackJob?.cancel()
        feedbackJob = null
        _state.update { it.copy(feedbackMessage = null) }
    }

    fun openSettings() {
        onOpenSettings()
    }

    fun openAssistantSettings() {
        onOpenAssistantSettings?.invoke() ?: onOpenSettings()
    }

    fun dismiss() {
        onDismiss()
    }

    fun destroy() {
        analysisJob?.cancel()
        analysisJob = null
        feedbackJob?.cancel()
        feedbackJob = null
        tapDetectJob?.cancel()
        tapDetectJob = null
        screenTranslateJob?.cancel()
        screenTranslateJob = null
        translatedScopeRect = null
        assistCandidates = emptyList()
        dragAnchorCursor = null
        scope.cancel()
    }
}
