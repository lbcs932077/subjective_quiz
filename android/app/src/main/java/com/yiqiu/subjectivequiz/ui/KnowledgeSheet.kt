package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.state.QuizRepository

/** A dialog window permits Android selection handles, unlike M3 1.2's subwindow. */
@Composable
internal fun KnowledgeSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val dismiss by rememberUpdatedState(onDismissRequest)
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    val effects = LocalEffects.current
    val scope = rememberCoroutineScope()
    var drag by remember { mutableFloatStateOf(0f) }
    val rebound = remember { Animatable(0f) }
    val followRatio = .62f
    fun settleBack() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            rebound.snapTo(drag * followRatio)
            drag = 0f
            if (effects.duration(1) == 0) rebound.snapTo(0f)
            else rebound.animateTo(0f, spring(dampingRatio = .82f, stiffness = 580f))
        }
    }
    fun dismissDown() {
        if (effects.duration(1) == 0) { drag = 0f; dismiss(); return }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val currentOffset = drag * followRatio + rebound.value
            rebound.snapTo(currentOffset)
            drag = 0f
            rebound.animateTo(currentOffset + threshold * 1.15f, tween(135, easing = AppMotion.emphasized))
            dismiss()
        }
    }
    Dialog(onDismissRequest = onDismissRequest,
        // Compose 1.6's non-default-width DialogLayout measures screenHeightDp (excluding bars)
        // and overwrites window height on each layout. Use the parent window's full bounds instead.
        properties = DialogProperties(usePlatformDefaultWidth = true, decorFitsSystemWindows = false)) {
        SheetWindowEffect(MaterialTheme.colorScheme.surfaceContainerLow, fillWindow = true)
        val liveOffset = if (effects.duration(1) == 0) 0f else (drag * followRatio + rebound.value).coerceAtLeast(0f)
        val dragProgress = (liveOffset / (threshold * 1.4f)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            Box(Modifier.matchParentSize()
                .background(Color.Black.copy(alpha = (1f - dragProgress) * .08f))
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { dismiss() })
            // Paint beneath the gesture bar too; content padding must not expose the app background.
            val bottomFill = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                with(LocalDensity.current) { liveOffset.toDp() }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .height(bottomFill).background(MaterialTheme.colorScheme.surfaceContainerLow))
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer {
                translationY = liveOffset
            },
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                Column {
                    Box(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = "拖动关闭知识面板" }
                        .pointerInput(threshold, effects) {
                            detectVerticalDragGestures(onDragStart = {
                                drag = 0f
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { rebound.snapTo(0f) }
                            }, onDragCancel = { settleBack() },
                                onDragEnd = { if (drag >= threshold) dismissDown() else settleBack() },
                                onVerticalDrag = { change, amount -> drag = (drag + amount).coerceIn(0f, threshold * 2.4f); change.consume() })
                        }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(44.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .28f), RoundedCornerShape(50)))
                    }
                    content()
                }
            }
        }
    }
}

/** OEMs may keep the gesture area outside a dialog's measured content bounds. */
@Composable
internal fun SheetWindowEffect(
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    fillWindow: Boolean = false,
    motion: WindowMotionMode = WindowMotionMode.SHEET
) {
    EyeComfortWindowEffect()
    WindowMotionEffect(motion)
    val view = LocalView.current
    val window = (view as? DialogWindowProvider)?.window
        ?: (view.parent as? DialogWindowProvider)?.window
        ?: (view.rootView as? DialogWindowProvider)?.window
    DisposableEffect(window, color, fillWindow) {
        val previousColor = window?.navigationBarColor
        val previousStatus = window?.statusBarColor
        val previousContrast = if (android.os.Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced else null
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousLight = controller?.isAppearanceLightNavigationBars
        val previousLightStatus = controller?.isAppearanceLightStatusBars
        if (window != null) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (fillWindow) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                if (android.os.Build.VERSION.SDK_INT >= 30) window.attributes = window.attributes.apply { setFitInsetsTypes(0) }
                window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            }
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = color.toArgb()
            if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
            controller?.isAppearanceLightNavigationBars = color.luminance() > .5f
            controller?.isAppearanceLightStatusBars = color.luminance() > .5f
        }
        onDispose {
            if (window != null && previousColor != null) window.navigationBarColor = previousColor
            if (window != null && previousStatus != null) window.statusBarColor = previousStatus
            if (window != null && previousContrast != null && android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = previousContrast
            if (previousLight != null) controller?.isAppearanceLightNavigationBars = previousLight
            if (previousLightStatus != null) controller?.isAppearanceLightStatusBars = previousLightStatus
        }
    }
}

/** Full-screen page window configuration with lateral spatial entrance instead of bottom-sheet popup. */
@Composable
internal fun PageWindowEffect(color: Color = MaterialTheme.colorScheme.background) {
    SheetWindowEffect(color = color, fillWindow = true, motion = WindowMotionMode.PAGE)
}

/**
 * Full-screen direct page host for knowledge details, knowledge directory browsers, and
 * related full-page workflows—replacing bottom-up popup sheets while preserving underlying state.
 */
@Composable
internal fun FullScreenPageDialog(
    repo: QuizRepository,
    onDismissRequest: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        PageWindowEffect(MaterialTheme.colorScheme.background)
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground
        ) {
            GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground, content = content)
        }
    }
}
