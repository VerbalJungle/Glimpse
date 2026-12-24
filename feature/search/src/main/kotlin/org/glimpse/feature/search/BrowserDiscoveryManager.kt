package org.glimpse.feature.search

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import org.glimpse.core.model.BrowserInfo

class BrowserDiscoveryManager(private val context: Context) {

    private fun probeIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(PROBE_URL))
            .addCategory(Intent.CATEGORY_BROWSABLE)

    fun resolveDefaultBrowserPackage(): String? {
        val pm = context.packageManager
        val resolved = runCatching {
            pm.resolveActivity(
                probeIntent(),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        }.getOrNull() ?: return null

        val pkg = resolved.activityInfo?.packageName ?: return null
        if (pkg == "android" || pkg == context.packageName) return null
        return pkg
    }

    fun discoverBrowsers(): List<BrowserInfo> {
        val pm = context.packageManager
        val defaultPkg = resolveDefaultBrowserPackage()
        val seen = mutableSetOf<String>()
        val browsers = mutableListOf<BrowserInfo>()

        val matches = runCatching {
            pm.queryIntentActivities(
                probeIntent(),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        }.getOrDefault(emptyList())

        for (ri in matches) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName
            if (pkg == "android" || pkg == context.packageName) continue
            if (!seen.add(pkg)) continue

            val appLabel = runCatching {
                ai.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
            }.getOrNull()?.takeIf { it.isNotBlank() }
            val label = appLabel ?: ri.loadLabel(pm).toString().ifBlank { pkg }

            browsers.add(
                BrowserInfo(
                    packageName = pkg,
                    displayName = label,
                    isDefault = (pkg == defaultPkg),
                ),
            )
        }

        return browsers.sortedWith(
            compareByDescending<BrowserInfo> { it.isDefault }
                .thenBy { it.displayName.lowercase() },
        )
    }

    companion object {
        // RFC 2606 reserved TLD ensures only true web browsers match (no app deep links).
        private const val PROBE_URL = "https://example.invalid"
    }
}
