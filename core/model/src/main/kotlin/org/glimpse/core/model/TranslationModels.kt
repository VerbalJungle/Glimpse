package org.glimpse.core.model

data class TranslationProviderInfo(
    val id: String,
    val displayName: String,
    val packageName: String,
    val isAidl: Boolean,
    val supportsDirectResult: Boolean,
)

data class TranslationRequest(
    val text: String,
    val sourceLang: String = "auto",
    val targetLang: String,
)

data class TranslationResult(
    val originalText: String,
    val translatedText: String,
    val detectedSourceLang: String?,
    val providerName: String,
)
