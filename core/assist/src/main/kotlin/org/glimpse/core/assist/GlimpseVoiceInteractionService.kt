package org.glimpse.core.assist

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import java.lang.ref.WeakReference

class GlimpseVoiceInteractionService : VoiceInteractionService() {

    override fun onReady() {
        super.onReady()
        activeInstance = WeakReference(this)
    }

    override fun onShutdown() {
        mainHandler.removeCallbacks(delayedShowRunnable)
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        super.onShutdown()
    }

    override fun onLaunchVoiceAssistFromKeyguard() {
        val shouldBlock = runCatching {
            GlimpseRuntimeRegistry.require().settingsProvider().blockOnLockscreen
        }.getOrDefault(true)
        if (shouldBlock) return
        showGlimpseSession()
    }

    fun showGlimpseSession() {
        showSession(
            Bundle(),
            VoiceInteractionSession.SHOW_WITH_SCREENSHOT or VoiceInteractionSession.SHOW_WITH_ASSIST,
        )
    }

    companion object {
        @Volatile
        private var activeInstance: WeakReference<GlimpseVoiceInteractionService>? = null
        private val mainHandler = Handler(Looper.getMainLooper())
        private val delayedShowRunnable = Runnable {
            requestShowSession()
        }

        fun hasActiveService(): Boolean = activeInstance?.get() != null

        fun requestShowSession(): Boolean {
            val service = activeInstance?.get() ?: return false
            service.showGlimpseSession()
            return true
        }

        fun requestShowSessionDelayed(delayMs: Long): Boolean {
            if (!hasActiveService()) return false
            mainHandler.removeCallbacks(delayedShowRunnable)
            mainHandler.postDelayed(delayedShowRunnable, delayMs)
            return true
        }
    }
}
