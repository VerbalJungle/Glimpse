package org.glimpse.feature.translate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.glimpse.core.model.TranslationProviderInfo
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult
import org.glimpse.translate.IGlimpseTranslationProvider
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AidlTranslationClient(
    private val context: Context,
    private val componentName: ComponentName,
    override val info: TranslationProviderInfo,
    private val timeoutMs: Long = 5_000L,
) : TranslationProvider {

    override suspend fun translate(request: TranslationRequest): Result<TranslationResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                withBoundService { service ->
                    translateSingle(service, request)
                }
            }
        }

    override suspend fun translateBatch(
        requests: List<TranslationRequest>,
    ): List<Result<TranslationResult>> = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext emptyList()
        try {
            withBoundService { service ->
                requests.map { request ->
                    runCatching { translateSingle(service, request) }
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            requests.map { Result.failure(t) }
        }
    }

    override suspend fun translateBatchStreaming(
        requests: List<TranslationRequest>,
        onItemTranslated: suspend (index: Int, result: Result<TranslationResult>) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext
        try {
            withBoundService { service ->
                requests.forEachIndexed { index, request ->
                    currentCoroutineContext().ensureActive()
                    val result = try {
                        Result.success(translateSingle(service, request))
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        Result.failure(t)
                    }
                    onItemTranslated(index, result)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            requests.indices.forEach { index ->
                onItemTranslated(index, Result.failure(t))
            }
        }
    }

    private fun translateSingle(
        service: IGlimpseTranslationProvider,
        request: TranslationRequest,
    ): TranslationResult {
        val providerName = runCatching { service.providerName }.getOrDefault(info.displayName)
        val translated = service.translate(request.text, request.sourceLang, request.targetLang)
            ?: throw IllegalStateException(context.withAppLocale().getString(R.string.translate_error_empty_response))

        return TranslationResult(
            originalText = request.text,
            translatedText = translated,
            detectedSourceLang = if (request.sourceLang == "auto") null else request.sourceLang,
            providerName = providerName,
        )
    }

    private suspend fun <T> withBoundService(block: suspend (IGlimpseTranslationProvider) -> T): T {
        val intent = Intent(ACTION_TRANSLATION_PROVIDER).setComponent(componentName)
        val unbound = AtomicBoolean(false)
        lateinit var connection: ServiceConnection

        fun safeUnbind() {
            if (unbound.compareAndSet(false, true)) {
                runCatching { context.unbindService(connection) }
            }
        }

        val binder = withTimeout(timeoutMs) {
            suspendCancellableCoroutine<IBinder> { cont ->
                connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        if (service == null) {
                            safeUnbind()
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IllegalStateException(context.withAppLocale().getString(R.string.translate_error_null_binder)),
                                )
                            }
                            return
                        }
                        if (cont.isActive) {
                            cont.resume(service)
                        } else {
                            safeUnbind()
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException(context.withAppLocale().getString(R.string.translate_error_disconnected)),
                            )
                        }
                    }

                    override fun onBindingDied(name: ComponentName?) {
                        safeUnbind()
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException(context.withAppLocale().getString(R.string.translate_error_binding_died)),
                            )
                        }
                    }

                    override fun onNullBinding(name: ComponentName?) {
                        safeUnbind()
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException(context.withAppLocale().getString(R.string.translate_error_null_binding)),
                            )
                        }
                    }
                }

                cont.invokeOnCancellation { safeUnbind() }

                val bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    safeUnbind()
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException(
                                context.withAppLocale().getString(
                                    R.string.translate_error_bind_failed,
                                    componentName.flattenToShortString(),
                                ),
                            ),
                        )
                    }
                }
            }
        }

        return try {
            val service = IGlimpseTranslationProvider.Stub.asInterface(binder)
            block(service)
        } finally {
            safeUnbind()
        }
    }

    companion object {
        const val ACTION_TRANSLATION_PROVIDER = "org.glimpse.action.TRANSLATION_PROVIDER"
    }
}
