package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object AppButtonStyle {
    val shape = RoundedCornerShape(16.dp)
    val pillShape = RoundedCornerShape(50)
    val compactShape = RoundedCornerShape(13.dp)
    val padding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    val compactPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
    val textPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
}

/** Uses the button's own interaction source, including cancellation and disabled state. */
@Composable
internal fun Modifier.buttonMotion(source: MutableInteractionSource, enabled: Boolean, minHeight: Dp = 48.dp): Modifier {
    val pressed by source.collectIsPressedAsState()
    val effects = LocalEffects.current
    val animEnabled = enabled && effects.duration(AppMotion.press) > 0
    val scale = animateFloatAsState(
        if (pressed && animEnabled) .960f else 1f,
        if (!animEnabled) snap()
        else if (pressed) tween(AppMotion.press, easing = AppMotion.arrival)
        else AppMotion.snappySpring,
        label = "按钮按压"
    )
    val pressAlpha = animateFloatAsState(
        if (pressed && animEnabled) .91f else 1f,
        if (!animEnabled) snap() else tween(AppMotion.press),
        label = "按钮按压透明度"
    )
    return heightIn(min = minHeight).graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        alpha = pressAlpha.value
    }
}

@Composable
internal fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = AppButtonStyle.padding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalAppHaptics.current
    Button({ haptics.tap(); onClick() }, modifier.buttonMotion(interactionSource, enabled), enabled, shape,
        colors, elevation ?: ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 4.dp, disabledElevation = 0.dp),
        border, contentPadding, interactionSource, content)
}

@Composable
internal fun AppTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    accent: Color? = null,
    contentPadding: PaddingValues = AppButtonStyle.padding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    val colors = if (accent != null) ButtonDefaults.filledTonalButtonColors(
        containerColor = accent.copy(alpha = .14f),
        contentColor = accent,
        disabledContainerColor = scheme.surfaceVariant.copy(alpha = .45f),
        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = .45f)
    ) else ButtonDefaults.filledTonalButtonColors(
        containerColor = scheme.secondaryContainer.copy(alpha = .86f),
        contentColor = scheme.onSecondaryContainer,
        disabledContainerColor = scheme.surfaceVariant.copy(alpha = .45f),
        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = .45f)
    )
    val borderTint = if (accent != null) accent.copy(alpha = if (enabled) .20f else .08f)
    else scheme.primary.copy(alpha = if (enabled) .12f else .05f)
    FilledTonalButton({ haptics.tick(); onClick() }, modifier.buttonMotion(interactionSource, enabled), enabled, shape,
        colors, ButtonDefaults.filledTonalButtonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp), BorderStroke(.75.dp, borderTint), contentPadding, interactionSource, content)
}

@Composable
internal fun AppOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    colors: ButtonColors = appOutlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = BorderStroke(1.dp, androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.primary, .18f).copy(alpha = if (enabled) .78f else .35f)),
    contentPadding: PaddingValues = AppButtonStyle.padding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalAppHaptics.current
    OutlinedButton({ haptics.tick(); onClick() }, modifier.buttonMotion(interactionSource, enabled), enabled, shape,
        colors, elevation, border, contentPadding, interactionSource, content)
}

@Composable
internal fun AppTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = AppButtonStyle.textPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptics = LocalAppHaptics.current
    TextButton({ haptics.tick(); onClick() }, modifier.buttonMotion(interactionSource, enabled), enabled, shape,
        colors, elevation, border, contentPadding, interactionSource, content)
}

@Composable
internal fun AppDestructiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    contentPadding: PaddingValues = AppButtonStyle.padding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    Button(
        onClick = { haptics.reject(); onClick() },
        modifier = modifier.buttonMotion(interactionSource, enabled),
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = scheme.error,
            contentColor = scheme.onError,
            disabledContainerColor = scheme.error.copy(alpha = .24f),
            disabledContentColor = scheme.onError.copy(alpha = .65f)
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 1.dp, pressedElevation = 3.dp, disabledElevation = 0.dp),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
internal fun AppDestructiveTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = AppButtonStyle.shape,
    contentPadding: PaddingValues = AppButtonStyle.textPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    TextButton(
        onClick = { haptics.reject(); onClick() },
        modifier = modifier.buttonMotion(interactionSource, enabled),
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = scheme.error,
            disabledContentColor = scheme.error.copy(alpha = .38f)
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
internal fun AppIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    destructive: Boolean = false,
    tint: Color? = null,
    activeTint: Color? = null,
    iconSize: Dp = 20.dp
) {
    val scheme = MaterialTheme.colorScheme
    val effects = LocalEffects.current
    val haptics = LocalAppHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val targetTint = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = .38f)
        destructive -> scheme.error
        active -> activeTint ?: scheme.primary
        else -> tint ?: scheme.onSurfaceVariant
    }
    val animatedTint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = if (effects.duration(AppMotion.state) == 0) snap() else tween(AppMotion.state),
        label = "图标着色"
    )
    val activeScale by animateFloatAsState(
        targetValue = if (active) 1.10f else 1f,
        animationSpec = if (effects.duration(AppMotion.state) == 0) snap() else AppMotion.bounceSpring,
        label = "图标激活弹性"
    )
    val activeBg by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            active && destructive -> scheme.error.copy(alpha = .12f)
            active -> (activeTint ?: scheme.primary).copy(alpha = .14f)
            else -> Color.Transparent
        },
        animationSpec = if (effects.duration(AppMotion.state) == 0) snap() else tween(AppMotion.state),
        label = "图标激活底色"
    )
    IconButton(
        onClick = { if (destructive) haptics.reject() else haptics.tick(); onClick() },
        enabled = enabled,
        interactionSource = interaction,
        colors = IconButtonDefaults.iconButtonColors(containerColor = activeBg),
        modifier = modifier.buttonMotion(interaction, enabled)
    ) {
        Icon(icon, contentDescription, Modifier.size(iconSize).graphicsLayer { scaleX = activeScale; scaleY = activeScale }, tint = animatedTint)
    }
}
