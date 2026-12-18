package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.core.UrtLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Real AccessibilityService implementing pointer/click gestures, global key actions,
 * focused text input, and Android 11+ takeScreenshot (returning ERR_SECURE when blocked).
 */
class UrtAccessibilityService : AccessibilityService() {

    private var cursorX: Float = 540f
    private var cursorY: Float = 960f

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        val dm = resources.displayMetrics
        cursorX = dm.widthPixels / 2f
        cursorY = dm.heightPixels / 2f
        UrtLogger.info("A11yService", "UrtAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun moveAndOptionallyClick(dx: Float, dy: Float, button: String?): Boolean {
        val dm = resources.displayMetrics
        cursorX = (cursorX + dx).coerceIn(1f, (dm.widthPixels - 1).coerceAtLeast(1).toFloat())
        cursorY = (cursorY + dy).coerceIn(1f, (dm.heightPixels - 1).coerceAtLeast(1).toFloat())
        return if (!button.isNullOrBlank()) {
            performClickAt(cursorX, cursorY, button)
        } else true
    }

    fun performClickAt(x: Float = cursorX, y: Float = cursorY, button: String = "left"): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val durationMs = if (button.equals("right", ignoreCase = true)) 650L else 60L
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun performKey(key: String): Boolean {
        return when (key.uppercase()) {
            "BACK", "KEYCODE_BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "HOME", "KEYCODE_HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "RECENTS", "KEYCODE_APP_SWITCH" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "NOTIFICATIONS", "ACTION_NOTIFICATIONS" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "POWER_DIALOG", "POWER" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "LOCK", "LOCK_SCREEN" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                } else false
            }
            "SCREENSHOT", "ACTION_SCREENSHOT" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                } else false
            }
            else -> false
        }
    }

    fun inputText(text: String): Boolean {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return runCatching {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            val current = focused.text?.toString().orEmpty()
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, current + text)
            focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }.getOrDefault(false)
    }

    sealed class ScreenshotResult {
        data class Ok(val jpegBase64: String) : ScreenshotResult()
        data class Error(val code: String, val message: String) : ScreenshotResult()
    }

    fun captureScreenshot(): ScreenshotResult = captureApi30()

    private fun captureApi30(): ScreenshotResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ScreenshotResult.Error("ERR_UNSUPPORTED", "Android 11+ required")
        }
        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<ScreenshotResult>(
            ScreenshotResult.Error("ERR_TIMEOUT", "Screenshot timed out")
        )
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                    runCatching {
                        val hwBuf = result.hardwareBuffer
                        val colorSpace = result.colorSpace
                        val wrapped = Bitmap.wrapHardwareBuffer(hwBuf, colorSpace)
                        val soft = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                        hwBuf.close()
                        if (soft != null) {
                            val baos = ByteArrayOutputStream()
                            soft.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                            soft.recycle()
                            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                            resultRef.set(ScreenshotResult.Ok(b64))
                        } else {
                            resultRef.set(ScreenshotResult.Error("ERR_SCREENSHOT", "Bitmap decode failed"))
                        }
                    }.onFailure {
                        resultRef.set(ScreenshotResult.Error("ERR_SCREENSHOT", it.message ?: "Encode failed"))
                    }
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    val isSecure = errorCode == ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR ||
                        errorCode == 5 // ERROR_TAKE_SCREENSHOT_SECURE_WINDOW_NOT_ALLOWED on API 33+
                    resultRef.set(
                        if (isSecure) ScreenshotResult.Error("ERR_SECURE", "Screen is protected by FLAG_SECURE")
                        else ScreenshotResult.Error("ERR_SCREENSHOT", "Screenshot failed ($errorCode)")
                    )
                    latch.countDown()
                }
            }
        )
        latch.await(4, TimeUnit.SECONDS)
        return resultRef.get()
    }

    companion object {
        @Volatile
        private var instance: UrtAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isEnabled(): Boolean = _isConnected.value

        fun pointer(dx: Float, dy: Float, button: String?): Boolean =
            instance?.moveAndOptionallyClick(dx, dy, button) ?: false

        fun click(button: String): Boolean =
            instance?.performClickAt(button = button) ?: false

        fun keyEvent(key: String): Boolean =
            instance?.performKey(key) ?: false

        fun sendText(text: String): Boolean =
            instance?.inputText(text) ?: false

        fun takeScreenshotBase64(): ScreenshotResult {
            val svc = instance ?: return ScreenshotResult.Error(
                "ERR_A11Y_DISABLED",
                "Enable URT Accessibility Service in Settings"
            )
            return svc.captureApi30()
        }
    }
}
