package org.glimpse.core.model

data class BrowserInfo(
    val packageName: String,
    val displayName: String,
    val isDefault: Boolean,
)

data class SearchEnginePreset(
    val id: String,
    val name: String,
    val queryUrlTemplate: String,
) {
    companion object {
        const val CUSTOM_ID = "custom"

        val DEFAULTS: List<SearchEnginePreset> = listOf(
            SearchEnginePreset(
                id = "duckduckgo",
                name = "DuckDuckGo",
                queryUrlTemplate = "https://duckduckgo.com/?q=%s",
            ),
            SearchEnginePreset(
                id = "startpage",
                name = "Startpage",
                queryUrlTemplate = "https://www.startpage.com/sp/search?query=%s",
            ),
            SearchEnginePreset(
                id = "qwant",
                name = "Qwant",
                queryUrlTemplate = "https://www.qwant.com/?q=%s",
            ),
            SearchEnginePreset(
                id = "kagi",
                name = "Kagi",
                queryUrlTemplate = "https://kagi.com/search?q=%s",
            ),
            SearchEnginePreset(
                id = "brave",
                name = "Brave Search",
                queryUrlTemplate = "https://search.brave.com/search?q=%s",
            ),
            SearchEnginePreset(
                id = CUSTOM_ID,
                name = "Eigene / SearXNG",
                queryUrlTemplate = "",
            ),
        )

        fun byId(id: String): SearchEnginePreset =
            DEFAULTS.firstOrNull { it.id == id } ?: DEFAULTS.first()
    }
}

data class BrowserImageSearchProvider(
    val id: String,
    val name: String,
    val searchPageUrl: String,
) {
    companion object {
        const val CUSTOM_ID = "custom"
        const val DEFAULT_ID = "tineye"

        val DEFAULTS: List<BrowserImageSearchProvider> = listOf(
            BrowserImageSearchProvider(
                id = "tineye",
                name = "TinEye",
                searchPageUrl = "https://tineye.com/",
            ),
            BrowserImageSearchProvider(
                id = "kagi",
                name = "Kagi",
                searchPageUrl = "https://kagi.com/images",
            ),
            BrowserImageSearchProvider(
                id = "saucenao",
                name = "SauceNAO",
                searchPageUrl = "https://saucenao.com/",
            ),
            BrowserImageSearchProvider(
                id = "yandex",
                name = "Yandex Images",
                searchPageUrl = "https://yandex.com/images/",
            ),
            BrowserImageSearchProvider(
                id = CUSTOM_ID,
                name = "Eigene URL",
                searchPageUrl = "",
            ),
        )

        fun byId(id: String): BrowserImageSearchProvider =
            DEFAULTS.firstOrNull { it.id == id } ?: DEFAULTS.first()
    }
}

data class ImageUploadProviderConfig(
    val id: String,
    val name: String,
    val endpointUrl: String,
    val fileFieldName: String,
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    companion object {
        const val CUSTOM_ID = "custom"

        val DEFAULTS: List<ImageUploadProviderConfig> = listOf(
            ImageUploadProviderConfig(
                id = "tineye",
                name = "TinEye",
                endpointUrl = "https://tineye.com/search",
                fileFieldName = "image",
            ),
            ImageUploadProviderConfig(
                id = "saucenao",
                name = "SauceNAO",
                endpointUrl = "https://saucenao.com/search.php",
                fileFieldName = "file",
            ),
            ImageUploadProviderConfig(
                id = CUSTOM_ID,
                name = "Eigener Endpunkt",
                endpointUrl = "",
                fileFieldName = "image",
            ),
        )

        fun byId(id: String): ImageUploadProviderConfig =
            DEFAULTS.firstOrNull { it.id == id } ?: DEFAULTS.first()
    }
}
