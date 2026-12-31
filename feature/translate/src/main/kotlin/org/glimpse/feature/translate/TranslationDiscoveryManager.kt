package org.glimpse.feature.translate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.glimpse.core.model.TranslationProviderInfo

class TranslationDiscoveryManager(private val context: Context) {

    fun discoverProviders(): List<TranslationProviderInfo> {
        val pm = context.packageManager
        val discovered = mutableListOf<TranslationProviderInfo>()
        val seenIds = mutableSetOf<String>()

        // 1. Offline Translator (dev.davidv.translator) native AIDL service
        val davidvIntent = Intent(OfflineTranslatorAidlClient.ACTION_SERVICE)
        val davidvServices = pm.queryIntentServices(
            davidvIntent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
        for (ri in davidvServices) {
            val si = ri.serviceInfo ?: continue
            val component = ComponentName(si.packageName, si.name)
            val id = "$PREFIX_DAVIDV_AIDL${component.flattenToShortString()}"
            if (seenIds.add(id)) {
                discovered.add(
                    TranslationProviderInfo(
                        id = id,
                        displayName = ri.loadLabel(pm).toString().ifBlank { si.packageName },
                        packageName = si.packageName,
                        isAidl = true,
                        supportsDirectResult = true,
                    ),
                )
            }
        }

        // 2. Glimpse AIDL providers (inline translation without opening another app)
        val aidlIntent = Intent(AidlTranslationClient.ACTION_TRANSLATION_PROVIDER)
        val aidlServices = pm.queryIntentServices(
            aidlIntent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
        for (ri in aidlServices) {
            val si = ri.serviceInfo ?: continue
            val component = ComponentName(si.packageName, si.name)
            val id = "$PREFIX_GLIMPSE_AIDL${component.flattenToShortString()}"
            if (seenIds.add(id)) {
                discovered.add(
                    TranslationProviderInfo(
                        id = id,
                        displayName = ri.loadLabel(pm).toString().ifBlank { si.packageName },
                        packageName = si.packageName,
                        isAidl = true,
                        supportsDirectResult = true,
                    ),
                )
            }
        }

        // 3. Installed apps supporting ACTION_TRANSLATE
        val translateIntent = Intent(Intent.ACTION_TRANSLATE).setType("text/plain")
        val translateActivities = pm.queryIntentActivities(
            translateIntent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
        for (ri in translateActivities) {
            val ai = ri.activityInfo ?: continue
            val component = ComponentName(ai.packageName, ai.name)
            val id = "$PREFIX_TRANSLATE${component.flattenToShortString()}"
            if (seenIds.add(id)) {
                discovered.add(
                    TranslationProviderInfo(
                        id = id,
                        displayName = ri.loadLabel(pm).toString().ifBlank { ai.packageName },
                        packageName = ai.packageName,
                        isAidl = false,
                        supportsDirectResult = false,
                    ),
                )
            }
        }

        // 4. Installed apps supporting ACTION_PROCESS_TEXT (text/plain)
        val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val processTextActivities = pm.queryIntentActivities(
            processTextIntent,
            PackageManager.ResolveInfoFlags.of(0L),
        )
        for (ri in processTextActivities) {
            val ai = ri.activityInfo ?: continue
            val component = ComponentName(ai.packageName, ai.name)
            val id = "$PREFIX_PROCESS_TEXT${component.flattenToShortString()}"
            if (seenIds.add(id)) {
                discovered.add(
                    TranslationProviderInfo(
                        id = id,
                        displayName = ri.loadLabel(pm).toString().ifBlank { ai.packageName },
                        packageName = ai.packageName,
                        isAidl = false,
                        supportsDirectResult = false,
                    ),
                )
            }
        }

        return discovered.sortedWith(
            compareByDescending<TranslationProviderInfo> { it.isAidl }
                .thenByDescending { it.packageName == OfflineTranslatorAidlClient.PACKAGE_NAME }
                .thenBy { it.displayName.lowercase() },
        )
    }

    fun resolveProvider(preferredId: String): TranslationProvider? {
        val all = discoverProviders()
        val selected = all.firstOrNull { it.id == preferredId }
            ?: all.firstOrNull { it.isAidl && it.packageName == OfflineTranslatorAidlClient.PACKAGE_NAME }
            ?: all.firstOrNull { it.isAidl }
            ?: all.firstOrNull { it.packageName == OfflineTranslatorAidlClient.PACKAGE_NAME }
            ?: all.firstOrNull()
            ?: return null

        return createClient(selected)
    }

    fun resolveInlineProvider(preferredId: String): TranslationProvider? {
        val inlineProviders = discoverProviders().filter { it.supportsDirectResult }
        val selected = inlineProviders.firstOrNull { it.id == preferredId }
            ?: inlineProviders.firstOrNull { it.isAidl && it.packageName == OfflineTranslatorAidlClient.PACKAGE_NAME }
            ?: inlineProviders.firstOrNull { it.isAidl }
            ?: inlineProviders.firstOrNull()
            ?: return null

        return createClient(selected)
    }

    fun createClient(info: TranslationProviderInfo): TranslationProvider? {
        return when {
            info.id.startsWith(PREFIX_DAVIDV_AIDL) -> {
                val component = ComponentName.unflattenFromString(info.id.removePrefix(PREFIX_DAVIDV_AIDL))
                    ?: return null
                OfflineTranslatorAidlClient(context, component, info)
            }
            info.id.startsWith(PREFIX_GLIMPSE_AIDL) -> {
                val component = ComponentName.unflattenFromString(info.id.removePrefix(PREFIX_GLIMPSE_AIDL))
                    ?: return null
                AidlTranslationClient(context, component, info)
            }
            info.id.startsWith(PREFIX_TRANSLATE) -> {
                val component = ComponentName.unflattenFromString(info.id.removePrefix(PREFIX_TRANSLATE))
                    ?: return null
                ProcessTextTranslationLauncher(context, component, Intent.ACTION_TRANSLATE, info)
            }
            info.id.startsWith(PREFIX_PROCESS_TEXT) -> {
                val component = ComponentName.unflattenFromString(info.id.removePrefix(PREFIX_PROCESS_TEXT))
                    ?: return null
                ProcessTextTranslationLauncher(context, component, Intent.ACTION_PROCESS_TEXT, info)
            }
            else -> null
        }
    }

    companion object {
        const val OFFLINE_TRANSLATOR_PACKAGE = OfflineTranslatorAidlClient.PACKAGE_NAME
        private const val PREFIX_DAVIDV_AIDL = "davidv_aidl:"
        private const val PREFIX_GLIMPSE_AIDL = "aidl:"
        private const val PREFIX_TRANSLATE = "translate:"
        private const val PREFIX_PROCESS_TEXT = "process_text:"
    }
}
