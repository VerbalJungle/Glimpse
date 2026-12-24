package org.glimpse.core.assist

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Minimal RecognitionService required by AOSP/GrapheneOS when registering a VoiceInteractionService.
 * Requests NO RECORD_AUDIO permission and performs no audio recording.
 */
class NoOpRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) = Unit
}
