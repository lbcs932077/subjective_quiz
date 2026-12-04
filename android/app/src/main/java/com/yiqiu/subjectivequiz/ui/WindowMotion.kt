package com.yiqiu.subjectivequiz.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.yiqiu.subjectivequiz.R

/** Animate the window lifetime, without retaining outgoing editors or delaying callbacks. */
@Composable
internal fun WindowMotionEffect(sheet: Boolean = false) {
    val view = LocalView.current
    val window = (view as? DialogWindowProvider)?.window
        ?: (view.parent as? DialogWindowProvider)?.window
        ?: (view.rootView as? DialogWindowProvider)?.window
    val enabled = LocalEffects.current.duration(AppMotion.enter) > 0
    SideEffect {
        val animation = if (!enabled) 0 else if (sheet) R.style.Animation_Study_Sheet else R.style.Animation_Study_Dialog
        // Rebinding text or toggling a checkbox must not resubmit window attributes.
        if (window != null && window.attributes.windowAnimations != animation) window.setWindowAnimations(animation)
    }
}
