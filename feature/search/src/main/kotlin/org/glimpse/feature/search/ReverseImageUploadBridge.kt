package org.glimpse.feature.search

import org.glimpse.core.model.ImageUploadProviderConfig

interface ReverseImageUploader {
    val isAvailable: Boolean
    suspend fun uploadAndGetResultUrl(
        pngBytes: ByteArray,
        config: ImageUploadProviderConfig,
    ): Result<String>
}

object NoOpReverseImageUploader : ReverseImageUploader {
    override val isAvailable: Boolean = false

    override suspend fun uploadAndGetResultUrl(
        pngBytes: ByteArray,
        config: ImageUploadProviderConfig,
    ): Result<String> = Result.failure(
        UnsupportedOperationException("Bild-Upload ist im Offline-Build deaktiviert."),
    )
}
