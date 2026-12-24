package org.glimpse.feature.ocr

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class OcrModelStore(private val context: Context) {

    val assets: AssetManager
        get() = context.assets

    val modelDir: File
        get() = File(context.filesDir, DIR_NAME).also { it.mkdirs() }

    fun fileFor(name: String): File = File(modelDir, name)

    fun missingCustomFiles(): List<String> = REQUIRED_FILES.filter { name ->
        val file = fileFor(name)
        !file.exists() || file.length() == 0L
    }

    fun hasCustomOverride(): Boolean = missingCustomFiles().isEmpty()

    fun missingBundledFiles(): List<String> {
        val entries = runCatching { context.assets.list(DIR_NAME)?.toSet().orEmpty() }
            .getOrDefault(emptySet())
        return REQUIRED_FILES.filter { it !in entries }
    }

    fun hasBundledAssets(): Boolean = missingBundledFiles().isEmpty()

    fun resolveSource(): ModelSource = when {
        hasCustomOverride() -> ModelSource.CustomFiles
        hasBundledAssets() -> ModelSource.BundledAssets
        else -> ModelSource.Missing(missingBundledFiles())
    }

    suspend fun importFromUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val imported = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val resolver = context.contentResolver

        for (uri in uris) {
            val displayName = queryDisplayName(uri) ?: run {
                skipped.add(uri.lastPathSegment ?: uri.toString())
                continue
            }
            val canonicalName = canonicalNameFor(displayName)
            if (canonicalName == null) {
                skipped.add(displayName)
                continue
            }
            val target = fileFor(canonicalName)
            val tmp = File(modelDir, "$canonicalName.tmp")
            try {
                resolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: run {
                    skipped.add(displayName)
                    continue
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                imported.add(canonicalName)
            } catch (_: Throwable) {
                tmp.delete()
                skipped.add(displayName)
            }
        }
        ImportResult(imported = imported, skipped = skipped, missing = missingCustomFiles())
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        REQUIRED_FILES.forEach { fileFor(it).delete() }
    }

    private fun canonicalNameFor(displayName: String): String? {
        val normalized = displayName.lowercase()
        return LEGACY_ALIASES[normalized] ?: REQUIRED_FILES.firstOrNull { it.equals(normalized, ignoreCase = true) }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Throwable) {
            uri.lastPathSegment?.substringAfterLast('/')
        }
    }

    sealed interface ModelSource {
        data object CustomFiles : ModelSource
        data object BundledAssets : ModelSource
        data class Missing(val missingFiles: List<String>) : ModelSource
    }

    data class ImportResult(
        val imported: List<String>,
        val skipped: List<String>,
        val missing: List<String>,
    )

    companion object {
        const val DIR_NAME = "ocr_models"
        const val DET_PARAM = "det.ncnn.param"
        const val DET_BIN = "det.ncnn.bin"
        const val REC_PARAM = "rec.ncnn.param"
        const val REC_BIN = "rec.ncnn.bin"
        const val KEYS_TXT = "keys.txt"

        val REQUIRED_FILES: List<String> = listOf(
            DET_PARAM,
            DET_BIN,
            REC_PARAM,
            REC_BIN,
            KEYS_TXT,
        )

        private val LEGACY_ALIASES: Map<String, String> = mapOf(
            "det.param" to DET_PARAM,
            "det.bin" to DET_BIN,
            "rec.param" to REC_PARAM,
            "rec.bin" to REC_BIN,
        )
    }
}
