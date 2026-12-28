package org.glimpse.app

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList

data class AppLanguageOption(
    val languageTag: String,
    val nativeLabel: String,
)

object AppLanguageManager {
    /**
     * Supported in-app languages (kept in sync with res/xml/locales_config.xml).
     * Native endonyms ensure users can always recognize their own language.
     */
    val SUPPORTED_LANGUAGES: List<AppLanguageOption> = listOf(
        AppLanguageOption(languageTag = "en", nativeLabel = "English"),
        AppLanguageOption(languageTag = "de", nativeLabel = "Deutsch"),
    )

    fun currentLanguageTag(context: Context): String {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        if (locales == null || locales.isEmpty) return ""
        val lang = locales.get(0)?.language.orEmpty()
        return SUPPORTED_LANGUAGES.firstOrNull { it.languageTag == lang }?.languageTag ?: ""
    }

    fun setLanguageTag(context: Context, languageTag: String) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        manager.applicationLocales = if (languageTag.isBlank()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(languageTag)
        }
    }
}
