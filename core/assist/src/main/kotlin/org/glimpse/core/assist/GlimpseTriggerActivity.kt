package org.glimpse.core.assist

import android.app.Activity
import android.os.Bundle

/**
 * Translucent trampoline activity that collapses the Quick Settings shade, schedules the
 * VoiceInteractionService screenshot request inside the service, and finishes immediately
 * so the trampoline window is gone before Android captures the underlying app.
 */
class GlimpseTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scheduled = GlimpseVoiceInteractionService.requestShowSessionDelayed(COLLAPSE_DELAY_MS)
        if (!scheduled) {
            GlimpseRuntimeRegistry.openSettings(this)
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val COLLAPSE_DELAY_MS = 350L
    }
}
