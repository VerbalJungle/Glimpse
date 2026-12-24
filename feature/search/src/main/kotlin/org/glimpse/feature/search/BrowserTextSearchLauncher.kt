package org.glimpse.feature.search

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.glimpse.core.model.DefaultSearchUrlBuilder
import org.glimpse.core.model.SearchUrlBuilder

class BrowserTextSearchLauncher(
    private val context: Context,
    private val urlBuilder: SearchUrlBuilder = DefaultSearchUrlBuilder,
) {
    fun openUrl(url: String, browserPackage: String = ""): Result<Unit> = runCatching {
        val uri = Uri.parse(url)
        val pkg = browserPackage.trim()
        if (pkg.isNotEmpty()) {
            val targeted = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(targeted)
                return@runCatching
            } catch (_: ActivityNotFoundException) {
                // Selected browser is no longer installed; fall back to system default handler.
            }
        }
        val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }

    fun search(urlTemplate: String, query: String, browserPackage: String = ""): Result<Unit> = runCatching {
        val url = urlBuilder.build(urlTemplate, query)
        openUrl(url, browserPackage).getOrThrow()
    }
}
