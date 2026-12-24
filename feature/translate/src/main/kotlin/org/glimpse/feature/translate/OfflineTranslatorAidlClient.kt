package org.glimpse.feature.translate

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import dev.davidv.translator.ErrorType
import dev.davidv.translator.ITranslationCallback
import dev.davidv.translator.ITranslationService
import dev.davidv.translator.TranslationError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.glimpse.core.model.TranslationProviderInfo
import org.glimpse.core.model.TranslationRequest
import org.glimpse.core.model.TranslationResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OfflineTranslatorAidlClient(
    private val context: Context,
    private val componentName: ComponentName,
    override val info: TranslationProviderInfo,
    private val connectTimeoutMs: Long = 5_000L,
    private val requestTimeoutMs: Long = 15_000L,
) : TranslationProvider {

    override suspend fun translate(request: TranslationRequest): Result<TranslationResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                withBoundService { service ->
                    invokeRemote(
                        service = service,
                        request = request,
                        providerName = info.displayName,
                        timeoutMs = requestTimeoutMs,
                    )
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
                    runCatching {
                        invokeRemote(
                            service = service,
                            request = request,
                            providerName = info.displayName,
                            timeoutMs = requestTimeoutMs,
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            requests.map { Result.failure(t) }
        }
    }

    private suspend fun <T> withBoundService(block: suspend (ITranslationService) -> T): T {
        val intent = Intent(ACTION_SERVICE).setComponent(componentName)
        val unbound = AtomicBoolean(false)
        lateinit var connection: ServiceConnection

        fun safeUnbind() {
            if (unbound.compareAndSet(false, true)) {
                runCatching { context.unbindService(connection) }
            }
        }

        val binder = withTimeout(connectTimeoutMs) {
            suspendCancellableCoroutine<IBinder> { cont ->
                connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        if (service == null) {
                            safeUnbind()
                            if (cont.isActive) {
                                cont.resumeWithException(IllegalStateException("Offline Translator lieferte null-Binder"))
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
                            cont.resumeWithException(IllegalStateException("Verbindung zu Offline Translator getrennt"))
                        }
                    }

                    override fun onBindingDied(name: ComponentName?) {
                        safeUnbind()
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("AIDL-Binding zu Offline Translator wurde beendet"))
                        }
                    }

                    override fun onNullBinding(name: ComponentName?) {
                        safeUnbind()
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Offline Translator unterstützt kein Binding"))
                        }
                    }
                }

                cont.invokeOnCancellation { safeUnbind() }

                val bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    safeUnbind()
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException("Konnte Offline Translator nicht binden: ${componentName.flattenToShortString()}"),
                        )
                    }
                }
            }
        }

        return try {
            val service = ITranslationService.Stub.asInterface(binder)
            block(service)
        } finally {
            safeUnbind()
        }
    }

    companion object {
        const val ACTION_SERVICE = "dev.davidv.translator.ITranslationService"
        const val PACKAGE_NAME = "dev.davidv.translator"

        internal fun normalizeLanguageCode(code: String): String {
            val trimmed = code.trim()
            return if (trimmed.isEmpty() || trimmed.equals("auto", ignoreCase = true)) {
                ""
            } else {
                trimmed
            }
        }

        internal fun formatTranslationError(error: TranslationError?): String {
            if (error == null) return "Übersetzungsfehler."
            return when (error.type) {
                ErrorType.COULD_NOT_DETECT_LANGUAGE ->
                    "Ausgangssprache konnte nicht erkannt werden."
                ErrorType.DETECTED_BUT_UNAVAILABLE ->
                    "Erkannte Sprache (${error.language ?: "?"}) ist im Übersetzer nicht installiert."
                ErrorType.UNEXPECTED ->
                    error.message?.takeIf { it.isNotBlank() } ?: "Übersetzungsfehler."
                else ->
                    error.message?.takeIf { it.isNotBlank() } ?: "Übersetzungsfehler."
            }
        }

        internal suspend fun invokeRemote(
            service: ITranslationService,
            request: TranslationRequest,
            providerName: String,
            timeoutMs: Long = 15_000L,
        ): TranslationResult {
            val fromLang = normalizeLanguageCode(request.sourceLang)
            val toLang = normalizeLanguageCode(request.targetLang)

            val translated = withTimeout(timeoutMs) {
                suspendCancellableCoroutine<String> { cont ->
                    val callback = object : ITranslationCallback.Stub() {
                        override fun onTranslationResult(translatedText: String?) {
                            if (!cont.isActive) return
                            if (translatedText == null) {
                                cont.resumeWithException(IllegalStateException("Leere Antwort vom Übersetzungsdienst."))
                            } else {
                                cont.resume(translatedText)
                            }
                        }

                        override fun onTranslationError(error: TranslationError?) {
                            if (!cont.isActive) return
                            cont.resumeWithException(IllegalStateException(formatTranslationError(error)))
                        }
                    }

                    try {
                        service.translate(request.text, fromLang, toLang, callback)
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }
            }

            return TranslationResult(
                originalText = request.text,
                translatedText = translated,
                detectedSourceLang = fromLang.ifEmpty { null },
                providerName = providerName,
            )
        }
    }
}
