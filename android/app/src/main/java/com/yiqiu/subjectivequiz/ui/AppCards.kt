package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Extra bottom scroll clearance provided to top-level tab lists so items scroll clear of the floating dock. */
internal val LocalBottomBarClearance = staticCompositionLocalOf { 0.dp }

/**
 * Pure hysteresis controller for collapsing ("缩起") and releasing ("释放") the floating bottom
 * navigation bar in response to vertical content scrolling or direct swipe gestures.
 */
internal class BottomNavCollapseController(initialCollapsed: Boolean = false) {
    var collapsed by mutableStateOf(initialCollapsed)
        private set

    private var scrollAccumPx: Float = 0f

    /**
     * Processes vertical scroll delta consumed by a scrollable child (`consumedY < 0` when scrolling
     * down through content; `consumedY > 0` when scrolling back up). Returns true when state changes.
     */
    fun onVerticalScroll(
        consumedY: Float,
        collapseThresholdPx: Float,
        releaseThresholdPx: Float
    ): Boolean {
        if (consumedY == 0f || !consumedY.isFinite()) return false
        if (consumedY < 0f) {
            if (scrollAccumPx > 0f) scrollAccumPx = 0f
            scrollAccumPx += consumedY
            if (!collapsed && -scrollAccumPx >= collapseThresholdPx) {
                collapsed = true
                scrollAccumPx = 0f
                return true
            }
        } else {
            if (scrollAccumPx < 0f) scrollAccumPx = 0f
            scrollAccumPx += consumedY
            if (collapsed && scrollAccumPx >= releaseThresholdPx) {
                collapsed = false
                scrollAccumPx = 0f
                return true
            }
        }
        return false
    }

    fun collapse(): Boolean {
        scrollAccumPx = 0f
        if (collapsed) return false
        collapsed = true
        return true
    }

    fun release(): Boolean {
        scrollAccumPx = 0f
        if (!collapsed) return false
        collapsed = false
        return true
    }
}

internal enum class CardRole { READING, ACTION, STATISTIC, GLASS }

@Composable
internal fun AppCard(
    modifier: Modifier = Modifier,
    role: CardRole = CardRole.ACTION,
    shape: Shape = RoundedCornerShape(UiSpacing.cardRadius),
    colors: CardColors? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val glass = role != CardRole.READING && colors == null
    val tint = scheme.surface.copy(alpha = if (role == CardRole.ACTION) .955f else .935f)
    val depth = when (role) {
        CardRole.READING -> 3.dp
        CardRole.STATISTIC -> 6.dp
        CardRole.GLASS -> 8.dp
        else -> 4.5.dp
    }
    val visual = if (glass) Modifier.liquidGlass(shape, tint) else Modifier
    val shadow = Modifier.shadow(
        elevation = if (colors == null) (if (dark) (depth * .7f) else depth) else 2.5.dp,
        shape = shape,
        clip = false,
        ambientColor = if (dark) Color.Black.copy(alpha = .42f) else scheme.primary.copy(alpha = .06f),
        spotColor = if (dark) Color.Black.copy(alpha = .55f) else scheme.primary.copy(alpha = .10f)
    )
    val wash = when (role) {
        CardRole.STATISTIC -> listOf(scheme.primary.copy(alpha = if (dark) .12f else .105f), scheme.tertiary.copy(alpha = .045f), Color.Transparent)
        CardRole.GLASS -> listOf(scheme.primary.copy(alpha = .075f), Color.Transparent, scheme.tertiary.copy(alpha = .024f))
        CardRole.READING -> listOf(scheme.primary.copy(alpha = .022f), Color.Transparent, scheme.surface.copy(alpha = .0f))
        else -> listOf(scheme.primary.copy(alpha = .052f), Color.Transparent, scheme.tertiary.copy(alpha = .018f))
    }
    val borderTint = lerp(scheme.outlineVariant, scheme.primary, if (dark) .16f else .10f)
        .copy(alpha = if (glass) (if (dark) .54f else .48f) else (if (dark) .42f else .34f))
    Card(
        modifier = modifier.then(shadow).then(visual), shape = shape,
        colors = colors ?: CardDefaults.cardColors(containerColor = if (glass) Color.Transparent else scheme.surface, contentColor = scheme.onSurface),
        border = BorderStroke(if (glass) .85.dp else .75.dp, borderTint),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth()
            .then(if (colors == null) Modifier.background(Brush.verticalGradient(wash)) else Modifier)
            .drawWithContent {
                drawContent()
                val rimHighlight = lerp(Color.White, scheme.primary, if (dark) .26f else .16f)
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, rimHighlight.copy(alpha = if (dark) .20f else .36f), Color.Transparent)),
                    start = Offset(size.width * .10f, .6f.dp.toPx()),
                    end = Offset(size.width * .90f, .6f.dp.toPx()),
                    strokeWidth = .8.dp.toPx()
                )
            }, content = content)
    }
}

@Composable
fun ReadingCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = AppCard(modifier, CardRole.READING, content = content)

/** Passive press observer: uses crisp spring release and releases immediately when a scroll drag starts. */
@Composable
internal fun Modifier.pressFeedback(): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val effects = LocalEffects.current
    val duration = effects.duration(AppMotion.press)
    val scale by animateFloatAsState(
        targetValue = if (pressed && duration > 0) .977f else 1f,
        animationSpec = if (duration == 0) snap()
        else if (pressed) tween(duration, easing = AppMotion.arrival)
        else AppMotion.snappySpring,
        label = "卡片按下"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            pressed = true
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed || (change.position - down.position).getDistance() > slop) break
                }
            } finally {
                pressed = false
            }
        }
    }
}

@Composable
internal fun GlassNavigation(
    selectedIndex: Int,
    itemCount: Int = 4,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val effects = LocalEffects.current
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    val barHeight: Dp = if (largeFont) 86.dp else 72.dp
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
            .height(barHeight)
    ) {
        val cellWidth = maxWidth / itemCount.coerceAtLeast(1)
        val target = cellWidth * selectedIndex.coerceIn(0, itemCount.coerceAtLeast(1) - 1) + 4.dp
        val animOn = effects.duration(1) > 0
        val left by animateDpAsState(
            target,
            if (!animOn) snap() else spring(dampingRatio = .78f, stiffness = 560f),
            label = "导航选中"
        )
        val travelFraction = if (!animOn || cellWidth <= 0.dp) 0f else (kotlin.math.abs((left - target).value) / cellWidth.value).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxSize()
                .shadow(
                    elevation = if (dark) 8.dp else 12.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = if (dark) Color.Black.copy(alpha = .50f) else scheme.primary.copy(alpha = .09f),
                    spotColor = if (dark) Color.Black.copy(alpha = .65f) else scheme.primary.copy(alpha = .14f)
                )
                .liquidGlass(shape, scheme.surface.copy(alpha = if (dark) .91f else .93f), 4.dp)
        )
        // Subtle tactile micro-bar at the top edge signaling swipe-down retractability without adding words.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
                .size(width = 24.dp, height = 2.5.dp)
                .clip(CircleShape)
                .background(scheme.onSurfaceVariant.copy(alpha = if (dark) .22f else .18f))
        )
        Box(
            Modifier.offset(x = left).width(cellWidth - 8.dp).height(barHeight - 14.dp).align(Alignment.CenterStart)
                .graphicsLayer {
                    scaleX = 1f + travelFraction * .10f
                    scaleY = 1f - travelFraction * .04f
                }
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.primaryContainer.copy(alpha = if (dark) .90f else .94f),
                            scheme.tertiaryContainer.copy(alpha = if (dark) .32f else .28f),
                            scheme.primaryContainer.copy(alpha = if (dark) .60f else .66f)
                        )
                    ),
                    RoundedCornerShape(22.dp)
                )
                .drawWithContent {
                    drawContent()
                    drawLine(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (dark) .20f else .42f), Color.Transparent)),
                        Offset(size.width * .15f, .7f.dp.toPx()),
                        Offset(size.width * .85f, .7f.dp.toPx()),
                        .8.dp.toPx()
                    )
                }
        )
        Box(Modifier.fillMaxWidth().height(barHeight - 14.dp).align(Alignment.Center)) { content() }
    }
}

/**
 * Floating bottom navigation host supporting both content-scroll collapse/release and direct
 * vertical swipe gestures (swipe down on the dock to retract into a minimal floating capsule;
 * swipe up or tap the capsule to release back to full navigation).
 */
@Composable
internal fun CollapsibleGlassNavigation(
    collapsed: Boolean,
    selectedIndex: Int,
    activeIcon: ImageVector,
    onCollapse: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    itemCount: Int = 4,
    content: @Composable () -> Unit
) {
    val effects = LocalEffects.current
    val animOn = effects.duration(1) > 0
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val collapseThresholdPx = with(density) { 22.dp.toPx() }
    val releaseThresholdPx = with(density) { 14.dp.toPx() }
    val maxTravelPx = with(density) { 96.dp.toPx() }

    var dragOffsetPx by remember(collapsed) { mutableFloatStateOf(0f) }
    val collapseProgress by animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = if (!animOn) snap() else spring(dampingRatio = .84f, stiffness = 520f),
        label = "底栏缩起进度"
    )

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        // Expanded full GlassNavigation dock (swipe downward to collapse)
        if (collapseProgress < .995f) {
            val liveDownPx = if (!collapsed) dragOffsetPx.coerceIn(0f, maxTravelPx) else 0f
            GlassNavigation(
                selectedIndex = selectedIndex,
                itemCount = itemCount,
                modifier = Modifier
                    .testTag("bottom-nav-expanded")
                    .graphicsLayer {
                        translationY = collapseProgress * maxTravelPx + liveDownPx * .58f
                        val s = 1f - collapseProgress * .05f - (liveDownPx / maxTravelPx) * .025f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - collapseProgress * 1.35f).coerceIn(0f, 1f)
                    }
                    .then(
                        if (!collapsed) Modifier.pointerInput(collapseThresholdPx) {
                            detectVerticalDragGestures(
                                onDragStart = { dragOffsetPx = 0f },
                                onDragCancel = { dragOffsetPx = 0f },
                                onDragEnd = {
                                    if (dragOffsetPx >= collapseThresholdPx) onCollapse()
                                    dragOffsetPx = 0f
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    val next = (dragOffsetPx + dragAmount).coerceAtLeast(-collapseThresholdPx * .3f)
                                    dragOffsetPx = next
                                    if (next > 4f) change.consume()
                                }
                            )
                        } else Modifier
                    ),
                content = content
            )
        }

        // Compact floating glass capsule when collapsed (swipe upward or tap to release)
        if (collapseProgress > .005f) {
            val pillProgress = ((collapseProgress - .20f) / .80f).coerceIn(0f, 1f)
            val liveUpPx = if (collapsed) dragOffsetPx.coerceIn(-maxTravelPx * .5f, 0f) else 0f
            val pillShape = RoundedCornerShape(50)
            Box(
                Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
                    .graphicsLayer {
                        translationY = (1f - pillProgress) * with(density) { 28.dp.toPx() } + liveUpPx * .48f
                        val s = .88f + .12f * pillProgress + (-liveUpPx / maxTravelPx) * .06f
                        scaleX = s
                        scaleY = s
                        alpha = pillProgress
                    }
                    .shadow(
                        elevation = if (dark) 6.dp else 8.dp,
                        shape = pillShape,
                        clip = false,
                        ambientColor = if (dark) Color.Black.copy(alpha = .45f) else scheme.primary.copy(alpha = .10f),
                        spotColor = if (dark) Color.Black.copy(alpha = .60f) else scheme.primary.copy(alpha = .16f)
                    )
                    .liquidGlass(pillShape, scheme.surface.copy(alpha = if (dark) .90f else .93f), 3.dp)
                    .testTag("bottom-nav-collapsed-pill")
                    .semantics { contentDescription = "展开底部导航栏" }
                    .then(
                        if (collapsed) Modifier
                            .pointerInput(releaseThresholdPx) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragOffsetPx = 0f },
                                    onDragCancel = { dragOffsetPx = 0f },
                                    onDragEnd = {
                                        if (dragOffsetPx <= -releaseThresholdPx) onRelease()
                                        dragOffsetPx = 0f
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtMost(releaseThresholdPx * .3f)
                                        if (dragOffsetPx < -3f) change.consume()
                                    }
                                )
                            }
                            .clickable(role = Role.Button, onClickLabel = "展开底部导航栏", onClick = onRelease)
                        else Modifier
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(scheme.primary)
                    )
                    Icon(
                        activeIcon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = scheme.primary
                    )
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
