package org.glimpse.feature.barcode

import android.graphics.Bitmap

data class NativeBarcode(
    val text: String,
    val formatName: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

object NativeBarcodeBridge {
    private val loadResult: Result<Unit> = runCatching {
        System.loadLibrary("glimpse_barcode")
    }

    val isLibraryLoaded: Boolean
        get() = loadResult.isSuccess

    fun scanBitmap(bitmap: Bitmap): Array<NativeBarcode> {
        if (!isLibraryLoaded) return emptyArray()
        return nativeScanBitmap(bitmap)
    }

    private external fun nativeScanBitmap(bitmap: Bitmap): Array<NativeBarcode>
}
