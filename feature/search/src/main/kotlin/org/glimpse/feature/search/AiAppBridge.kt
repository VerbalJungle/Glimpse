package org.glimpse.feature.search

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import org.glimpse.core.model.AiAppInfo
import org.glimpse.core.model.AiPayloadFormatter
import org.glimpse.core.model.NormalizedRect

class AiAppDiscoveryManager(private val context: Context) {

    fun discoverAiApps(): List<AiAppInfo> {
        val pm = context.packageManager
        val textPackages = querySendPackages(pm, "text/plain")
        val imagePackages = querySendPackages(pm, "image/*")
        val allPackages = LinkedHashSet<String>().apply {
            addAll(textPackages)
            addAll(imagePackages)
        }

        // Also check known BYOK AI apps that may only declare ACTION_PROCESS_TEXT.
        for (knownPkg in KNOWN_AI_PACKAGES) {
            if (knownPkg == context.packageName || allPackages.contains(knownPkg)) continue
            val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                setPackage(knownPkg)
            }
            val matches = runCatching {
                pm.queryIntentActivities(
                    processTextIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            }.getOrDefault(emptyList())
            if (matches.isNotEmpty()) {
                allPackages.add(knownPkg)
                continue
            }
            val installed = runCatching {
                pm.getApplicationInfo(knownPkg, PackageManager.ApplicationInfoFlags.of(0L))
            }.getOrNull() != null
            if (installed) {
                allPackages.add(knownPkg)
            }
        }

        val apps = ArrayList<AiAppInfo>(allPackages.size)
        for (pkg in allPackages) {
            val label = resolveLabel(pm, pkg)
            val isKnown = KNOWN_AI_PACKAGES.contains(pkg) ||
                matchesAiKeyword(pkg) ||
                matchesAiKeyword(label)
            apps.add(
                AiAppInfo(
                    packageName = pkg,
                    displayName = label,
                    supportsText = textPackages.contains(pkg) || KNOWN_AI_PACKAGES.contains(pkg),
                    supportsImage = imagePackages.contains(pkg),
                    isKnownAiApp = isKnown,
                ),
            )
        }

        return apps.sortedWith(
            compareByDescending<AiAppInfo> { it.isKnownAiApp }
                .thenBy { it.displayName.lowercase() },
        )
    }

    private fun querySendPackages(pm: PackageManager, mimeType: String): Set<String> {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
        }
        val matches = runCatching {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        }.getOrDefault(emptyList())

        val result = LinkedHashSet<String>()
        for (ri in matches) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == "android" || pkg == context.packageName) continue
            result.add(pkg)
        }
        return result
    }

    private fun resolveLabel(pm: PackageManager, packageName: String): String {
        val appLabel = runCatching {
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            pm.getApplicationLabel(appInfo).toString()
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return appLabel ?: packageName
    }

    private fun matchesAiKeyword(value: String): Boolean {
        val lower = value.lowercase()
        return KNOWN_AI_KEYWORDS.any { lower.contains(it) }
    }

    companion object {
        private val KNOWN_AI_PACKAGES = setOf(
            "com.newoether.agora",
            "me.rerere.rikkahub",
            "com.pocketpalai",
            "com.pocketpal",
            "com.danemadsen.maid",
            "io.github.valibek.chatterui",
            "com.chatterui",
            "org.teslasoft.assistant",
            "com.openai.chatgpt",
            "com.anthropic.claude",
            "ai.perplexity.app.android",
            "chat.mistral.lechat",
        )

        private val KNOWN_AI_KEYWORDS = listOf(
            "agora",
            "ollama",
            "rikkahub",
            "pocketpal",
            "chatterui",
            "llm",
            "chatgpt",
            "claude",
            "mistral",
            "perplexity",
        )
    }
}

class AiAppLauncher(
    private val context: Context,
    private val imageShareLauncher: ImageShareLauncher,
) {

    fun sendText(
        text: String,
        promptPrefix: String,
        targetPackage: String,
        chooserTitle: String,
    ): Result<Unit> = runCatching {
        val payload = AiPayloadFormatter.formatText(promptPrefix, text)
        require(payload.isNotEmpty()) { "Empty text payload" }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, payload)
        }

        val pkg = targetPackage.trim()
        if (pkg.isEmpty()) {
            launchChooser(sendIntent, chooserTitle)
            return@runCatching
        }

        try {
            val direct = Intent(sendIntent).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(direct)
        } catch (_: ActivityNotFoundException) {
            try {
                val processText = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_PROCESS_TEXT, payload)
                    putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(processText)
            } catch (_: ActivityNotFoundException) {
                launchChooser(sendIntent, chooserTitle)
            }
        }
    }

    suspend fun sendCrop(
        bitmap: Bitmap,
        rect: NormalizedRect?,
        extractedText: String,
        promptPrefix: String,
        targetPackage: String,
        chooserTitle: String,
    ): Result<Unit> = runCatching {
        val uri = imageShareLauncher.writeCropToCacheUri(bitmap, rect)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val cleanedPrefix = promptPrefix.trim()
            if (cleanedPrefix.isNotEmpty()) {
                putExtra(Intent.EXTRA_TEXT, cleanedPrefix)
            }
        }

        val pkg = targetPackage.trim()
        if (pkg.isEmpty()) {
            launchChooser(sendIntent, chooserTitle)
            return@runCatching
        }

        runCatching {
            context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        try {
            val direct = Intent(sendIntent).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(direct)
        } catch (err: ActivityNotFoundException) {
            if (extractedText.isNotBlank()) {
                sendText(
                    text = extractedText,
                    promptPrefix = promptPrefix,
                    targetPackage = pkg,
                    chooserTitle = chooserTitle,
                ).getOrThrow()
            } else {
                throw err
            }
        }
    }

    private fun launchChooser(baseIntent: Intent, chooserTitle: String) {
        val chooser = Intent.createChooser(baseIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
