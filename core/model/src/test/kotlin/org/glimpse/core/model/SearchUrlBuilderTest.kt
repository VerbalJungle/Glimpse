package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchUrlBuilderTest {

    @Test
    fun buildsEncodedUrl() {
        val url = buildSearchUrl("https://duckduckgo.com/?q=%s", "GrapheneOS Pixel 9")
        assertEquals("https://duckduckgo.com/?q=GrapheneOS+Pixel+9", url)
    }

    @Test
    fun encodesSpecialCharacters() {
        val url = buildSearchUrl("https://search.example/?q=%s", "a&b=c+d")
        assertEquals("https://search.example/?q=a%26b%3Dc%2Bd", url)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingPlaceholder() {
        buildSearchUrl("https://duckduckgo.com/?q=", "test")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonHttpScheme() {
        buildSearchUrl("javascript:%s", "alert(1)")
    }

    @Test
    fun defaultsExcludeGoogleAndBing() {
        val names = SearchEnginePreset.DEFAULTS.map { it.name.lowercase() }
        val urls = SearchEnginePreset.DEFAULTS.map { it.queryUrlTemplate.lowercase() }
        assert(names.none { it.contains("google") || it.contains("bing") })
        assert(urls.none { it.contains("google.") || it.contains("bing.") })
    }

    @Test
    fun browserImageSearchDefaultsToTinEyeAndExcludesGoogleAndBing() {
        assertEquals("tineye", BrowserImageSearchProvider.DEFAULTS.first().id)
        assertEquals("tineye", BrowserImageSearchProvider.DEFAULT_ID)
        val names = BrowserImageSearchProvider.DEFAULTS.map { it.name.lowercase() }
        val urls = BrowserImageSearchProvider.DEFAULTS.map { it.searchPageUrl.lowercase() }
        assert(names.none { it.contains("google") || it.contains("bing") })
        assert(urls.none { it.contains("google.") || it.contains("bing.") })
    }
}
