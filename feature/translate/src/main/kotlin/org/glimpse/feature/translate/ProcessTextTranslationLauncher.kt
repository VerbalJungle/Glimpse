package org.glimpse.feature.translate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.glimpse.core.model.TranslationProviderInfo
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult

class ProcessTextTranslationLauncher(
    private val context: Context,
    private val componentName: ComponentName,
    private val action: String,
    override val info: TranslationProviderInfo,
) : TranslationProvider {

    override suspend fun translate(request: TranslationRequest): Result<TranslationResult> =
        runCatching {
            val intent = Intent(action).apply {
                component = componentName
                type = "text/plain"
                when (action) {
                    Intent.ACTION_PROCESS_TEXT -> {
                        putExtra(Intent.EXTRA_PROCESS_TEXT, request.text)
                        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                    }
                    else -> {
                        putExtra(Intent.EXTRA_TEXT, request.text)
                    }
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            TranslationResult(
                originalText = request.text,
                translatedText = context.withAppLocale().getString(R.string.translate_handed_off, info.displayName),
                detectedSourceLang = null,
                providerName = info.displayName,
            )
        }
}
