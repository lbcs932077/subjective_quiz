package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.ProfileBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Only the wallpaper is sampled. Foreground text and retired pages never enter the shader. */
internal data class GlassBackdrop(val bitmap: Bitmap, val viewport: IntSize, val origin: Offset)
internal val LocalGlassState = staticCompositionLocalOf<GlassBackdrop?> { null }

internal fun photoOverlayColor(dark: Boolean): Int =
    (if (dark) Color.Black.copy(alpha = .60f) else Color.White.copy(alpha = .56f)).toArgb()

@Composable
internal fun GlassScene(
    modifier: Modifier = Modifier,
    background: ProfileBackground = ProfileBackground.Default,
    content: @Composable BoxScope.() -> Unit
) {
    val dark = LocalDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val top = if (background is ProfileBackground.Preset) palette(background.id, dark).first else scheme.background
    val bottom = if (background is ProfileBackground.Preset) palette(background.id, dark).second else scheme.surfaceVariant
    val bitmap by produceState<Bitmap?>(null, background, dark, viewport, top, bottom, scheme.primary) {
        if (viewport.width > 0 && viewport.height > 0) {
            value = withContext(Dispatchers.Default) { rasterBackground(background, viewport, top.toArgb(), bottom.toArgb(), dark, scheme.primary.toArgb()) }
        }
    }
    Box(modifier.background(scheme.background).onSizeChanged { viewport = it }.onGloballyPositioned { origin = it.positionInRoot() }) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        CompositionLocalProvider(LocalGlassState provides bitmap?.let { GlassBackdrop(it, viewport, origin) }) {
            // Text outside cards also needs a predictable contrast over arbitrary photos.
            val photoColors = if (background is ProfileBackground.Image) scheme.copy(onSurfaceVariant = scheme.onSurface) else scheme
            MaterialTheme(colorScheme = photoColors) { content() }
        }
    }
}

private fun rotateHue(color: Int, degrees: Float): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color, hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    hsv[1] = (hsv[1].coerceAtLeast(.28f) * .82f).coerceIn(.28f, .62f)
    hsv[2] = if (android.graphics.Color.luminance(color) > .5f) .58f else .80f
    return android.graphics.Color.HSVToColor(hsv)
}

private fun rasterBackground(background: ProfileBackground, viewport: IntSize, top: Int, bottom: Int, dark: Boolean, accent: Int): Bitmap {
    val scale = min(1f, 1920f / max(viewport.width, viewport.height))
    val width = max(1, (viewport.width * scale).roundToInt())
    val height = max(1, (viewport.height * scale).roundToInt())
    val raster = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(raster)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = LinearGradient(0f, 0f, width.toFloat() * .62f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    fun bloom(centerX: Float, centerY: Float, radius: Float, color: Int, alpha: Int) {
        paint.shader = android.graphics.RadialGradient(centerX, centerY, radius,
            android.graphics.Color.argb(alpha, android.graphics.Color.red(color), android.graphics.Color.green(color), android.graphics.Color.blue(color)),
            android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    if (background !is ProfileBackground.Image) {
        // Layered, low-frequency light: a cool top-left wash, an accent bloom and a
        // complementary counter-light at the bottom. It stays static so glass sampling
        // and long reading sessions remain cheap.
        bloom(width * .06f, height * .02f, width * 1.02f,
            if (dark) android.graphics.Color.WHITE else android.graphics.Color.WHITE, if (dark) 8 else 24)
        bloom(width * .96f, -height * .04f, width * 1.18f, accent, if (dark) 20 else 34)
        bloom(width * -.08f, height * .72f, width * .95f, rotateHue(accent, 268f), if (dark) 16 else 24)
        bloom(width * .56f, height * 1.06f, width * .88f, rotateHue(accent, 74f), if (dark) 10 else 18)
        paint.shader = LinearGradient(0f, height * .56f, 0f, height.toFloat(),
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.argb(if (dark) 34 else 10, 0, 0, 0), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
    if (background is ProfileBackground.Image) {
        val source = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(background.localPath, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 1920) sample *= 2
            BitmapFactory.decodeFile(background.localPath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
        source?.let {
            val cropScale = max(width.toFloat() / it.width, height.toFloat() / it.height)
            val drawWidth = it.width * cropScale
            val drawHeight = it.height * cropScale
            paint.shader = null
            canvas.drawBitmap(it, null, android.graphics.RectF((width - drawWidth) / 2, (height - drawHeight) / 2, (width + drawWidth) / 2, (height + drawHeight) / 2), paint)
            canvas.drawColor(photoOverlayColor(dark))
            it.recycle()
        }
        // Keep the same accent atmosphere over a personal photo, just quieter.
        bloom(width * .94f, -height * .04f, width * 1.1f, accent, if (dark) 12 else 16)
        bloom(width * -.06f, height * .78f, width * .9f, rotateHue(accent, 268f), if (dark) 8 else 12)
    }
    return raster
}

@Composable
internal fun Modifier.liquidGlass(shape: Shape, tint: Color, depth: Dp = 5.dp): Modifier {
    val backdrop = LocalGlassState.current
    val enabled = LocalEffects.current.nativeGlass
    val dark = LocalDarkTheme.current
    var position by remember { mutableStateOf(Offset.Zero) }
    // API-specific objects are created only on supported devices, outside draw callbacks.
    val renderer = remember(backdrop, enabled) { if (enabled && backdrop != null) NativeGlassRenderer(backdrop) else null }
    return onGloballyPositioned { position = it.positionInRoot() }.clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val radius = when (outline) {
            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
            else -> 0f
        }
        val border = Paint().apply {
            isAntiAlias = true
            color = Color.White.copy(alpha = if (dark) .10f else .42f).toArgb()
            style = Paint.Style.STROKE
            strokeWidth = .8.dp.toPx()
        }
        onDrawBehind {
            if (renderer != null && backdrop != null) {
                renderer.draw(drawContext.canvas.nativeCanvas, size.width, size.height, position - backdrop.origin, radius, depth.toPx(), tint)
            } else {
                drawRect(Brush.verticalGradient(listOf(
                    tint.copy(alpha = max(.94f, tint.alpha)),
                    tint.copy(alpha = max(.82f, tint.alpha))
                )))
            }
            // Static edge light stays crisp; no blur is applied to the foreground.
            drawContext.canvas.nativeCanvas.drawRoundRect(.5.dp.toPx(), .5.dp.toPx(), size.width - .5.dp.toPx(), size.height - .5.dp.toPx(), radius, radius, border)
        }
    }
}

@RequiresApi(33)
private class NativeGlassRenderer(backdrop: GlassBackdrop) {
    private val shader = RuntimeShader(SOURCE)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        val bitmap = BitmapShader(backdrop.bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        bitmap.setLocalMatrix(Matrix().apply { setScale(backdrop.viewport.width.toFloat() / backdrop.bitmap.width, backdrop.viewport.height.toFloat() / backdrop.bitmap.height) })
        shader.setInputShader("wallpaper", bitmap)
        paint.shader = shader
    }
    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, origin: Offset, radius: Float, depth: Float, tint: Color) {
        shader.setFloatUniform("bounds", width, height)
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("depth", depth)
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        canvas.drawRect(0f, 0f, width, height, paint)
    }
    companion object {
        private const val SOURCE = """
            uniform shader wallpaper;
            uniform float2 bounds;
            uniform float2 origin;
            uniform float radius;
            uniform float depth;
            uniform float4 tint;
            half4 main(float2 xy) {
                float2 centered = xy - bounds * 0.5;
                float2 core = max(bounds * 0.5 - radius, float2(0.0));
                float2 q = abs(centered) - core;
                float sdf = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
                float rim = 1.0 - smoothstep(0.0, depth, max(-sdf, 0.0));
                float2 v = centered - clamp(centered, -core, core);
                float2 normal = v / max(length(v), 0.001);
                float2 sampleAt = origin + xy - normal * rim * rim * depth * 0.3;
                half4 background = wallpaper.eval(sampleAt);
                float fringe = rim * rim * 0.65;
                float3 color = float3(wallpaper.eval(sampleAt + normal * fringe).r, background.g, wallpaper.eval(sampleAt - normal * fringe).b);
                color = mix(color, tint.rgb, tint.a);
                float light = pow(rim, 5.0) * (0.02 + 0.06 * max(dot(normal, normalize(float2(-0.6, -0.8))), 0.0));
                float shade = pow(rim, 3.0) * max(dot(normal, normalize(float2(0.6, 0.8))), 0.0) * 0.025;
                color = color * (1.0 - shade) + (1.0 - color) * light;
                return half4(color, 1.0);
            }
        """
    }
}
