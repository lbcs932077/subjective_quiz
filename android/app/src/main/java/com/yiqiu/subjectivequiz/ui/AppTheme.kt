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

/** Harmonised theme-derived accents plus semantic feedback tones, consistent for every seed color. */
internal data class AppAccents(
    val mint: Color,
    val amber: Color,
    val rose: Color,
    val success: Color = Color(0xFF2B8A6E),
    val teal: Color = Color(0xFF0F7F8C)
)
internal val LocalAppAccents = staticCompositionLocalOf {
    AppAccents(Color(0xFF3E8E7E), Color(0xFFB27A35), Color(0xFFA34E70), Color(0xFF2B8A6E), Color(0xFF0F7F8C))
}

/** Shifts a seed color's hue while preserving consistent chroma/value so every seed produces equally rich effects. */
internal fun shiftSeedHue(seedColor: Int, degrees: Float, saturationScale: Float = 0.88f, minSat: Float = 0.34f): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor, hsv)
    val achromatic = hsv[1] < 0.06f
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    hsv[1] = if (achromatic) hsv[1] else (hsv[1] * saturationScale).coerceIn(minSat, 0.78f)
    hsv[2] = hsv[2].coerceIn(0.42f, 0.86f)
    return android.graphics.Color.HSVToColor(hsv)
}

/** Softens chroma for secondary tonal roles while preserving the user's chosen hue. */
internal fun softenSeed(seedColor: Int, saturationScale: Float = 0.44f): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedColor, hsv)
    hsv[1] = (hsv[1] * saturationScale).coerceIn(0f, 0.45f)
    hsv[2] = hsv[2].coerceIn(0.38f, 0.84f)
    return android.graphics.Color.HSVToColor(hsv)
}

/**
 * Derives a harmonised supporting palette directly from the user's seed so every theme color
 * gets the same multi-tone depth across cards, badges, gradients, and navigation highlights.
 */
internal fun accentAccents(seedColor: Int, dark: Boolean): AppAccents {
    val primaryAccent = Color(MaterialColors.getColorRoles(seedColor, !dark).accent)
    val plusRoles = MaterialColors.getColorRoles(shiftSeedHue(seedColor, 38f, 0.90f), !dark)
    val minusRoles = MaterialColors.getColorRoles(shiftSeedHue(seedColor, -38f, 0.92f), !dark)
    val baseAmber = if (dark) Color(0xFFE8BE7D) else Color(0xFFA9742E)
    val harmonizedAmber = androidx.compose.ui.graphics.lerp(baseAmber, primaryAccent, 0.10f)
    val baseTeal = if (dark) Color(0xFF66CED9) else Color(0xFF0F7F8C)
    val harmonizedTeal = androidx.compose.ui.graphics.lerp(baseTeal, primaryAccent, 0.10f)
    val success = if (dark) Color(0xFF7CD4B8) else Color(0xFF2B8A6E)
    return AppAccents(
        mint = Color(plusRoles.accent),
        amber = harmonizedAmber,
        rose = Color(minusRoles.accent),
        success = success,
        teal = harmonizedTeal
    )
}

// Read only in effects/draw, so animation frames don't recompose Markdown and entire lists.
private val LocalPageArrival = staticCompositionLocalOf<() -> Boolean> { { false } }

private val LightColors = lightColorScheme(
    primary = Color(0xFF6750A4), onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF29164A),
    secondary = Color(0xFF625B71), secondaryContainer = Color(0xFFE8DEF8),
    tertiary = Color(0xFF7D5260), onTertiary = Color.White,
    background = Color(0xFFF5F5F6), onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFDFDFD), onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFEAEAEB), onSurfaceVariant = Color(0xFF494B4F),
    outline = Color(0xFF76787D), outlineVariant = Color(0xFFDADCE0),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF36235F),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFCCC2DC), secondaryContainer = Color(0xFF4A4458),
    tertiary = Color(0xFFEFB8C8), onTertiary = Color(0xFF492532),
    background = Color(0xFF101113), onBackground = Color(0xFFECEEEF),
    surface = Color(0xFF17181B), onSurface = Color(0xFFECEEEF),
    surfaceVariant = Color(0xFF25262A), onSurfaceVariant = Color(0xFFC0C4C9),
    outline = Color(0xFF8C9098), outlineVariant = Color(0xFF3A3D44),
    error = Color(0xFFF2B8B5), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC)
)

internal fun themeColorScheme(seedColor: Int, dark: Boolean): ColorScheme {
    val roles = MaterialColors.getColorRoles(seedColor, !dark)
    val secondaryRoles = MaterialColors.getColorRoles(softenSeed(seedColor), !dark)
    val tertiaryRoles = MaterialColors.getColorRoles(shiftSeedHue(seedColor, 38f, 0.90f), !dark)
    val base = if (dark) DarkColors else LightColors
    val accent = Color(roles.accent)
    fun tinted(color: Color, amount: Float) = androidx.compose.ui.graphics.lerp(color, accent, amount)
    return base.copy(
        background = tinted(base.background, if (dark) .055f else .048f),
        onBackground = tinted(base.onBackground, if (dark) .04f else .05f),
        surface = tinted(base.surface, if (dark) .040f else .024f),
        onSurface = tinted(base.onSurface, if (dark) .04f else .05f),
        surfaceVariant = tinted(base.surfaceVariant, if (dark) .085f else .070f),
        onSurfaceVariant = tinted(base.onSurfaceVariant, if (dark) .08f else .10f),
        outline = tinted(base.outline, if (dark) .16f else .15f),
        outlineVariant = tinted(base.outlineVariant, if (dark) .16f else .14f),
        surfaceDim = tinted(if (dark) Color(0xFF101113) else Color(0xFFDCDDE0), if (dark) .05f else .055f),
        surfaceBright = tinted(if (dark) Color(0xFF34363B) else Color(0xFFFCFCFD), if (dark) .07f else .020f),
        surfaceContainerLowest = tinted(if (dark) Color(0xFF0C0D0F) else Color.White, if (dark) .03f else .012f),
        surfaceContainerLow = tinted(if (dark) Color(0xFF191B1E) else Color(0xFFF7F7F8), if (dark) .050f else .036f),
        surfaceContainer = tinted(if (dark) Color(0xFF202226) else Color(0xFFF0F0F2), if (dark) .062f else .050f),
        surfaceContainerHigh = tinted(if (dark) Color(0xFF282A2F) else Color(0xFFE9E9EC), if (dark) .075f else .065f),
        surfaceContainerHighest = tinted(if (dark) Color(0xFF313339) else Color(0xFFE2E2E6), if (dark) .090f else .080f),
        primary = Color(roles.accent), onPrimary = Color(roles.onAccent),
        primaryContainer = Color(roles.accentContainer), onPrimaryContainer = Color(roles.onAccentContainer),
        secondary = Color(secondaryRoles.accent), onSecondary = Color(secondaryRoles.onAccent),
        secondaryContainer = Color(secondaryRoles.accentContainer), onSecondaryContainer = Color(secondaryRoles.onAccentContainer),
        tertiary = Color(tertiaryRoles.accent), onTertiary = Color(tertiaryRoles.onAccent),
        tertiaryContainer = Color(tertiaryRoles.accentContainer), onTertiaryContainer = Color(tertiaryRoles.onAccentContainer),
        surfaceTint = Color(roles.accent), inversePrimary = Color(MaterialColors.getColorRoles(seedColor, dark).accent)
    )
}

private val AppTypography = Typography(
    displaySmall = TextStyle(fontSize = 35.sp, lineHeight = 43.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.35).sp, fontFeatureSettings = "tnum"),
    headlineLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.25).sp, fontFeatureSettings = "tnum"),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.18).sp, fontFeatureSettings = "tnum"),
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.12).sp),
    titleLarge = TextStyle(fontSize = 19.5.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.05).sp),
    titleMedium = TextStyle(fontSize = 16.5.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.8.sp, lineHeight = 23.5.sp),
    bodySmall = TextStyle(fontSize = 12.8.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 13.8.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .1.sp, fontFeatureSettings = "tnum"),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, letterSpacing = .18.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.5.sp, fontWeight = FontWeight.Medium, letterSpacing = .24.sp, fontFeatureSettings = "tnum")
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
    val accents = remember(activeSeed, dark) { accentAccents(activeSeed, dark) }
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

