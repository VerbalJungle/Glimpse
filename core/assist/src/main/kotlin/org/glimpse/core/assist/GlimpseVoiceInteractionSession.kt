package org.glimpse.core.assist

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import org.glimpse.feature.overlay.GlimpseOverlayController
import org.glimpse.feature.overlay.GlimpseOverlayScreen

class GlimpseVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private var composeHost: SessionComposeHost? = null
    private var controller: GlimpseOverlayController? = null
    private var rootContainer: FrameLayout? = null
    private var currentBitmap: Bitmap? = null
    private var blockedOnLockscreen: Boolean = false
    private var blockedBySystemSetting: Boolean = false

    override fun onCreateContentView(): View {
        val host = SessionComposeHost().also { composeHost = it }
        val ctrl = GlimpseRuntimeRegistry.createOverlayController(
            context = context,
            onDismiss = { hide() },
            onOpenSettings = {
                hide()
                GlimpseRuntimeRegistry.openSettings(context)
            },
            onOpenAssistantSettings = {
                hide()
                context.startActivity(AssistantStatusHelper.assistantSettingsIntent())
            },
        ).also { controller = it }

        val container = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)
        }

        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    GlimpseOverlayScreen(controller = ctrl)
                }
            }
        }

        host.attachTo(container)
        host.attachTo(composeView)
        container.addView(composeView)
        rootContainer = container
        return container
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        window?.window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
            )
        }

        // Clear previous crop cache & temporary gallery crop at start of a new capture so a
        // browser/share target handed a URI during the previous session can still finish reading it.
        val deps = GlimpseRuntimeRegistry.require()
        deps.imageShareLauncher.clearSharedCropCache()
        deps.imageSearchLauncher.clearTemporaryGalleryCrop()
        controller?.setWaitingForCapture()
        composeHost?.onStart()

        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val isKeyguardLocked = keyguard?.isKeyguardLocked == true
        val shouldBlockLockscreen = GlimpseRuntimeRegistry.require().settingsProvider().blockOnLockscreen
        val disabledContext = userDisabledShowContext
        val settingEnabled = AssistantStatusHelper.isAssistScreenshotEnabled(context)

        Log.d(
            TAG,
            "onShow flags=$showFlags userDisabledContext=$disabledContext assistScreenshotEnabled=$settingEnabled keyguardLocked=$isKeyguardLocked",
        )

        blockedOnLockscreen = shouldBlockLockscreen && isKeyguardLocked
        blockedBySystemSetting = !settingEnabled || (disabledContext and SHOW_WITH_SCREENSHOT) != 0

        if (blockedOnLockscreen) {
            controller?.setBlocked(
                title = context.getString(R.string.assist_lockscreen_title),
                message = context.getString(R.string.assist_lockscreen_message),
            )
            return
        }

        if (blockedBySystemSetting) {
            showScreenshotSettingDisabled()
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        val disabledContext = userDisabledShowContext
        val settingEnabled = AssistantStatusHelper.isAssistScreenshotEnabled(context)
        Log.d(
            TAG,
            "onHandleScreenshot bitmap=${screenshot?.width}x${screenshot?.height} config=${screenshot?.config} userDisabledContext=$disabledContext assistScreenshotEnabled=$settingEnabled",
        )

        if (blockedOnLockscreen || blockedBySystemSetting) {
            screenshot?.recycle()
            return
        }

        if (!settingEnabled || (disabledContext and SHOW_WITH_SCREENSHOT) != 0) {
            screenshot?.recycle()
            blockedBySystemSetting = true
            showScreenshotSettingDisabled()
            return
        }

        if (screenshot == null) {
            controller?.setBlocked(
                title = context.getString(R.string.assist_screen_protected_title),
                message = context.getString(R.string.assist_screen_protected_message),
            )
            return
        }

        // Convert hardware bitmaps to software ARGB_8888 so native OCR & zxing-cpp can read pixels.
        val softwareBitmap = if (screenshot.config == Bitmap.Config.HARDWARE) {
            screenshot.copy(Bitmap.Config.ARGB_8888, false).also {
                screenshot.recycle()
            }
        } else {
            screenshot
        }

        if (softwareBitmap == null) {
            controller?.setBlocked(
                title = context.getString(R.string.assist_screenshot_error_title),
                message = context.getString(R.string.assist_screenshot_error_message),
            )
            return
        }

        currentBitmap?.takeIf { !it.isRecycled && it !== softwareBitmap }?.recycle()
        currentBitmap = softwareBitmap
        controller?.startWithBitmap(softwareBitmap)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = rootContainer ?: return
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        outInsets.contentInsets.set(0, 0, 0, 0)
        outInsets.touchableRegion.set(0, 0, view.width, view.height)
    }

    override fun onHide() {
        composeHost?.onStop()
        controller?.resetForHide()
        blockedOnLockscreen = false
        blockedBySystemSetting = false
        releaseBitmap()
        super.onHide()
    }

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        composeHost?.onDestroy()
        composeHost = null
        releaseBitmap()
        rootContainer = null
        super.onDestroy()
    }

    private fun showScreenshotSettingDisabled() {
        controller?.setBlocked(
            title = context.getString(R.string.assist_screenshot_disabled_title),
            message = context.getString(R.string.assist_screenshot_disabled_message),
            showAssistantSettingsAction = true,
        )
    }

    private fun releaseBitmap() {
        val bmp = currentBitmap
        currentBitmap = null
        if (bmp != null && !bmp.isRecycled) {
            bmp.recycle()
        }
    }

    companion object {
        private const val TAG = "GlimpseAssist"
    }
}
