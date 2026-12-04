package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal fun knowledgeDeleteThreshold(width: Float, density: Float) = (width * .6f).coerceIn(144f * density, 240f * density)

private val LocalKnowledgeGestureRegions = staticCompositionLocalOf<MutableMap<Any, Rect>?> { null }

/** AndroidView gesture dispatch cannot always report consumption to Compose in time. */
@Composable
internal fun Modifier.protectKnowledgeGestures(): Modifier {
    val regions = LocalKnowledgeGestureRegions.current ?: return this
    val token = remember { Any() }
    DisposableEffect(regions, token) { onDispose { regions.remove(token) } }
    return onGloballyPositioned { regions[token] = it.boundsInWindow() }
}

@Composable
internal fun KnowledgeSwipe(id: String, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    var width by remember { mutableFloatStateOf(1f) }
    var offset by remember(id) { mutableFloatStateOf(0f) }
    var dragging by remember(id) { mutableStateOf(false) }
    var crossed by remember(id) { mutableStateOf(false) }
    val regions = remember(id) { mutableMapOf<Any, Rect>() }
    var coordinates by remember(id) { mutableStateOf<LayoutCoordinates?>(null) }
    val animated by animateFloatAsState(offset,
        if (LocalEffects.current.duration(1) == 0) snap() else spring(dampingRatio = .82f, stiffness = 580f), label = "knowledge-swipe")
    val delete by rememberUpdatedState(onDelete)
    val liveOffset = if (dragging) offset else animated
    val threshold = knowledgeDeleteThreshold(width, density)
    val ready = -liveOffset >= threshold
    LaunchedEffect(ready, dragging) {
        if (dragging && ready && !crossed) {
            crossed = true
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (!ready) crossed = false
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }
        .onGloballyPositioned { coordinates = it }
        .pointerInput(id, width, density) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val windowPoint = coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
                    if (windowPoint != null && regions.values.any { it.contains(windowPoint) }) return@awaitEachGesture
                    var active = false
                    var released = false
                    var distance = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1 || event.changes.size > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) { released = change.previousPressed; distance = (down.position.x - change.position.x).coerceAtLeast(0f); if (active) change.consume(); break }
                        val dx = change.position.x - down.position.x
                        val dy = change.position.y - down.position.y
                        if (!active && change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                        // Child selection and native formula/table scrolling have priority.
                        if (!active && change.isConsumed) break
                        if (!active && abs(dy) > viewConfiguration.touchSlop && abs(dy) >= abs(dx)) break
                        if (!active && dx > viewConfiguration.touchSlop) break
                        if (!active && -dx > viewConfiguration.touchSlop && abs(dx) > abs(dy)) active = true
                        if (active) { dragging = true; distance = (-dx).coerceAtLeast(0f); offset = dx.coerceIn(-width, 0f); change.consume() }
                    }
                    val commit = active && released && distance >= knowledgeDeleteThreshold(width, density)
                    dragging = false; offset = 0f
                    if (commit) delete()
                }
            }) {
        if (liveOffset < -1f) Box(
            Modifier.matchParentSize()
                .clip(RoundedCornerShape(UiSpacing.cardRadius))
                .background(if (ready) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.CenterEnd
        ) {
            val iconScale = if (ready) 1.12f else (.85f + .2f * ((-liveOffset / threshold).coerceIn(0f, 1f)))
            val fg = if (ready) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.Delete, "左滑删除知识点", Modifier.size(26.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale }, tint = fg)
                Text(if (ready) "松手删除" else "继续左滑删除", style = MaterialTheme.typography.labelMedium, color = fg)
            }
        }
        Box(Modifier.graphicsLayer { translationX = liveOffset }) {
            CompositionLocalProvider(LocalKnowledgeGestureRegions provides regions) { content() }
        }
    }
}
