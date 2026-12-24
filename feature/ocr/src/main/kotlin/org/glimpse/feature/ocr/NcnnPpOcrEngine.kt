package org.glimpse.feature.ocr

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.glimpse.core.model.NormalizedRect
import org.glimpse.core.model.OcrResult
import org.glimpse.core.model.OcrStatus
import org.glimpse.core.model.TextBlock

class NcnnPpOcrEngine(
    private val modelStore: OcrModelStore,
    private val useVulkanProvider: () -> Boolean = { false },
    private val maxSideLenProvider: () -> Int = { 736 },
    private val numThreads: Int = 4,
) : OcrEngine {

    private val mutex = Mutex()
    private var nativeHandle: Long = 0L
    private var initializedVulkan: Boolean = false
    private var initializedSource: OcrModelStore.ModelSource? = null

    override suspend fun status(): OcrStatus = withContext(Dispatchers.IO) {
        if (!NativePpOcrBridge.isNcnnCompiled()) {
            return@withContext OcrStatus.NativeRuntimeMissing
        }
        when (val source = modelStore.resolveSource()) {
            OcrModelStore.ModelSource.CustomFiles,
            OcrModelStore.ModelSource.BundledAssets,
            -> OcrStatus.Ready
            is OcrModelStore.ModelSource.Missing -> OcrStatus.ModelFilesMissing(source.missingFiles)
        }
    }

    override suspend fun recognize(bitmap: Bitmap): OcrResult = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext OcrResult(emptyList(), OcrStatus.Error("Ungültiges Bitmap"), 0L)
        }

        if (!NativePpOcrBridge.isNcnnCompiled()) {
            return@withContext OcrResult(
                blocks = emptyList(),
                status = OcrStatus.NativeRuntimeMissing,
                inferenceTimeMs = 0L,
            )
        }

        val source = modelStore.resolveSource()
        if (source is OcrModelStore.ModelSource.Missing) {
            return@withContext OcrResult(
                blocks = emptyList(),
                status = OcrStatus.ModelFilesMissing(source.missingFiles),
                inferenceTimeMs = 0L,
            )
        }

        val rgbaBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
                ?: return@withContext OcrResult(emptyList(), OcrStatus.Error("Bitmap-Konvertierung fehlgeschlagen"), 0L)
        }

        try {
            val useVulkan = useVulkanProvider()
            val boxes = mutex.withLock {
                if (nativeHandle != 0L && (initializedVulkan != useVulkan || initializedSource != source)) {
                    NativePpOcrBridge.release(nativeHandle)
                    nativeHandle = 0L
                }
                if (nativeHandle == 0L) {
                    nativeHandle = when (source) {
                        OcrModelStore.ModelSource.CustomFiles -> NativePpOcrBridge.init(
                            detParam = modelStore.fileFor(OcrModelStore.DET_PARAM).absolutePath,
                            detBin = modelStore.fileFor(OcrModelStore.DET_BIN).absolutePath,
                            recParam = modelStore.fileFor(OcrModelStore.REC_PARAM).absolutePath,
                            recBin = modelStore.fileFor(OcrModelStore.REC_BIN).absolutePath,
                            keysPath = modelStore.fileFor(OcrModelStore.KEYS_TXT).absolutePath,
                            useVulkan = useVulkan,
                            numThreads = numThreads,
                        )
                        OcrModelStore.ModelSource.BundledAssets -> NativePpOcrBridge.initFromAssets(
                            assetManager = modelStore.assets,
                            assetDir = OcrModelStore.DIR_NAME,
                            useVulkan = useVulkan,
                            numThreads = numThreads,
                        )
                        is OcrModelStore.ModelSource.Missing -> 0L
                    }
                    initializedVulkan = useVulkan
                    initializedSource = source
                }
                if (nativeHandle == 0L) {
                    return@withContext OcrResult(
                        blocks = emptyList(),
                        status = OcrStatus.Error("PP-OCR Modelle konnten nicht geladen werden."),
                        inferenceTimeMs = SystemClock.elapsedRealtime() - startMs,
                    )
                }
                NativePpOcrBridge.recognize(nativeHandle, rgbaBitmap, maxSideLenProvider())
            }

            val blocks = boxes.mapIndexedNotNull { index, box ->
                val text = box.text.trim()
                if (text.isEmpty()) return@mapIndexedNotNull null
                TextBlock(
                    id = "ocr_$index",
                    text = text,
                    bounds = NormalizedRect(box.left, box.top, box.right, box.bottom).clamp(),
                    confidence = box.confidence,
                )
            }

            OcrResult(
                blocks = blocks,
                status = OcrStatus.Ready,
                inferenceTimeMs = SystemClock.elapsedRealtime() - startMs,
            )
        } catch (t: Throwable) {
            OcrResult(
                blocks = emptyList(),
                status = OcrStatus.Error(t.message ?: "OCR-Fehler"),
                inferenceTimeMs = SystemClock.elapsedRealtime() - startMs,
            )
        } finally {
            if (rgbaBitmap !== bitmap && !rgbaBitmap.isRecycled) {
                rgbaBitmap.recycle()
            }
        }
    }

    override fun close() {
        val handle = nativeHandle
        nativeHandle = 0L
        initializedSource = null
        if (handle != 0L) {
            NativePpOcrBridge.release(handle)
        }
    }

    suspend fun resetEngine() {
        mutex.withLock {
            close()
        }
    }
}
