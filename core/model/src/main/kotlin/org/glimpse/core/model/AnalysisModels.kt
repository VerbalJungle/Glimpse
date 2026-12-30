package org.glimpse.core.model

data class TextBlock(
    val id: String,
    val text: String,
    val bounds: NormalizedRect,
    val confidence: Float,
)

sealed interface OcrStatus {
    data object Ready : OcrStatus
    data object NativeRuntimeMissing : OcrStatus
    data class ModelFilesMissing(val missingFiles: List<String>) : OcrStatus
    data class Error(val message: String) : OcrStatus
}

data class OcrResult(
    val blocks: List<TextBlock>,
    val status: OcrStatus,
    val inferenceTimeMs: Long,
)

enum class BarcodeKind {
    URL,
    WIFI,
    EMAIL,
    PHONE,
    CONTACT,
    TEXT,
    OTHER,
}

data class DetectedBarcode(
    val rawValue: String,
    val formatName: String,
    val kind: BarcodeKind,
    val bounds: NormalizedRect,
)

data class SelectionRegion(
    val freeformPath: List<NormalizedPoint>,
    val boundingBox: NormalizedRect,
) {
    companion object {
        fun fromPath(path: List<NormalizedPoint>, padding: Float = 0.01f): SelectionRegion {
            val box = NormalizedRect.fromPoints(path).expanded(padding)
            return SelectionRegion(freeformPath = path, boundingBox = box)
        }

        fun fromRect(rect: NormalizedRect): SelectionRegion =
            SelectionRegion(freeformPath = emptyList(), boundingBox = rect.clamp())
    }
}
