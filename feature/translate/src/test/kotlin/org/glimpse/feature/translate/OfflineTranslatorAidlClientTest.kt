package org.glimpse.feature.translate

import dev.davidv.translator.ErrorType
import dev.davidv.translator.TranslationError
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineTranslatorAidlClientTest {

    @Test
    fun normalizeLanguageCode_mapsAutoAndBlankToEmptyString() {
        assertEquals("", OfflineTranslatorAidlClient.normalizeLanguageCode("auto"))
        assertEquals("", OfflineTranslatorAidlClient.normalizeLanguageCode("AUTO"))
        assertEquals("", OfflineTranslatorAidlClient.normalizeLanguageCode("   "))
        assertEquals("", OfflineTranslatorAidlClient.normalizeLanguageCode(""))
        assertEquals("de", OfflineTranslatorAidlClient.normalizeLanguageCode("de"))
        assertEquals("en", OfflineTranslatorAidlClient.normalizeLanguageCode(" en "))
    }

    @Test
    fun formatTranslationError_mapsAllErrorTypes() {
        val undetected = TranslationError().apply {
            type = ErrorType.COULD_NOT_DETECT_LANGUAGE
        }
        assertEquals(
            "Source language could not be detected.",
            OfflineTranslatorAidlClient.formatTranslationError(undetected),
        )

        val unavailable = TranslationError().apply {
            type = ErrorType.DETECTED_BUT_UNAVAILABLE
            language = "Japanese"
        }
        assertEquals(
            "Detected language (Japanese) is not installed in the translator.",
            OfflineTranslatorAidlClient.formatTranslationError(unavailable),
        )

        val unexpectedWithMessage = TranslationError().apply {
            type = ErrorType.UNEXPECTED
            message = "Model missing"
        }
        assertEquals(
            "Model missing",
            OfflineTranslatorAidlClient.formatTranslationError(unexpectedWithMessage),
        )

        val unexpectedBlank = TranslationError().apply {
            type = ErrorType.UNEXPECTED
            message = "   "
        }
        assertEquals(
            "Translation error.",
            OfflineTranslatorAidlClient.formatTranslationError(unexpectedBlank),
        )

        assertEquals(
            "Translation error.",
            OfflineTranslatorAidlClient.formatTranslationError(null),
        )
    }
}
