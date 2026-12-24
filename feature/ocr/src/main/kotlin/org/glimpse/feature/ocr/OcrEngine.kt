package org.glimpse.feature.ocr

import android.graphics.Bitmap
import org.glimpse.core.model.OcrResult
import org.glimpse.core.model.OcrStatus

interface OcrEngine {
    suspend fun status(): OcrStatus
    suspend fun recognize(bitmap: Bitmap): OcrResult
    fun close()
}
