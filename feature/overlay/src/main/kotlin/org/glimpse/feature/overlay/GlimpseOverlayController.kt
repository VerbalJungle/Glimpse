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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.glimpse.core.model.BarcodeKind
import org.glimpse.core.model.DetectedBarcode
import org.glimpse.core.model.GlimpseSettings
import org.glimpse.core.model.NormalizedPoint
import org.glimpse.core.model.OcrResult
import org.glimpse.core.model.SelectionRegion
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult
import org.glimpse.feature.barcode.BarcodeScanner
import org.glimpse.feature.ocr.OcrEngine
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

data class GlimpseOverlayState(
    val bitmap: Bitmap? = null,
    val isWaitingForCapture: Boolean = false,
    val blockedInfo: BlockedInfo? = null,
    val isScanningOcr: Boolean = false,
    val isScanningBarcodes: Boolean = false,
    val ocrResult: OcrResult? = null,
    val barcodes: List<DetectedBarcode> = emptyList(),
    val selection: SelectionRegion? = null,
    val selectedText: String = "",
    val translationState: TranslationUiState = TranslationUiState.Idle,
    val translatedBlocks: Map<String, String> = emptyMap(),
    val isTranslatingScreen: Boolean = false,
    val showTranslatedOverlay: Boolean = false,
    val hasInlineTranslator: Boolean = false,
    val uploadState: UploadUiState = UploadUiState.Idle,
    val showAllTextBoxes: Boolean = true,
    val feedbackMessage: String? = null,
    val browserImageSearchEnabled: Boolean = false,
    val browserImageSearchProviderName: String = "",
    val imageUploadAvailable: Boolean = false,
)

class GlimpseOverlayController(
    private val context: Context,
    private val ocrEngine: OcrEngine,
    private val barcodeScanner: BarcodeScanner,
    private val translationManager: TranslationDiscoveryManager,
    private val browserLauncher: BrowserTextSearchLauncher,
    private val imageSearchLauncher: ImageSearchLauncher,
    private val imageShareLauncher: ImageShareLauncher,
    private val reverseImageUploader: ReverseImageUploader,
    private val settingsProvider: () -> GlimpseSettings,
    private val onDismiss: () -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onOpenAssistantSettings: (() -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var analysisJob: Job? = null

    private val _state = MutableStateFlow(
        GlimpseOverlayState(
            browserImageSearchEnabled = settingsProvider().enableBrowserImageSearch,
            browserImageSearchProviderName = settingsProvider().effectiveImageSearchProvider().name,
            imageUploadAvailable = reverseImageUploader.isAvailable &&
                settingsProvider().enableReverseImageUpload,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        ),
    )
    val state: StateFlow<GlimpseOverlayState> = _state.asStateFlow()

    private fun checkInlineTranslatorAvailable(): Boolean = runCatching {
        translationManager.resolveProvider(settingsProvider().preferredTranslationProviderId)
            ?.info?.supportsDirectResult == true
    }.getOrDefault(false)

    fun setWaitingForCapture() {
        analysisJob?.cancel()
        analysisJob = null
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            isWaitingForCapture = true,
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = settings.effectiveImageSearchProvider().name,
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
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
            title = "Bildschirm geschützt",
            message = reason,
            showAssistantSettingsAction = false,
        )
    }

    fun resetForHide() {
        analysisJob?.cancel()
        analysisJob = null
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = settings.effectiveImageSearchProvider().name,
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        )
    }

    fun startWithBitmap(bitmap: Bitmap) {
        analysisJob?.cancel()
        val settings = settingsProvider()
        _state.value = GlimpseOverlayState(
            bitmap = bitmap,
            isWaitingForCapture = false,
            blockedInfo = null,
            isScanningOcr = true,
            isScanningBarcodes = true,
            browserImageSearchEnabled = settings.enableBrowserImageSearch,
            browserImageSearchProviderName = settings.effectiveImageSearchProvider().name,
            imageUploadAvailable = reverseImageUploader.isAvailable && settings.enableReverseImageUpload,
            hasInlineTranslator = checkInlineTranslatorAvailable(),
        )

        analysisJob = scope.launch {
            val ocrDeferred = async { ocrEngine.recognize(bitmap) }
            val barcodeDeferred = async { barcodeScanner.scan(bitmap) }

            val barcodes = barcodeDeferred.await()
            _state.update { it.copy(barcodes = barcodes, isScanningBarcodes = false) }

            val ocr = ocrDeferred.await()
            _state.update { current ->
                val updatedSelectedText = if (current.selectedText.isBlank() && current.selection != null) {
                    extractIntersectingText(ocr, current.selection)
                } else {
                    current.selectedText
                }
                current.copy(
                    ocrResult = ocr,
                    isScanningOcr = false,
                    selectedText = updatedSelectedText,
                )
            }
        }
    }

    fun updateSelectionPath(points: List<NormalizedPoint>) {
        if (points.size < 2) return
        val region = SelectionRegion.fromPath(points)
        val ocr = _state.value.ocrResult
        val text = if (ocr != null) extractIntersectingText(ocr, region) else ""
        _state.update {
            it.copy(
                selection = region,
                selectedText = text,
                translationState = TranslationUiState.Idle,
                uploadState = UploadUiState.Idle,
            )
        }
    }

    fun clearSelection() {
        _state.update {
            it.copy(
                selection = null,
                selectedText = "",
                translationState = TranslationUiState.Idle,
                uploadState = UploadUiState.Idle,
            )
        }
    }

    fun selectTextBlock(text: String) {
        _state.update {
            it.copy(
                selectedText = text.trim(),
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
            if (it.translatedBlocks.isEmpty()) it else it.copy(showTranslatedOverlay = !it.showTranslatedOverlay)
        }
    }

    fun copyText(text: String) {
        if (text.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Glimpse", text))
        _state.update { it.copy(feedbackMessage = "In Zwischenablage kopiert") }
    }

    fun searchSelectedText() {
        val query = _state.value.selectedText.trim()
        if (query.isEmpty()) return
        val settings = settingsProvider()
        val template = settings.effectiveSearchUrlTemplate()
        browserLauncher.search(template, query, settings.selectedBrowserPackage)
            .onSuccess { onDismiss() }
            .onFailure { err ->
                _state.update {
                    it.copy(feedbackMessage = err.message ?: "Suche konnte nicht geöffnet werden")
                }
            }
    }

    fun translateSelectedText() {
        val text = _state.value.selectedText.trim()
        if (text.isEmpty()) return
        val settings = settingsProvider()
        val provider = translationManager.resolveProvider(settings.preferredTranslationProviderId)
        if (provider == null) {
            _state.update {
                it.copy(
                    translationState = TranslationUiState.Error(
                        "Keine Übersetzungs-App oder kein AIDL-Dienst gefunden.",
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
                                err.message ?: "Übersetzung fehlgeschlagen",
                            ),
                        )
                    }
                }
        }
    }

    fun translateScreen() {
        val current = _state.value
        if (current.isTranslatingScreen) return

        if (current.translatedBlocks.isNotEmpty()) {
            toggleTranslatedOverlay()
            return
        }

        val blocks = current.ocrResult?.blocks.orEmpty().filter { it.text.isNotBlank() }
        if (blocks.isEmpty()) {
            _state.update { it.copy(feedbackMessage = "Kein Text zum Übersetzen erkannt.") }
            return
        }

        val settings = settingsProvider()
        val provider = translationManager.resolveProvider(settings.preferredTranslationProviderId)
        if (provider == null || !provider.info.supportsDirectResult) {
            _state.update {
                it.copy(
                    hasInlineTranslator = false,
                    feedbackMessage = "Kein Inline-AIDL-Übersetzer verfügbar.",
                )
            }
            return
        }

        _state.update { it.copy(isTranslatingScreen = true) }
        scope.launch {
            val requests = blocks.map { block ->
                TranslationRequest(
                    text = block.text,
                    sourceLang = "auto",
                    targetLang = settings.targetLanguageCode,
                )
            }
            val results = provider.translateBatch(requests)
            val translatedMap = LinkedHashMap<String, String>()
            var firstError: String? = null

            blocks.forEachIndexed { index, block ->
                val result = results.getOrNull(index)
                if (result != null) {
                    result.onSuccess { tr ->
                        if (tr.translatedText.isNotBlank()) {
                            translatedMap[block.id] = tr.translatedText
                        }
                    }.onFailure { err ->
                        if (firstError == null) {
                            firstError = err.message
                        }
                    }
                }
            }

            if (translatedMap.isEmpty()) {
                _state.update {
                    it.copy(
                        isTranslatingScreen = false,
                        feedbackMessage = firstError ?: "Bildschirm-Übersetzung fehlgeschlagen.",
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        isTranslatingScreen = false,
                        translatedBlocks = translatedMap,
                        showTranslatedOverlay = true,
                    )
                }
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
                _state.update {
                    it.copy(feedbackMessage = err.message ?: "Bildsuche konnte nicht geöffnet werden")
                }
            }
        }
    }

    fun shareSelectedCrop() {
        val bitmap = _state.value.bitmap ?: return
        val rect = _state.value.selection?.boundingBox
        scope.launch {
            imageShareLauncher.shareCrop(bitmap, rect, "Ausschnitt teilen")
                .onFailure { err ->
                    _state.update {
                        it.copy(feedbackMessage = err.message ?: "Teilen fehlgeschlagen")
                    }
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
                it.copy(uploadState = UploadUiState.Error("Kein Upload-Endpunkt konfiguriert."))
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
                                it.copy(uploadState = UploadUiState.Error(err.message ?: "Browser-Fehler"))
                            }
                        }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(uploadState = UploadUiState.Error(err.message ?: "Upload fehlgeschlagen"))
                    }
                }
        }
    }

    fun handleBarcodeClick(barcode: DetectedBarcode) {
        if (barcode.kind == BarcodeKind.URL) {
            browserLauncher.openUrl(barcode.rawValue, settingsProvider().selectedBrowserPackage)
                .onSuccess { onDismiss() }
                .onFailure { err ->
                    _state.update { it.copy(feedbackMessage = err.message ?: "URL konnte nicht geöffnet werden") }
                }
        } else {
            copyText(barcode.rawValue)
        }
    }

    fun consumeFeedback() {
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
        scope.cancel()
        imageShareLauncher.clearSharedCropCache()
    }

    private fun extractIntersectingText(ocr: OcrResult, region: SelectionRegion): String {
        return ocr.blocks
            .filter { it.bounds.intersects(region.boundingBox) }
            .joinToString(separator = "\n") { it.text }
            .trim()
    }
}
