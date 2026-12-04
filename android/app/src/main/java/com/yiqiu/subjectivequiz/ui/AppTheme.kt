package com.yiqiu.subjectivequiz.ui

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.material.color.MaterialColors
import com.yiqiu.subjectivequiz.model.DEFAULT_THEME_SEED

internal class ThemePreviewState {
    var seedColor by mutableStateOf<Int?>(null)
}
internal val LocalThemePreview = staticCompositionLocalOf { ThemePreviewState() }
internal val LocalThemeSeed = staticCompositionLocalOf { DEFAULT_THEME_SEED }
internal val LocalDarkTheme = staticCompositionLocalOf { false }

internal data class EffectsPolicy(val sdk: Int, val lowMemory: Boolean, val animations: Boolean) {
    val nativeGlass get() = sdk >= 33 && !lowMemory
    fun duration(ms: Int) = if (animations && !lowMemory) ms else 0
}
internal val LocalEffects = staticCompositionLocalOf { EffectsPolicy(Build.VERSION.SDK_INT, false, true) }

internal enum class PageTransition { PUSH, POP, TAB_LEFT, TAB_RIGHT, RISE, FADE }

internal object AppMotion {
    const val press = 84
    const val state = 200
    const val tab = 230
    const val enter = 270
    const val exit = 165
    const val long = 420
    val arrival = androidx.compose.animation.core.CubicBezierEasing(.16f, .88f, .24f, 1f)
    val emphasized = androidx.compose.animation.core.CubicBezierEasing(.20f, 0f, 0f, 1f)
    /** Expressive spatial spring for page glides: brisk launch, silky critically-damped landing. */
    val spatialSpring: SpringSpec<Float> = spring(dampingRatio = .90f, stiffness = 460f, visibilityThreshold = .002f)
    /** Fluid tab-switch spring: slightly livelier for responsive horizontal switching. */
    val tabSpring: SpringSpec<Float> = spring(dampingRatio = .88f, stiffness = 560f, visibilityThreshold = .002f)
    /** Snappy micro-interaction spring for buttons, chips, and tactile rebounds. */
    val snappySpring: SpringSpec<Float> = spring(dampingRatio = .66f, stiffness = 820f, visibilityThreshold = .001f)
    /** Gentle spring for cards, reveals, and floating navigation indicators. */
    val gentleSpring: SpringSpec<Float> = spring(dampingRatio = .78f, stiffness = 540f, visibilityThreshold = .001f)
    /** Subtle icon emphasis spring with a tasteful micro-pop. */
    val bounceSpring: SpringSpec<Float> = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 620f)
}

/** Three harmonised accents derived from the user's seed, for richer page composition. */
internal data class AppAccents(val mint: Color, val amber: Color, val rose: Color)
internal val LocalAppAccents = staticCompositionLocalOf {
    AppAccents(Color(0xFF3E8E7E), Color(0xFFB27A35), Color(0xFFA34E70))
}

/**
 * A fixed supporting trio keeps the app recognisable across user-chosen seeds.
 * It is deliberately lower-chroma than the primary so accents never compete with actions.
 */
private fun accentAccents(dark: Boolean) = AppAccents(
    mint = if (dark) Color(0xFF86D6C9) else Color(0xFF2F7D74),
    amber = if (dark) Color(0xFFE8BE7D) else Color(0xFFA9742E),
    rose = if (dark) Color(0xFFE7A6BE) else Color(0xFFA34E70)
)

// Read only in effects/draw, so animation frames don't recompose Markdown and entire lists.
private val LocalPageArrival = staticCompositionLocalOf<() -> Boolean> { { false } }

private val LightColors = lightColorScheme(
    primary = Color(0xFF6750A4), onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF29164A),
    secondary = Color(0xFF625B71), secondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFF3E6F68), onTertiary = Color.White,
    background = Color(0xFFF4F6F7), onBackground = Color(0xFF1D252A),
    surface = Color(0xFFFDFDFE), onSurface = Color(0xFF1D252A),
    surfaceVariant = Color(0xFFE9EEF0), onSurfaceVariant = Color(0xFF58656C),
    outline = Color(0xFF767D8C), outlineVariant = Color(0xFFDDE1EB),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF36235F),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC), secondaryContainer = Color(0xFF4A4458),
    tertiary = Color(0xFF9CD3C9), onTertiary = Color(0xFF053731),
    background = Color(0xFF0F1417), onBackground = Color(0xFFE7ECEF),
    surface = Color(0xFF181F22), onSurface = Color(0xFFE7ECEF),
    surfaceVariant = Color(0xFF252E32), onSurfaceVariant = Color(0xFFB7C2C7),
    outline = Color(0xFF8B98AB), outlineVariant = Color(0xFF394455),
    error = Color(0xFFF2B8B5), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC)
)

internal fun themeColorScheme(seedColor: Int, dark: Boolean): ColorScheme {
    val roles = MaterialColors.getColorRoles(seedColor, !dark)
    val mintSeed = if (dark) 0xFF6BC4B5.toInt() else 0xFF2F7D74.toInt()
    val mintRoles = MaterialColors.getColorRoles(mintSeed, !dark)
    val base = if (dark) DarkColors else LightColors
    val accent = Color(roles.accent)
    fun tinted(color: Color, amount: Float) = androidx.compose.ui.graphics.lerp(color, accent, amount)
    val secondaryContainer = tinted(if (dark) Color(0xFF293240) else Color(0xFFE7EDF6), if (dark) .20f else .16f)
    return base.copy(
        surface = tinted(base.surface, .018f),
        surfaceDim = if (dark) Color(0xFF11151C) else Color(0xFFDCE1E8),
        surfaceBright = if (dark) Color(0xFF343E4C) else Color(0xFFFCFDFE),
        surfaceContainerLowest = if (dark) Color(0xFF0D1117) else Color.White,
        surfaceContainerLow = tinted(if (dark) Color(0xFF191F28) else Color(0xFFF6F8FC), .018f),
        surfaceContainer = tinted(if (dark) Color(0xFF202733) else Color(0xFFEEF2F8), .018f),
        surfaceContainerHigh = tinted(if (dark) Color(0xFF28313E) else Color(0xFFE8EDF5), .018f),
        surfaceContainerHighest = tinted(if (dark) Color(0xFF313B4A) else Color(0xFFE0E6EF), .018f),
        primary = Color(roles.accent), onPrimary = Color(roles.onAccent),
        primaryContainer = Color(roles.accentContainer), onPrimaryContainer = Color(roles.onAccentContainer),
        secondary = tinted(if (dark) Color(0xFFB7C4D6) else Color(0xFF455468), .28f),
        onSecondary = if (dark) Color(0xFF111822) else Color.White,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = if (dark) Color(0xFFE3ECF8) else Color(0xFF1D2B3A),
        tertiary = Color(mintRoles.accent), onTertiary = Color(mintRoles.onAccent),
        tertiaryContainer = Color(mintRoles.accentContainer), onTertiaryContainer = Color(mintRoles.onAccentContainer),
        surfaceTint = Color(roles.accent), inversePrimary = Color(MaterialColors.getColorRoles(seedColor, dark).accent)
    )
}

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp),
    headlineLarge = TextStyle(fontSize = 29.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.2).sp),
    headlineMedium = TextStyle(fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.15).sp),
    headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.1).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = .2.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = .3.sp)
)

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), seedColor: Int = DEFAULT_THEME_SEED, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preview = remember { ThemePreviewState() }
    val activeSeed = preview.seedColor ?: seedColor
    val colors = remember(activeSeed, dark) { themeColorScheme(activeSeed, dark) }
    var animations by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { animations = ValueAnimator.areAnimatorsEnabled() }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    val lowMemory = remember(context) { (context.getSystemService(ActivityManager::class.java)).isLowRamDevice }
    val accents = remember(dark) { accentAccents(dark) }
    val haptics = rememberAppHaptics()
    CompositionLocalProvider(LocalEffects provides EffectsPolicy(Build.VERSION.SDK_INT, lowMemory, animations),
        LocalAppHaptics provides haptics,
        LocalThemePreview provides preview, LocalThemeSeed provides activeSeed, LocalAppAccents provides accents, LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = colors,
            typography = AppTypography,
            shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
                medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp)),
            content = content
        )
    }
}

/** One live page: no outgoing editor or BackHandler remains during the transition. */
@Composable
internal fun PageEntrance(
    key: Any?,
    modifier: Modifier = Modifier,
    translate: Boolean = true,
    transition: PageTransition = if (translate) PageTransition.RISE else PageTransition.FADE,
    content: @Composable BoxScope.() -> Unit
) {
    val effects = LocalEffects.current
    val parentArrival = LocalPageArrival.current
    val dur = effects.duration(when (transition) {
        PageTransition.TAB_LEFT, PageTransition.TAB_RIGHT -> AppMotion.tab
        PageTransition.FADE -> AppMotion.state
        else -> AppMotion.enter
    })
    val progress = remember(key) { Animatable(if (dur == 0) 1f else 0f) }
    LaunchedEffect(key, effects, parentArrival, transition) {
        // A newly opened child rides its parent's arrival. Later navigation inside that
        // child animates independently, without multiplying fades or offsets.
        if (dur == 0 || parentArrival()) progress.snapTo(1f)
        else when (transition) {
            PageTransition.FADE -> progress.animateTo(1f, tween(dur, easing = AppMotion.arrival))
            PageTransition.TAB_LEFT, PageTransition.TAB_RIGHT -> progress.animateTo(1f, AppMotion.tabSpring)
            else -> progress.animateTo(1f, AppMotion.spatialSpring)
        }
    }
    val arriving = remember(parentArrival, progress) { { parentArrival() || progress.value < .995f } }
    CompositionLocalProvider(LocalPageArrival provides arriving) {
        Box(modifier.graphicsLayer {
            val value = progress.value.coerceIn(0f, 1.04f)
            val remaining = (1f - value).coerceAtLeast(0f)
            // Keep alpha slightly above 0f on frame 0 so embedded native TextViews never skip display-list recording,
            // and let opacity settle slightly faster than spatial travel for a crisp, un-muddy entrance.
            alpha = if (dur == 0) 1f else (.04f + .96f * (value * 1.28f).coerceIn(0f, 1f))
            when (transition) {
                PageTransition.PUSH -> {
                    translationX = remaining * 26.dp.toPx()
                    scaleX = .982f + .018f * value; scaleY = scaleX
                    transformOrigin = TransformOrigin(.5f, .30f)
                }
                PageTransition.POP -> {
                    translationX = -remaining * 22.dp.toPx()
                    scaleX = .988f + .012f * value; scaleY = scaleX
                    transformOrigin = TransformOrigin(.5f, .30f)
                }
                PageTransition.TAB_RIGHT -> {
                    translationX = remaining * 20.dp.toPx()
                }
                PageTransition.TAB_LEFT -> {
                    translationX = -remaining * 20.dp.toPx()
                }
                PageTransition.RISE -> {
                    translationY = remaining * 16.dp.toPx()
                    scaleX = .986f + .014f * value; scaleY = scaleX
                    transformOrigin = TransformOrigin(.5f, .20f)
                }
                PageTransition.FADE -> Unit
            }
        }, content = content)
    }
}

