package com.yiqiu.subjectivequiz.ui

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Semantic, API-level-adaptive phone haptic feedback engine with micro-tick debouncing.
 * Uses Android's native [View.performHapticFeedback] so it automatically respects
 * the user's system touch-feedback settings and maps cleanly to X-axis/Z-axis
 * linear motors across Pixel, HyperOS/MIUI, OneUI, ColorOS/O-Haptics, and OriginOS.
 */
internal class AppHaptics(private val view: View?) {
    private var lastTickUptimeMs: Long = 0L

    /** Crisp tactile tap for primary buttons and key actions. */
    fun tap() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.KEYBOARD_PRESS
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        perform(code)
    }

    /** Ultra-light micro-detent for tab switches, cards, chips, sliders, and swipe boundaries. */
    fun tick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTickUptimeMs < 26L) return
        lastTickUptimeMs = now
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        perform(code)
    }

    /** Physical snap detent when crossing a gesture threshold (e.g. dock collapse/release). */
    fun detent() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTickUptimeMs < 40L) return
        lastTickUptimeMs = now
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        perform(code)
    }

    /** Directional toggle feedback on Android 14+, falling back to a crisp detent on older builds. */
    fun toggle(checked: Boolean) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        perform(code)
    }

    /** Positive confirmation pulse (e.g. save succeeded, marked correct, session completed). */
    fun confirm() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        perform(code)
    }

    /** Distinct double-pulse / cautionary feedback (e.g. marked wrong, destructive action, validation error). */
    fun reject() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        perform(code)
    }

    /** Heavier tactile engagement for long-press or drag-reorder pickup. */
    fun heavy() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        perform(code)
    }

    private fun perform(constant: Int) {
        view?.performHapticFeedback(constant)
    }
}

internal val LocalAppHaptics = staticCompositionLocalOf { AppHaptics(null) }

@Composable
internal fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    return remember(view) { AppHaptics(view) }
}
