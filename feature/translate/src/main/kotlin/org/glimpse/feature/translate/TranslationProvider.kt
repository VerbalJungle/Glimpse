package org.glimpse.feature.translate

import org.glimpse.core.model.TranslationProviderInfo
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult

interface TranslationProvider {
    val info: TranslationProviderInfo
    suspend fun translate(request: TranslationRequest): Result<TranslationResult>

    suspend fun translateBatch(requests: List<TranslationRequest>): List<Result<TranslationResult>> =
        requests.map { translate(it) }
}
