package org.glimpse.feature.searchupload

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.glimpse.core.model.ImageUploadProviderConfig
import org.glimpse.feature.search.ReverseImageUploader
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class HttpReverseImageUploader(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 20_000,
) : ReverseImageUploader {

    override val isAvailable: Boolean = true

    override suspend fun uploadAndGetResultUrl(
        pngBytes: ByteArray,
        config: ImageUploadProviderConfig,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val endpoint = config.endpointUrl.trim()
            require(endpoint.startsWith("https://", ignoreCase = true) || endpoint.startsWith("http://", ignoreCase = true)) {
                "Endpoint URL must start with https:// or http://."
            }
            require(pngBytes.isNotEmpty()) { "Image data is empty." }

            val boundary = "----GlimpseBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val fieldName = config.fileFieldName.trim().ifEmpty { "image" }
            val url = URL(endpoint)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                doInput = true
                useCaches = false
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("User-Agent", "Glimpse/1.0")
                config.extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            try {
                DataOutputStream(connection.outputStream).use { out ->
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$fieldName\"; filename=\"glimpse.png\"\r\n")
                    out.writeBytes("Content-Type: image/png\r\n\r\n")
                    out.write(pngBytes)
                    out.writeBytes("\r\n--$boundary--\r\n")
                    out.flush()
                }

                val code = connection.responseCode
                val location = connection.getHeaderField("Location")
                if (code in 300..399 && !location.isNullOrBlank()) {
                    val resolved = URL(url, location).toString()
                    return@runCatching resolved
                }

                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

                if (code !in 200..299) {
                    throw IllegalStateException("Upload failed (HTTP $code)")
                }

                val jsonUrl = runCatching {
                    JSONObject(body).optString("url").takeIf { it.isNotBlank() }
                }.getOrNull()

                if (jsonUrl != null) {
                    return@runCatching URL(url, jsonUrl).toString()
                }

                throw IllegalStateException(
                    "Response did not contain a redirect URL or JSON 'url' field (HTTP $code).",
                )
            } finally {
                connection.disconnect()
            }
        }
    }
}
