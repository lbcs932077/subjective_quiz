package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity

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
    val accents = LocalAppAccents.current
    val dark = LocalDarkTheme.current
    val glass = role != CardRole.READING && colors == null
    val tint = scheme.surface.copy(alpha = if (role == CardRole.ACTION) .95f else .93f)
    val depth = when (role) {
        CardRole.READING -> 3.dp
        CardRole.STATISTIC -> 5.dp
        CardRole.GLASS -> 8.dp
        else -> 4.dp
    }
    val visual = if (glass) Modifier.liquidGlass(shape, tint) else Modifier
    val shadow = if (!dark) Modifier.shadow(
        elevation = if (colors == null) depth else 3.dp,
        shape = shape,
        clip = false,
        ambientColor = scheme.primary.copy(alpha = .055f),
        spotColor = scheme.primary.copy(alpha = .095f)
    ) else Modifier
    val wash = when (role) {
        CardRole.STATISTIC -> listOf(scheme.primary.copy(alpha = .105f), scheme.tertiary.copy(alpha = .045f), Color.Transparent)
        CardRole.GLASS -> listOf(scheme.primary.copy(alpha = .072f), Color.Transparent, scheme.tertiary.copy(alpha = .024f))
        CardRole.READING -> listOf(scheme.primary.copy(alpha = .026f), Color.Transparent, scheme.surface.copy(alpha = .0f))
        else -> listOf(scheme.primary.copy(alpha = .055f), Color.Transparent, scheme.tertiary.copy(alpha = .018f))
    }
    Card(
        modifier = modifier.then(shadow).then(visual), shape = shape,
        colors = colors ?: CardDefaults.cardColors(containerColor = if (glass) Color.Transparent else scheme.surface, contentColor = scheme.onSurface),
        border = BorderStroke(if (glass) .85.dp else .75.dp, scheme.outlineVariant.copy(alpha = if (glass) .48f else .34f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth()
            .then(if (colors == null) Modifier.background(Brush.verticalGradient(wash)) else Modifier)
            .drawWithContent {
                drawContent()
                // A fine theme-kissed edge light gives the translucent surface a crafted, tactile rim.
                val rimHighlight = androidx.compose.ui.graphics.lerp(
                    if (dark) Color.White else Color.White,
                    scheme.primary,
                    if (dark) .28f else .18f
                )
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, rimHighlight.copy(alpha = if (dark) .16f else .34f), Color.Transparent)),
                    start = Offset(size.width * .12f, .6f.dp.toPx()),
                    end = Offset(size.width * .88f, .6f.dp.toPx()),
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
        targetValue = if (pressed && duration > 0) .975f else 1f,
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
internal fun GlassNavigation(selectedIndex: Int, itemCount: Int = 4, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val scheme = MaterialTheme.colorScheme
    val accents = LocalAppAccents.current
    val dark = LocalDarkTheme.current
    val effects = LocalEffects.current
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    val barHeight = if (largeFont) 88.dp else 74.dp
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp).height(barHeight)) {
        val cellWidth = maxWidth / itemCount.coerceAtLeast(1)
        val target = cellWidth * selectedIndex.coerceIn(0, itemCount.coerceAtLeast(1) - 1) + 4.dp
        val animOn = effects.duration(1) > 0
        // Fluid spring glide with subtle liquid horizontal stretch during travel.
        val left by animateDpAsState(target,
            if (!animOn) snap() else spring(dampingRatio = .78f, stiffness = 560f), label = "导航选中")
        val travelFraction = if (!animOn || cellWidth <= 0.dp) 0f else (kotlin.math.abs((left - target).value) / cellWidth.value).coerceIn(0f, 1f)
        Box(Modifier.fillMaxSize()
            .then(if (!dark) Modifier.shadow(10.dp, shape, clip = false,
                ambientColor = scheme.primary.copy(alpha = .08f),
                spotColor = scheme.primary.copy(alpha = .13f)) else Modifier)
            .liquidGlass(shape, scheme.surface.copy(alpha = .92f), 4.dp))
        Box(Modifier.offset(x = left).width(cellWidth - 8.dp).height(barHeight - 14.dp).align(Alignment.CenterStart)
            .graphicsLayer {
                scaleX = 1f + travelFraction * .10f
                scaleY = 1f - travelFraction * .04f
            }
            .background(Brush.verticalGradient(listOf(
                scheme.primaryContainer.copy(alpha = if (dark) .90f else .94f),
                scheme.tertiaryContainer.copy(alpha = if (dark) .32f else .28f),
                scheme.primaryContainer.copy(alpha = if (dark) .60f else .66f)
            )), RoundedCornerShape(22.dp))
            .then(Modifier.drawWithContent {
                drawContent()
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (dark) .18f else .40f), Color.Transparent)),
                    Offset(size.width * .15f, .7f.dp.toPx()), Offset(size.width * .85f, .7f.dp.toPx()), .8.dp.toPx())
            }))
        Box(Modifier.fillMaxWidth().height(barHeight - 14.dp).align(Alignment.Center)) { content() }
    }
}
