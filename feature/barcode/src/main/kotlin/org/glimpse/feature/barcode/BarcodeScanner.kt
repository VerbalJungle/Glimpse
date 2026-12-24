package org.glimpse.feature.barcode

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.BarcodeClassifier
import org.glimpse.core.model.DefaultBarcodeClassifier
import org.glimpse.core.model.DetectedBarcode
import org.glimpse.core.model.NormalizedRect

interface BarcodeScanner {
    suspend fun scan(bitmap: Bitmap): List<DetectedBarcode>
}

class ZxingCppBarcodeScanner(
    private val classifier: BarcodeClassifier = DefaultBarcodeClassifier,
) : BarcodeScanner {

    override suspend fun scan(bitmap: Bitmap): List<DetectedBarcode> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }

        val scanBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext emptyList()
        }

        try {
            NativeBarcodeBridge.scanBitmap(scanBitmap).mapNotNull { result ->
                val text = result.text.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DetectedBarcode(
                    rawValue = text,
                    formatName = result.formatName,
                    kind = classifier.classify(text),
                    bounds = NormalizedRect(result.left, result.top, result.right, result.bottom).clamp(),
                )
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (scanBitmap !== bitmap && !scanBitmap.isRecycled) {
                scanBitmap.recycle()
            }
        }
    }
}
