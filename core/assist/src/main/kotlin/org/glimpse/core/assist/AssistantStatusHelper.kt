package org.glimpse.core.assist

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.voice.VoiceInteractionService

object AssistantStatusHelper {
    private const val ASSIST_SCREENSHOT_ENABLED_SETTING = "assist_screenshot_enabled"

    fun isDefaultAssistant(context: Context): Boolean {
        val component = ComponentName(context, GlimpseVoiceInteractionService::class.java)
        return runCatching {
            VoiceInteractionService.isActiveService(context, component)
        }.getOrDefault(false)
    }

    fun isAssistScreenshotEnabled(context: Context): Boolean = runCatching {
        Settings.Secure.getInt(context.contentResolver, ASSIST_SCREENSHOT_ENABLED_SETTING, 1) != 0
    }.getOrDefault(true)

    fun assistantSettingsIntent(): Intent =
        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
