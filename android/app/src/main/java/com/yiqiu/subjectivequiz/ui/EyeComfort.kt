@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yiqiu.subjectivequiz.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.model.EyeComfortPreferences

internal val LocalEyeComfort = staticCompositionLocalOf { EyeComfortPreferences() }

/** One hardware color transform per window, including native Markdown views and images.
 * Dialogs have separate windows and must install their own effect. No overlay permissions.
 */
@Composable
internal fun EyeComfortWindowEffect() {
    val root = LocalView.current.rootView
    val preferences = LocalEyeComfort.current
    val originalLayer = remember(root) { root.layerType }
    DisposableEffect(root) {
        onDispose { root.setLayerType(originalLayer, null) }
    }
    // Disabled mode releases the full-window texture. No filter is applied twice.
    DisposableEffect(root, preferences) {
        if (preferences.enabled) {
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(preferences.colorMatrix()) }
            root.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
            root.setLayerPaint(paint)
        } else root.setLayerType(originalLayer, null)
        root.invalidate()
        onDispose { }
    }
}

@Composable
internal fun ComfortAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties()
) = AlertDialog(
    onDismissRequest = onDismissRequest,
    confirmButton = { EyeComfortWindowEffect(); WindowMotionEffect(); confirmButton() },
    modifier = modifier, dismissButton = dismissButton, icon = icon, title = title, text = text,
    shape = shape, containerColor = containerColor, iconContentColor = iconContentColor,
    titleContentColor = titleContentColor, textContentColor = textContentColor,
    tonalElevation = tonalElevation, properties = properties
)
