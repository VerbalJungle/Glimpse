package org.glimpse.core.model

data class GlimpseSettings(
    val selectedSearchEngineId: String = "duckduckgo",
    val customSearchUrlTemplate: String = "",
    val selectedBrowserPackage: String = "",
    val preferredTranslationProviderId: String = "",
    val targetLanguageCode: String = "de",
    val enableAiAssistant: Boolean = false,
    val selectedAiAppPackage: String = "",
    val aiPromptPrefix: String = "",
    val blockOnLockscreen: Boolean = true,
    val enableBrowserImageSearch: Boolean = false,
    val selectedImageSearchProviderId: String = BrowserImageSearchProvider.DEFAULT_ID,
    val customImageSearchUrl: String = "",
    val saveCropToGalleryForBrowserUpload: Boolean = true,
    val enableReverseImageUpload: Boolean = false,
    val selectedUploadProviderId: String = "tineye",
    val customUploadEndpointUrl: String = "",
    val customUploadFileFieldName: String = "image",
    val ocrUseVulkan: Boolean = false,
    val ocrMaxSideLen: Int = 736,
) {
    fun effectiveSearchUrlTemplate(): String {
        val preset = SearchEnginePreset.byId(selectedSearchEngineId)
        return if (preset.id == SearchEnginePreset.CUSTOM_ID) {
            customSearchUrlTemplate.trim()
        } else {
            preset.queryUrlTemplate
        }
    }

    fun effectiveImageSearchProvider(): BrowserImageSearchProvider {
        val preset = BrowserImageSearchProvider.byId(selectedImageSearchProviderId)
        return if (preset.id == BrowserImageSearchProvider.CUSTOM_ID) {
            preset.copy(searchPageUrl = customImageSearchUrl.trim())
        } else {
            preset
        }
    }

    fun effectiveUploadConfig(): ImageUploadProviderConfig {
        val preset = ImageUploadProviderConfig.byId(selectedUploadProviderId)
        return if (preset.id == ImageUploadProviderConfig.CUSTOM_ID) {
            preset.copy(
                endpointUrl = customUploadEndpointUrl.trim(),
                fileFieldName = customUploadFileFieldName.trim().ifEmpty { "image" },
            )
        } else {
            preset
        }
    }
}
