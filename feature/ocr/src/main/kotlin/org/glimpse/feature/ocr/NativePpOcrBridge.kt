package org.glimpse.feature.ocr

import android.content.res.AssetManager
import android.graphics.Bitmap

data class NativeTextBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
)

object NativePpOcrBridge {
    private val loadResult: Result<Unit> = runCatching {
        System.loadLibrary("glimpse_ocr")
    }

    val isLibraryLoaded: Boolean
        get() = loadResult.isSuccess

    fun isNcnnCompiled(): Boolean =
        if (isLibraryLoaded) nativeIsNcnnCompiled() else false

    fun init(
        detParam: String,
        detBin: String,
        recParam: String,
        recBin: String,
        keysPath: String,
        useVulkan: Boolean,
        numThreads: Int,
    ): Long {
        if (!isLibraryLoaded) return 0L
        return nativeInit(detParam, detBin, recParam, recBin, keysPath, useVulkan, numThreads)
    }

    fun initFromAssets(
        assetManager: AssetManager,
        assetDir: String,
        useVulkan: Boolean,
        numThreads: Int,
    ): Long {
        if (!isLibraryLoaded) return 0L
        return nativeInitFromAssets(assetManager, assetDir, useVulkan, numThreads)
    }

    fun recognize(handle: Long, bitmap: Bitmap, maxSideLen: Int): Array<NativeTextBox> {
        if (!isLibraryLoaded || handle == 0L) return emptyArray()
        return nativeRecognize(handle, bitmap, maxSideLen)
    }

    fun release(handle: Long) {
        if (isLibraryLoaded && handle != 0L) {
            nativeRelease(handle)
        }
    }

    private external fun nativeIsNcnnCompiled(): Boolean

    private external fun nativeInit(
        detParam: String,
        detBin: String,
        recParam: String,
        recBin: String,
        keysPath: String,
        useVulkan: Boolean,
        numThreads: Int,
    ): Long

    private external fun nativeInitFromAssets(
        assetManager: AssetManager,
        assetDir: String,
        useVulkan: Boolean,
        numThreads: Int,
    ): Long

    private external fun nativeRecognize(
        handle: Long,
        bitmap: Bitmap,
        maxSideLen: Int,
    ): Array<NativeTextBox>

    private external fun nativeRelease(handle: Long)
}
