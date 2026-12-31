package org.glimpse.core.assist

import android.content.Context
import android.content.Intent
import org.glimpse.core.model.GlimpseSettings
import org.glimpse.feature.barcode.BarcodeScanner
import org.glimpse.feature.ocr.OcrEngine
import org.glimpse.feature.overlay.GlimpseOverlayController
import org.glimpse.feature.search.AiAppLauncher
import org.glimpse.feature.search.BrowserTextSearchLauncher
import org.glimpse.feature.search.ImageSearchLauncher
import org.glimpse.feature.search.ImageShareLauncher
import org.glimpse.feature.search.ReverseImageUploader
import org.glimpse.feature.translate.TranslationDiscoveryManager

data class GlimpseRuntimeDependencies(
    val ocrEngine: OcrEngine,
    val barcodeScanner: BarcodeScanner,
    val translationManager: TranslationDiscoveryManager,
    val browserLauncher: BrowserTextSearchLauncher,
    val imageSearchLauncher: ImageSearchLauncher,
    val imageShareLauncher: ImageShareLauncher,
    val aiAppLauncher: AiAppLauncher,
    val reverseImageUploader: ReverseImageUploader,
    val settingsProvider: () -> GlimpseSettings,
    val settingsActivityIntent: (Context) -> Intent,
)

object GlimpseRuntimeRegistry {
    @Volatile
    private var dependencies: GlimpseRuntimeDependencies? = null

    fun install(deps: GlimpseRuntimeDependencies) {
        dependencies = deps
    }

    fun require(): GlimpseRuntimeDependencies =
        checkNotNull(dependencies) { "GlimpseRuntimeRegistry was not initialized in Application.onCreate()" }

    fun createOverlayController(
        context: Context,
        onDismiss: () -> Unit,
        onOpenSettings: () -> Unit,
        onOpenAssistantSettings: (() -> Unit)? = null,
    ): GlimpseOverlayController {
        val deps = require()
        return GlimpseOverlayController(
            context = context,
            ocrEngine = deps.ocrEngine,
            barcodeScanner = deps.barcodeScanner,
            translationManager = deps.translationManager,
            browserLauncher = deps.browserLauncher,
            imageSearchLauncher = deps.imageSearchLauncher,
            imageShareLauncher = deps.imageShareLauncher,
            aiAppLauncher = deps.aiAppLauncher,
            reverseImageUploader = deps.reverseImageUploader,
            settingsProvider = deps.settingsProvider,
            onDismiss = onDismiss,
            onOpenSettings = onOpenSettings,
            onOpenAssistantSettings = onOpenAssistantSettings,
        )
    }

    fun openSettings(context: Context) {
        val intent = require().settingsActivityIntent(context).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
    }
}
