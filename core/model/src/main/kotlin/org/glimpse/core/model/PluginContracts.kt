package org.glimpse.core.model

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

interface BarcodeClassifier {
    fun classify(rawValue: String): BarcodeKind
}

interface SearchUrlBuilder {
    fun build(template: String, query: String): String
}

object DefaultBarcodeClassifier : BarcodeClassifier {
    override fun classify(rawValue: String): BarcodeKind = classifyBarcode(rawValue)
}

object DefaultSearchUrlBuilder : SearchUrlBuilder {
    override fun build(template: String, query: String): String = buildSearchUrl(template, query)
}

fun classifyBarcode(raw: String): BarcodeKind {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return BarcodeKind.OTHER
    val lower = trimmed.lowercase()
    return when {
        lower.startsWith("http://") || lower.startsWith("https://") -> BarcodeKind.URL
        lower.startsWith("wifi:") -> BarcodeKind.WIFI
        lower.startsWith("mailto:") || lower.startsWith("matmsg:") -> BarcodeKind.EMAIL
        lower.startsWith("tel:") -> BarcodeKind.PHONE
        lower.startsWith("begin:vcard") || lower.startsWith("mecard:") -> BarcodeKind.CONTACT
        else -> BarcodeKind.TEXT
    }
}

fun buildSearchUrl(template: String, query: String): String {
    val trimmedTemplate = template.trim()
    val trimmedQuery = query.trim()
    require(trimmedTemplate.isNotEmpty()) { "Search URL template must not be empty" }
    require(trimmedTemplate.contains("%s")) { "Search URL template must contain '%s'" }
    require(
        trimmedTemplate.startsWith("https://", ignoreCase = true) ||
            trimmedTemplate.startsWith("http://", ignoreCase = true),
    ) { "Search URL template must start with http:// or https://" }
    val encoded = URLEncoder.encode(trimmedQuery, StandardCharsets.UTF_8.name())
    return trimmedTemplate.replace("%s", encoded)
}
