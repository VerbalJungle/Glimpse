package org.glimpse.app

import android.app.Application
import android.content.Intent
import org.glimpse.core.assist.GlimpseRuntimeDependencies
import org.glimpse.core.assist.GlimpseRuntimeRegistry
import org.glimpse.feature.barcode.ZxingCppBarcodeScanner
import org.glimpse.feature.ocr.NcnnPpOcrEngine
import org.glimpse.feature.ocr.OcrModelStore
import org.glimpse.feature.search.AiAppDiscoveryManager
import org.glimpse.feature.search.AiAppLauncher
import org.glimpse.feature.search.BrowserDiscoveryManager
import org.glimpse.feature.search.BrowserImageSearchLauncher
import org.glimpse.feature.search.BrowserTextSearchLauncher
import org.glimpse.feature.search.ImageShareLauncher
import org.glimpse.feature.translate.TranslationDiscoveryManager

class GlimpseApplication : Application() {

    lateinit var settingsStore: GlimpseSettingsStore
        private set

    lateinit var ocrModelStore: OcrModelStore
        private set

    lateinit var ocrEngine: NcnnPpOcrEngine
        private set

    lateinit var translationManager: TranslationDiscoveryManager
        private set

    lateinit var browserDiscoveryManager: BrowserDiscoveryManager
        private set

    lateinit var aiAppDiscoveryManager: AiAppDiscoveryManager
        private set

    lateinit var imageSearchLauncher: BrowserImageSearchLauncher
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = GlimpseSettingsStore(this)
        ocrModelStore = OcrModelStore(this)
        ocrEngine = NcnnPpOcrEngine(
            modelStore = ocrModelStore,
            useVulkanProvider = { settingsStore.current.ocrUseVulkan },
            maxSideLenProvider = { settingsStore.current.ocrMaxSideLen },
        )
        translationManager = TranslationDiscoveryManager(this)
        browserDiscoveryManager = BrowserDiscoveryManager(this)
        aiAppDiscoveryManager = AiAppDiscoveryManager(this)
        val browserLauncher = BrowserTextSearchLauncher(this)
        val imageShareLauncher = ImageShareLauncher(this)
        imageShareLauncher.clearSharedCropCache()
        val aiAppLauncher = AiAppLauncher(this, imageShareLauncher)
        val imageSearch = BrowserImageSearchLauncher(
            context = this,
            imageShareLauncher = imageShareLauncher,
            browserLauncher = browserLauncher,
            browserDiscoveryManager = browserDiscoveryManager,
        )
        imageSearch.clearTemporaryGalleryCrop()
        imageSearchLauncher = imageSearch

        GlimpseRuntimeRegistry.install(
            GlimpseRuntimeDependencies(
                ocrEngine = ocrEngine,
                barcodeScanner = ZxingCppBarcodeScanner(),
                translationManager = translationManager,
                browserLauncher = browserLauncher,
                imageSearchLauncher = imageSearch,
                imageShareLauncher = imageShareLauncher,
                aiAppLauncher = aiAppLauncher,
                reverseImageUploader = createReverseImageUploader(),
                settingsProvider = { settingsStore.current },
                settingsActivityIntent = { ctx -> Intent(ctx, MainActivity::class.java) },
            ),
        )
    }

    override fun onTerminate() {
        ocrEngine.close()
        super.onTerminate()
    }
}
