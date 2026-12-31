package org.glimpse.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.glimpse.core.model.GlimpseSettings

class GlimpseSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<GlimpseSettings> = _settings.asStateFlow()

    val current: GlimpseSettings
        get() = _settings.value

    fun update(transform: (GlimpseSettings) -> GlimpseSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
    }

    private fun load(): GlimpseSettings = GlimpseSettings(
        selectedSearchEngineId = prefs.getString(KEY_SEARCH_ENGINE_ID, "duckduckgo") ?: "duckduckgo",
        customSearchUrlTemplate = prefs.getString(KEY_CUSTOM_SEARCH_URL, "") ?: "",
        selectedBrowserPackage = prefs.getString(KEY_SELECTED_BROWSER_PACKAGE, "") ?: "",
        preferredTranslationProviderId = prefs.getString(KEY_TRANSLATION_PROVIDER_ID, "") ?: "",
        targetLanguageCode = prefs.getString(KEY_TARGET_LANG, "de") ?: "de",
        enableAiAssistant = prefs.getBoolean(KEY_ENABLE_AI_ASSISTANT, false),
        selectedAiAppPackage = prefs.getString(KEY_SELECTED_AI_APP_PACKAGE, "") ?: "",
        aiPromptPrefix = prefs.getString(KEY_AI_PROMPT_PREFIX, "") ?: "",
        blockOnLockscreen = prefs.getBoolean(KEY_BLOCK_LOCKSCREEN, true),
        enableBrowserImageSearch = prefs.getBoolean(KEY_ENABLE_BROWSER_IMAGE_SEARCH, false),
        selectedImageSearchProviderId = prefs.getString(KEY_IMAGE_SEARCH_PROVIDER_ID, "tineye") ?: "tineye",
        customImageSearchUrl = prefs.getString(KEY_CUSTOM_IMAGE_SEARCH_URL, "") ?: "",
        saveCropToGalleryForBrowserUpload = prefs.getBoolean(KEY_SAVE_CROP_TO_GALLERY, true),
        enableReverseImageUpload = prefs.getBoolean(KEY_ENABLE_IMAGE_UPLOAD, false),
        selectedUploadProviderId = prefs.getString(KEY_UPLOAD_PROVIDER_ID, "tineye") ?: "tineye",
        customUploadEndpointUrl = prefs.getString(KEY_CUSTOM_UPLOAD_URL, "") ?: "",
        customUploadFileFieldName = prefs.getString(KEY_CUSTOM_UPLOAD_FIELD, "image") ?: "image",
        ocrUseVulkan = prefs.getBoolean(KEY_OCR_USE_VULKAN, false),
        ocrMaxSideLen = prefs.getInt(KEY_OCR_MAX_SIDE_LEN, 736),
    )

    private fun save(s: GlimpseSettings) {
        prefs.edit()
            .putString(KEY_SEARCH_ENGINE_ID, s.selectedSearchEngineId)
            .putString(KEY_CUSTOM_SEARCH_URL, s.customSearchUrlTemplate)
            .putString(KEY_SELECTED_BROWSER_PACKAGE, s.selectedBrowserPackage)
            .putString(KEY_TRANSLATION_PROVIDER_ID, s.preferredTranslationProviderId)
            .putString(KEY_TARGET_LANG, s.targetLanguageCode)
            .putBoolean(KEY_ENABLE_AI_ASSISTANT, s.enableAiAssistant)
            .putString(KEY_SELECTED_AI_APP_PACKAGE, s.selectedAiAppPackage)
            .putString(KEY_AI_PROMPT_PREFIX, s.aiPromptPrefix)
            .putBoolean(KEY_BLOCK_LOCKSCREEN, s.blockOnLockscreen)
            .putBoolean(KEY_ENABLE_BROWSER_IMAGE_SEARCH, s.enableBrowserImageSearch)
            .putString(KEY_IMAGE_SEARCH_PROVIDER_ID, s.selectedImageSearchProviderId)
            .putString(KEY_CUSTOM_IMAGE_SEARCH_URL, s.customImageSearchUrl)
            .putBoolean(KEY_SAVE_CROP_TO_GALLERY, s.saveCropToGalleryForBrowserUpload)
            .putBoolean(KEY_ENABLE_IMAGE_UPLOAD, s.enableReverseImageUpload)
            .putString(KEY_UPLOAD_PROVIDER_ID, s.selectedUploadProviderId)
            .putString(KEY_CUSTOM_UPLOAD_URL, s.customUploadEndpointUrl)
            .putString(KEY_CUSTOM_UPLOAD_FIELD, s.customUploadFileFieldName)
            .putBoolean(KEY_OCR_USE_VULKAN, s.ocrUseVulkan)
            .putInt(KEY_OCR_MAX_SIDE_LEN, s.ocrMaxSideLen)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "glimpse_settings"
        private const val KEY_SEARCH_ENGINE_ID = "search_engine_id"
        private const val KEY_CUSTOM_SEARCH_URL = "custom_search_url"
        private const val KEY_SELECTED_BROWSER_PACKAGE = "selected_browser_package"
        private const val KEY_TRANSLATION_PROVIDER_ID = "translation_provider_id"
        private const val KEY_TARGET_LANG = "target_lang"
        private const val KEY_ENABLE_AI_ASSISTANT = "enable_ai_assistant"
        private const val KEY_SELECTED_AI_APP_PACKAGE = "selected_ai_app_package"
        private const val KEY_AI_PROMPT_PREFIX = "ai_prompt_prefix"
        private const val KEY_BLOCK_LOCKSCREEN = "block_lockscreen"
        private const val KEY_ENABLE_BROWSER_IMAGE_SEARCH = "enable_browser_image_search"
        private const val KEY_IMAGE_SEARCH_PROVIDER_ID = "selected_image_search_provider_id"
        private const val KEY_CUSTOM_IMAGE_SEARCH_URL = "custom_image_search_url"
        private const val KEY_SAVE_CROP_TO_GALLERY = "save_crop_to_gallery"
        private const val KEY_ENABLE_IMAGE_UPLOAD = "enable_image_upload"
        private const val KEY_UPLOAD_PROVIDER_ID = "upload_provider_id"
        private const val KEY_CUSTOM_UPLOAD_URL = "custom_upload_url"
        private const val KEY_CUSTOM_UPLOAD_FIELD = "custom_upload_field"
        private const val KEY_OCR_USE_VULKAN = "ocr_use_vulkan"
        private const val KEY_OCR_MAX_SIDE_LEN = "ocr_max_side_len"
    }
}
