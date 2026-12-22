@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.yiqiu.subjectivequiz.model.QuestionImage
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.*
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.*

internal object ImageSources {
    private val images = object : LinkedHashMap<String, QuestionImage>(64, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, QuestionImage>?) = size > 128
    }
    private val galleries = object : LinkedHashMap<String, List<QuestionImage>>(32, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<QuestionImage>>?) = size > 64
    }

    fun remember(image: QuestionImage) {
        synchronized(images) { images[image.localPath] = image }
    }

    fun rememberGallery(items: List<QuestionImage>) {
        if (items.isEmpty()) return
        val ordered = items.sortedBy { it.order }.distinctBy { it.localPath }
        synchronized(images) {
            ordered.forEach { images[it.localPath] = it }
            ordered.forEach { galleries[it.localPath] = ordered }
        }
    }

    fun find(context: Context, path: String): QuestionImage {
        synchronized(images) { images[path]?.let { return it } }
        var found: QuestionImage? = null
        fun visit(value: Any?) {
            when (value) {
                is JSONObject -> {
                    if (value.optString("localPath") == path) {
                        found = QuestionJsonCodec.parseImages(JSONArray().put(value)).firstOrNull()
                    }
                    value.keys().forEach { visit(value.opt(it)) }
                }
                is JSONArray -> for (i in 0 until value.length()) visit(value.opt(i))
            }
        }
        QuizDatabaseStore.readAllValues(context).values.filterIsInstance<String>().forEach { raw ->
            runCatching {
                if (raw.startsWith("{")) visit(JSONObject(raw))
                else if (raw.startsWith("[")) visit(JSONArray(raw))
            }
        }
        return found ?: QuestionImage(localPath = path)
    }

    fun galleryFor(context: Context, path: String): List<QuestionImage> {
        synchronized(images) {
            galleries[path]?.takeIf { list -> list.any { it.localPath == path } }?.let { return it }
        }
        return listOf(find(context, path))
    }
}

internal fun normalizeViewerRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

internal fun formatViewerZoomLabel(ratio: Float): String =
    String.format(Locale.US, "%.1f×", ratio.coerceAtLeast(0.1f))

internal fun formatViewerImageMeta(width: Int, height: Int, sizeBytes: Long, filterLabel: String? = null): String {
    val parts = mutableListOf<String>()
    if (width > 0 && height > 0) parts += "${width} × ${height}"
    if (sizeBytes > 0L) {
        parts += when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> "${(sizeBytes / 1024L).coerceAtLeast(1L)} KB"
            else -> "$sizeBytes B"
        }
    }
    if (!filterLabel.isNullOrBlank()) parts += filterLabel
    return parts.joinToString(" · ")
}

/**
 * Configures a true edge-to-edge, cutout-extending transparent Dialog window for full-screen
 * image inspection. Eliminates opaque status bars and supports smooth tap-to-immersive toggling.
 */
@Composable
internal fun ImmersiveImageWindowEffect() {
    EyeComfortWindowEffect()
    WindowMotionEffect(sheet = false)
    val view = LocalView.current
    val window = (view as? DialogWindowProvider)?.window
        ?: (view.parent as? DialogWindowProvider)?.window
        ?: (view.rootView as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevStatusColor = window?.statusBarColor
        val prevNavColor = window?.navigationBarColor
        val prevLightStatus = controller?.isAppearanceLightStatusBars
        val prevLightNav = controller?.isAppearanceLightNavigationBars
        val prevBehavior = controller?.systemBarsBehavior
        val prevCutoutMode = if (Build.VERSION.SDK_INT >= 28) window?.attributes?.layoutInDisplayCutoutMode else null
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setDimAmount(0f)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 29) {
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            window.attributes = window.attributes.apply {
                if (Build.VERSION.SDK_INT >= 28) {
                    layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                if (Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
            }
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (prevBehavior != null) controller?.systemBarsBehavior = prevBehavior
            if (prevLightStatus != null) controller?.isAppearanceLightStatusBars = prevLightStatus
            if (prevLightNav != null) controller?.isAppearanceLightNavigationBars = prevLightNav
            if (window != null) {
                if (prevStatusColor != null) window.statusBarColor = prevStatusColor
                if (prevNavColor != null) window.navigationBarColor = prevNavColor
                if (Build.VERSION.SDK_INT >= 28 && prevCutoutMode != null) {
                    window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = prevCutoutMode }
                }
            }
        }
    }
    SideEffect {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
internal fun OriginalImageViewer(path: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val effects = LocalEffects.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val gallery = remember(path) { ImageSources.galleryFor(context, path) }
    val initialIndex = remember(path, gallery) {
        gallery.indexOfFirst { it.localPath == path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { gallery.size })
    val activeImage = gallery.getOrElse(pagerState.currentPage) { ImageSources.find(context, path) }

    var controls by rememberSaveable { mutableStateOf(true) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val originalStates = remember { mutableStateMapOf<String, Boolean>() }
    val rotationStates = remember { mutableStateMapOf<String, Int>() }
    val ratioStates = remember { mutableStateMapOf<String, Float>() }
    val nativeRatioStates = remember { mutableStateMapOf<String, Float>() }
    val failureStates = remember { mutableStateMapOf<String, String>() }
    val viewRefs = remember { mutableStateMapOf<String, TiledPhotoView>() }

    val activeKey = activeImage.localPath
    val hasOriginal = remember(activeImage) {
        val orig = activeImage.originalPath
        !orig.isNullOrBlank() && orig != activeImage.localPath && File(orig).isFile
    }
    val showingOriginal = hasOriginal && (originalStates[activeKey] == true)
    val activeShownPath = if (showingOriginal) activeImage.originalPath ?: activeImage.localPath else activeImage.localPath
    val activeRotation = rotationStates[activeKey] ?: 0
    val activeRatio = ratioStates[activeShownPath] ?: 1f
    val activeNativeRatio = nativeRatioStates[activeShownPath] ?: 1f
    val activeFailure = failureStates[activeShownPath].orEmpty()

    var zoomBadgeVisible by remember { mutableStateOf(false) }
    var zoomBadgeToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(zoomBadgeToken) {
        if (zoomBadgeToken > 0) {
            zoomBadgeVisible = true
            delay(950L)
            zoomBadgeVisible = false
        }
    }

    // Smooth vertical pull-to-dismiss state
    val dismissThresholdPx = with(density) { 112.dp.toPx() }
    var pullOffsetPx by remember { mutableFloatStateOf(0f) }
    val pullRebound = remember { Animatable(0f) }
    val effectivePullPx = if (effects.duration(1) == 0) pullOffsetPx else pullOffsetPx + pullRebound.value
    val dismissProgress = (abs(effectivePullPx) / (dismissThresholdPx * 2.1f)).coerceIn(0f, 1f)
    val backdropAlpha = (1f - dismissProgress * 0.68f).coerceIn(0.24f, 1f)
    val contentScale = (1f - dismissProgress * 0.15f).coerceIn(0.84f, 1f)

    fun finishPull(shouldDismiss: Boolean) {
        if (shouldDismiss) {
            haptics.tick()
            onClose()
            return
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val start = pullOffsetPx
            pullOffsetPx = 0f
            if (effects.duration(1) == 0) {
                pullRebound.snapTo(0f)
            } else {
                pullRebound.snapTo(start)
                pullRebound.animateTo(0f, spring(dampingRatio = .82f, stiffness = 560f))
            }
        }
    }

    val motionDurationMs = effects.duration(230)
    val isZoomed = activeRatio > 1.03f
    val isNearNative = activeNativeRatio > 1.08f && abs(activeRatio - activeNativeRatio) / activeNativeRatio < 0.08f

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = true, decorFitsSystemWindows = false)
    ) {
        ImmersiveImageWindowEffect()
        BackHandler { onClose() }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF090B0E).copy(alpha = backdropAlpha))
                .testTag("immersive-image-viewer")
        ) {
            // Full-bleed image canvas (single or swipeable multi-image gallery)
            val renderPhoto: @Composable (QuestionImage, Boolean) -> Unit = { item, multiPage ->
                val itemOrigValid = !item.originalPath.isNullOrBlank() &&
                    item.originalPath != item.localPath &&
                    File(item.originalPath).isFile
                val itemUseOrig = itemOrigValid && (originalStates[item.localPath] == true)
                val shown = if (itemUseOrig) item.originalPath ?: item.localPath else item.localPath
                val rot = rotationStates[item.localPath] ?: 0
                var savedRatio by rememberSaveable(shown) { mutableFloatStateOf(1f) }
                var savedCx by rememberSaveable(shown) { mutableFloatStateOf(.5f) }
                var savedCy by rememberSaveable(shown) { mutableFloatStateOf(.5f) }

                key(shown) {
                    AndroidView(
                        factory = { ctx ->
                            TiledPhotoView(
                                context = ctx,
                                path = shown,
                                ratio = savedRatio,
                                centerX = savedCx,
                                centerY = savedCy,
                                userRotation = rot,
                                allowHorizontalParent = multiPage,
                                animDurationMs = motionDurationMs,
                                changed = { r, x, y, nativeR ->
                                    val prevR = savedRatio
                                    savedRatio = r
                                    savedCx = x
                                    savedCy = y
                                    ratioStates[shown] = r
                                    nativeRatioStates[shown] = nativeR
                                    if (abs(r - prevR) > 0.04f) {
                                        if (r > 1.08f && controls) controls = false
                                        if (r > 1.04f) zoomBadgeToken++
                                    }
                                },
                                tapped = {
                                    controls = !controls
                                    if (!controls) showInfo = false
                                },
                                failed = { msg -> failureStates[shown] = msg },
                                onPullDrag = { dy ->
                                    if (pullRebound.isRunning) {
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { pullRebound.snapTo(0f) }
                                    }
                                    pullOffsetPx = (pullOffsetPx + dy * 0.82f).coerceIn(-dismissThresholdPx * 2.8f, dismissThresholdPx * 2.8f)
                                },
                                onPullRelease = { velocityY ->
                                    val dismissed = abs(pullOffsetPx) >= dismissThresholdPx ||
                                        (abs(velocityY) > 1600f && abs(pullOffsetPx) > dismissThresholdPx * 0.35f)
                                    finishPull(dismissed)
                                }
                            ).also { viewRefs[shown] = it }
                        },
                        update = { photoView ->
                            photoView.setUserRotation(rot)
                            photoView.setAnimDurationMs(motionDurationMs)
                            photoView.setAllowHorizontalParent(multiPage)
                        },
                        onRelease = { photoView ->
                            if (viewRefs[shown] === photoView) viewRefs.remove(shown)
                            photoView.release()
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = effectivePullPx
                                scaleX = contentScale
                                scaleY = contentScale
                            }
                    )
                }
            }

            if (gallery.size <= 1) {
                renderPhoto(activeImage, false)
            } else {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isZoomed && abs(effectivePullPx) < 4f,
                    beyondBoundsPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    renderPhoto(gallery[page], true)
                }
            }

            val ctrlDur = effects.duration(AppMotion.state)
            val exitDur = effects.duration(AppMotion.exit)
            val hudAlpha = (1f - dismissProgress * 2.2f).coerceIn(0f, 1f)

            // Floating minimal top controls (NO opaque top bar, NO full-width darkening slab!)
            AnimatedVisibility(
                visible = controls && hudAlpha > 0.05f,
                enter = fadeIn(tween(ctrlDur)) + slideInVertically(tween(ctrlDur, easing = AppMotion.arrival)) { -it / 3 },
                exit = fadeOut(tween(exitDur)) + slideOutVertically(tween(exitDur)) { -it / 3 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = hudAlpha }
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    // Left: floating frosted circular close button
                    ViewerCircleAction(
                        icon = Icons.Default.Close,
                        contentDescription = "关闭图片",
                        onClick = { haptics.tick(); onClose() },
                        modifier = Modifier.align(Alignment.CenterStart).testTag("image-viewer-close")
                    )

                    // Center: multi-image page counter pill (only when gallery has > 1 image)
                    if (gallery.size > 1) {
                        Surface(
                            modifier = Modifier.align(Alignment.Center).testTag("image-viewer-counter"),
                            shape = AppButtonStyle.pillShape,
                            color = Color(0xFF12161E).copy(alpha = 0.78f),
                            shadowElevation = 6.dp,
                            border = BorderStroke(.85.dp, Color.White.copy(alpha = 0.22f))
                        ) {
                            Text(
                                "${pagerState.currentPage + 1} / ${gallery.size}",
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }

                    // Right: zoom ratio reset chip (when zoomed) + image info button
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isZoomed) {
                            Surface(
                                modifier = Modifier
                                    .clip(AppButtonStyle.pillShape)
                                    .clickable(role = Role.Button) {
                                        haptics.tick()
                                        viewRefs[activeShownPath]?.reset(native = false)
                                    },
                                shape = AppButtonStyle.pillShape,
                                color = Color(0xFF12161E).copy(alpha = 0.80f),
                                shadowElevation = 6.dp,
                                border = BorderStroke(.85.dp, Color.White.copy(alpha = 0.24f))
                            ) {
                                Text(
                                    formatViewerZoomLabel(activeRatio),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                        ViewerCircleAction(
                            icon = Icons.Default.Info,
                            contentDescription = "图片信息",
                            active = showInfo,
                            onClick = { haptics.tick(); showInfo = !showInfo },
                            modifier = Modifier.testTag("image-viewer-info")
                        )
                    }
                }
            }

            // Transient subtle zoom indicator when HUD is hidden during pinch/double-tap zoom
            AnimatedVisibility(
                visible = !controls && zoomBadgeVisible && isZoomed,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(240)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(top = 16.dp)
            ) {
                Surface(
                    shape = AppButtonStyle.pillShape,
                    color = Color(0xFF12161E).copy(alpha = 0.78f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(.8.dp, Color.White.copy(alpha = 0.20f))
                ) {
                    Text(
                        formatViewerZoomLabel(activeRatio),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }

            // Optional floating metadata pill right below top row
            AnimatedVisibility(
                visible = controls && showInfo && hudAlpha > 0.05f,
                enter = fadeIn(tween(ctrlDur)) + slideInVertically(tween(ctrlDur)) { -it / 4 },
                exit = fadeOut(tween(exitDur)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp)
            ) {
                val fileObj = remember(activeShownPath) { File(activeShownPath) }
                val metaText = remember(activeImage, activeShownPath, showingOriginal) {
                    val dims = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    runCatching { BitmapFactory.decodeFile(activeShownPath, dims) }
                    val w = if (dims.outWidth > 0) dims.outWidth else (activeImage.width ?: 0)
                    val h = if (dims.outHeight > 0) dims.outHeight else (activeImage.height ?: 0)
                    val bytes = fileObj.length().takeIf { it > 0L } ?: activeImage.sizeBytes
                    val mode = if (showingOriginal) "原始照片" else activeImage.scanFilter.label
                    formatViewerImageMeta(w, h, bytes, mode)
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF12161E).copy(alpha = 0.84f),
                    shadowElevation = 8.dp,
                    border = BorderStroke(.85.dp, Color.White.copy(alpha = 0.22f))
                ) {
                    Column(
                        Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (activeImage.sourceName.isNotBlank()) {
                            Text(
                                activeImage.sourceName,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            metaText.ifBlank { "本地图片" },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom floating frosted-glass dock (NO full-width darkening slab; puts actions cleanly under the thumb)
            AnimatedVisibility(
                visible = controls && hudAlpha > 0.05f,
                enter = fadeIn(tween(ctrlDur)) + slideInVertically(tween(ctrlDur, easing = AppMotion.arrival)) { it / 2 },
                exit = fadeOut(tween(exitDur)) + slideOutVertically(tween(exitDur)) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = hudAlpha }
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeFailure.isNotBlank()) {
                        Surface(
                            shape = AppButtonStyle.pillShape,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f),
                            shadowElevation = 6.dp
                        ) {
                            Text(
                                activeFailure,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }

                    // Segmented Scan <-> Original switcher floating cleanly above the main dock
                    if (hasOriginal) {
                        Surface(
                            modifier = Modifier.testTag("image-viewer-source-toggle"),
                            shape = AppButtonStyle.pillShape,
                            color = Color(0xFF12161E).copy(alpha = 0.82f),
                            shadowElevation = 8.dp,
                            border = BorderStroke(.85.dp, Color.White.copy(alpha = 0.20f))
                        ) {
                            Row(
                                Modifier.padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ViewerSegmentChip(
                                    label = "扫描件",
                                    icon = Icons.Default.DocumentScanner,
                                    selected = !showingOriginal,
                                    onClick = {
                                        if (showingOriginal) {
                                            haptics.tick()
                                            originalStates[activeKey] = false
                                        }
                                    }
                                )
                                ViewerSegmentChip(
                                    label = "原图",
                                    icon = Icons.Default.Photo,
                                    selected = showingOriginal,
                                    onClick = {
                                        if (!showingOriginal) {
                                            haptics.tick()
                                            originalStates[activeKey] = true
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Main compact floating glass dock
                    Surface(
                        modifier = Modifier.testTag("image-viewer-dock"),
                        shape = AppButtonStyle.pillShape,
                        color = Color(0xFF12161E).copy(alpha = 0.84f),
                        shadowElevation = 10.dp,
                        border = BorderStroke(.85.dp, Color.White.copy(alpha = 0.22f))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewerDockAction(
                                icon = Icons.Default.FitScreen,
                                label = "适屏",
                                active = !isZoomed,
                                onClick = {
                                    haptics.tick()
                                    viewRefs[activeShownPath]?.reset(native = false)
                                }
                            )
                            ViewerDockAction(
                                icon = Icons.Default.ZoomIn,
                                label = "1:1",
                                active = isNearNative,
                                onClick = {
                                    haptics.tick()
                                    viewRefs[activeShownPath]?.reset(native = !isNearNative)
                                }
                            )
                            ViewerDockAction(
                                icon = Icons.Default.RotateRight,
                                label = if (activeRotation == 0) "旋转" else "${activeRotation}°",
                                active = activeRotation != 0,
                                onClick = {
                                    haptics.tick()
                                    val nextRot = normalizeViewerRotation(activeRotation + 90)
                                    rotationStates[activeKey] = nextRot
                                    viewRefs[activeShownPath]?.setUserRotation(nextRot)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerCircleAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val dur = LocalEffects.current.duration(AppMotion.state)
    val bg by animateColorAsState(
        if (active) Color.White else Color(0xFF12161E).copy(alpha = 0.78f),
        tween(dur),
        label = "看图圆钮底色"
    )
    val fg by animateColorAsState(
        if (active) Color(0xFF101318) else Color.White,
        tween(dur),
        label = "看图圆钮图标"
    )
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = bg,
        shadowElevation = 6.dp,
        border = BorderStroke(.9.dp, if (active) Color.White else Color.White.copy(alpha = 0.24f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = fg)
        }
    }
}

@Composable
private fun ViewerDockAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        if (active) Color.White.copy(alpha = 0.18f) else Color.Transparent,
        tween(LocalEffects.current.duration(AppMotion.state)),
        label = "底栏按钮底色"
    )
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .clip(AppButtonStyle.pillShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        shape = AppButtonStyle.pillShape,
        color = bg
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = Color.White)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ViewerSegmentChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        if (selected) Color.White else Color.Transparent,
        tween(LocalEffects.current.duration(AppMotion.state)),
        label = "原图切换底色"
    )
    val fg by animateColorAsState(
        if (selected) Color(0xFF101318) else Color.White.copy(alpha = 0.86f),
        tween(LocalEffects.current.duration(AppMotion.state)),
        label = "原图切换文字"
    )
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .clip(AppButtonStyle.pillShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        shape = AppButtonStyle.pillShape,
        color = bg
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = fg)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

/**
 * Lossless tiled photo view backed by BitmapRegionDecoder with:
 * - Instant low-res preview bitmap under tiles (zero black flash)
 * - Smooth animated double-tap zoom & reset
 * - Inertial fling panning when zoomed in
 * - Non-destructive 90-degree viewer rotation
 * - Pull-down-to-dismiss gesture & HorizontalPager handoff when at fit scale
 */
internal class TiledPhotoView(
    context: Context,
    path: String,
    private var ratio: Float,
    private var centerX: Float,
    private var centerY: Float,
    private var userRotation: Int = 0,
    private var allowHorizontalParent: Boolean = false,
    private var animDurationMs: Int = 230,
    val changed: (Float, Float, Float, Float) -> Unit,
    val tapped: () -> Unit,
    val failed: (String) -> Unit,
    val onPullDrag: (Float) -> Unit = {},
    val onPullRelease: (Float) -> Unit = {}
) : View(context) {
    private var decoder: BitmapRegionDecoder? = null
    private var previewBitmap: Bitmap? = null
    private var sw = 1
    private var sh = 1
    private var exifCode = 1
    private val orientation = Matrix()
    private var oriented = RectF(0f, 0f, 1f, 1f)
    private var fit = 1f
    private val transform = Matrix()
    private val inverse = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val executor = Executors.newSingleThreadExecutor()
    private val pending = mutableSetOf<String>()
    private val failedTiles = mutableSetOf<String>()
    private var closed = false
    private val tiles = LinkedHashMap<String, Bitmap>(32, .75f, true)
    private var bytes = 0
    private val limit = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(32L * 1024 * 1024)

    private var zoomAnimator: ValueAnimator? = null
    private val scroller = OverScroller(context)
    private var lastFlingX = 0
    private var lastFlingY = 0
    private var pullingToDismiss = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var lastTouchY = 0f
    private var dragAxisDecided = false
    private var velocityTracker: VelocityTracker? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private val scaleGesture = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            cancelAnimations()
            if (pullingToDismiss) {
                pullingToDismiss = false
                onPullRelease(0f)
            }
            return true
        }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom(d.scaleFactor, d.focusX, d.focusY)
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            if (!scroller.isFinished) scroller.forceFinished(true)
            return true
        }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            tapped()
            return true
        }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (decoder == null && previewBitmap == null) return true
            if (abs(ratio - 1f) > 0.05f) {
                animateTo(1f, 0.5f, 0.5f)
            } else {
                val targetRatio = max(2.6f, (1f / fit).coerceAtMost(4.2f)).coerceAtMost(max(8f, 1f / fit))
                val targetCx = centerX + (e.x - width / 2f) * (1f / (ratio * fit) - 1f / (targetRatio * fit)) / oriented.width()
                val targetCy = centerY + (e.y - height / 2f) * (1f / (ratio * fit) - 1f / (targetRatio * fit)) / oriented.height()
                animateTo(targetRatio, targetCx, targetCy)
            }
            return true
        }
        override fun onScroll(e: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (pullingToDismiss || scaleGesture.isInProgress) return false
            if (ratio <= 1.02f) return false
            val denomW = fit * ratio * oriented.width()
            val denomH = fit * ratio * oriented.height()
            if (denomW > 0f && denomH > 0f) {
                centerX += dx / denomW
                centerY += dy / denomH
                clamp()
                emit()
            }
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (pullingToDismiss || scaleGesture.isInProgress || ratio <= 1.02f) return false
            val contentW = (oriented.width() * fit * ratio).toInt()
            val contentH = (oriented.height() * fit * ratio).toInt()
            val maxScrollX = max(0, (contentW - width) / 2)
            val maxScrollY = max(0, (contentH - height) / 2)
            if (maxScrollX == 0 && maxScrollY == 0) return false
            lastFlingX = ((centerX - 0.5f) * contentW).toInt()
            lastFlingY = ((centerY - 0.5f) * contentH).toInt()
            scroller.forceFinished(true)
            scroller.fling(
                lastFlingX, lastFlingY,
                (-vx).toInt(), (-vy).toInt(),
                -maxScrollX, maxScrollX,
                -maxScrollY, maxScrollY
            )
            postInvalidateOnAnimation()
            return true
        }
    })

    init {
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        contentDescription = "原图查看，可双指缩放、拖动和下滑关闭"
        executor.execute {
            try {
                val exif = runCatching {
                    android.media.ExifInterface(path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
                }.getOrDefault(1)
                // Decode a fast low-res preview first (raw orientation; transform handles EXIF + user rotation).
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var preSample = 1
                val maxSide = max(bounds.outWidth, bounds.outHeight)
                while (maxSide > 0 && maxSide / preSample > 1080) preSample *= 2
                val fastPreview = runCatching {
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                        inSampleSize = preSample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    })
                }.getOrNull()
                @Suppress("DEPRECATION")
                val d = runCatching { BitmapRegionDecoder.newInstance(path, false) }.getOrNull()
                if (d == null && fastPreview == null) error("图片无法读取")
                post {
                    if (closed) {
                        d?.recycle()
                        fastPreview?.recycle()
                        return@post
                    }
                    decoder = d
                    previewBitmap = fastPreview
                    sw = d?.width ?: bounds.outWidth.coerceAtLeast(1)
                    sh = d?.height ?: bounds.outHeight.coerceAtLeast(1)
                    exifCode = exif
                    rebuildOrientation()
                    emit()
                }
            } catch (e: Exception) {
                post { failed("图片无法读取：${e.message.orEmpty()}") }
            }
        }
    }

    fun setUserRotation(degrees: Int) {
        val normalized = normalizeViewerRotation(degrees)
        if (normalized == userRotation) return
        userRotation = normalized
        if (decoder != null || previewBitmap != null) {
            cancelAnimations()
            rebuildOrientation()
            ratio = 1f
            centerX = 0.5f
            centerY = 0.5f
            emit()
        }
    }

    fun setAnimDurationMs(ms: Int) {
        animDurationMs = ms
    }

    fun setAllowHorizontalParent(allow: Boolean) {
        allowHorizontalParent = allow
    }

    private fun rebuildOrientation() {
        orientation.reset()
        when (exifCode) {
            2 -> orientation.setScale(-1f, 1f)
            3 -> orientation.setRotate(180f)
            4 -> orientation.setScale(1f, -1f)
            5 -> { orientation.setRotate(90f); orientation.postScale(-1f, 1f) }
            6 -> orientation.setRotate(90f)
            7 -> { orientation.setRotate(270f); orientation.postScale(-1f, 1f) }
            8 -> orientation.setRotate(270f)
        }
        if (userRotation != 0) orientation.postRotate(userRotation.toFloat())
        oriented = RectF(0f, 0f, sw.toFloat(), sh.toFloat())
        orientation.mapRect(oriented)
        orientation.postTranslate(-oriented.left, -oriented.top)
        oriented.offsetTo(0f, 0f)
    }

    fun reset(native: Boolean) {
        if (decoder == null && previewBitmap == null) return
        updateFit()
        val target = if (native) (1f / fit).coerceAtLeast(1f) else 1f
        animateTo(target, 0.5f, 0.5f)
    }

    private fun cancelAnimations() {
        zoomAnimator?.cancel()
        zoomAnimator = null
        if (!scroller.isFinished) scroller.forceFinished(true)
    }

    private fun animateTo(targetRatio: Float, targetCx: Float, targetCy: Float) {
        cancelAnimations()
        updateFit()
        val clampedRatio = targetRatio.coerceIn(min(1f, 1f / fit), max(8f, 1f / fit))
        val hx = min(.5f, width / (2f * fit * clampedRatio * oriented.width()).coerceAtLeast(1f))
        val hy = min(.5f, height / (2f * fit * clampedRatio * oriented.height()).coerceAtLeast(1f))
        val clampedCx = targetCx.coerceIn(hx, 1f - hx)
        val clampedCy = targetCy.coerceIn(hy, 1f - hy)

        if (animDurationMs <= 0) {
            ratio = clampedRatio
            centerX = clampedCx
            centerY = clampedCy
            clamp()
            emit()
            return
        }
        val startR = ratio
        val startX = centerX
        val startY = centerY
        zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = animDurationMs.toLong()
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                ratio = startR + (clampedRatio - startR) * t
                centerX = startX + (clampedCx - startX) * t
                centerY = startY + (clampedCy - startY) * t
                clamp()
                emit()
            }
            start()
        }
    }

    private fun zoom(factor: Float, x: Float, y: Float) {
        if (decoder == null && previewBitmap == null) return
        updateFit()
        val old = ratio
        ratio = (ratio * factor).coerceIn(min(1f, 1f / fit), max(8f, 1f / fit))
        centerX += (x - width / 2f) * (1f / (old * fit) - 1f / (ratio * fit)) / oriented.width()
        centerY += (y - height / 2f) * (1f / (old * fit) - 1f / (ratio * fit)) / oriented.height()
        clamp()
        emit()
    }

    private fun updateFit() {
        if (width > 0 && height > 0 && oriented.width() > 0f && oriented.height() > 0f) {
            fit = min(width / oriented.width(), height / oriented.height())
        }
    }

    private fun clamp() {
        if (fit <= 0f || oriented.width() <= 0f || oriented.height() <= 0f) return
        val hx = min(.5f, width / (2f * fit * ratio * oriented.width()))
        val hy = min(.5f, height / (2f * fit * ratio * oriented.height()))
        centerX = centerX.coerceIn(hx, 1f - hx)
        centerY = centerY.coerceIn(hy, 1f - hy)
    }

    private fun emit() {
        updateFit()
        val nativeRatio = if (fit > 0f) 1f / fit else 1f
        changed(ratio, centerX, centerY, nativeRatio)
        invalidate()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val contentW = oriented.width() * fit * ratio
            val contentH = oriented.height() * fit * ratio
            if (contentW > 0f && contentH > 0f) {
                val dx = scroller.currX - lastFlingX
                val dy = scroller.currY - lastFlingY
                lastFlingX = scroller.currX
                lastFlingY = scroller.currY
                centerX += dx / contentW
                centerY += dy / contentH
                clamp()
                emit()
            }
            postInvalidateOnAnimation()
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = e.x
                touchDownY = e.y
                lastTouchY = e.y
                dragAxisDecided = false
                pullingToDismiss = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(e) }
                // Allow parent pager to intercept until we know gesture direction at fit scale
                parent?.requestDisallowInterceptTouchEvent(ratio > 1.02f || !allowHorizontalParent)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                dragAxisDecided = true
                if (pullingToDismiss) {
                    pullingToDismiss = false
                    onPullRelease(0f)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(e)
                if (e.pointerCount == 1 && !scaleGesture.isInProgress && ratio <= 1.02f) {
                    val totalDx = e.x - touchDownX
                    val totalDy = e.y - touchDownY
                    if (!dragAxisDecided && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                        dragAxisDecided = true
                        if (abs(totalDy) > abs(totalDx) * 1.15f) {
                            pullingToDismiss = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                        } else if (allowHorizontalParent) {
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    if (pullingToDismiss) {
                        val stepDy = e.y - lastTouchY
                        lastTouchY = e.y
                        onPullDrag(stepDy)
                        return true
                    }
                } else if (ratio > 1.02f) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                lastTouchY = e.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(e)
                velocityTracker?.computeCurrentVelocity(1000)
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                if (pullingToDismiss) {
                    pullingToDismiss = false
                    onPullRelease(if (e.actionMasked == MotionEvent.ACTION_UP) vy else 0f)
                    return true
                }
            }
        }
        scaleGesture.onTouchEvent(e)
        gestures.onTouchEvent(e)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = decoder
        val fallback = previewBitmap
        if (d == null && fallback == null) return
        updateFit()
        if (fit <= 0f) return
        clamp()

        transform.set(orientation)
        transform.postScale(fit * ratio, fit * ratio)
        transform.postTranslate(
            width / 2f - centerX * oriented.width() * fit * ratio,
            height / 2f - centerY * oriented.height() * fit * ratio
        )
        transform.invert(inverse)
        val visible = RectF(0f, 0f, width.toFloat(), height.toFloat())
        inverse.mapRect(visible)
        if (!visible.intersect(0f, 0f, sw.toFloat(), sh.toFloat())) return

        canvas.save()
        canvas.concat(transform)
        // Always draw the low-res preview underneath so tiles appear seamlessly without black flicker.
        if (fallback != null && !fallback.isRecycled) {
            canvas.drawBitmap(fallback, null, RectF(0f, 0f, sw.toFloat(), sh.toFloat()), paint)
        }
        if (d != null) {
            var sample = 1
            while (sample * 2 * fit * ratio < 1f) sample *= 2
            val step = 512 * sample
            for (y in (visible.top.toInt() / step) * step until ceil(visible.bottom).toInt() step step) {
                for (x in (visible.left.toInt() / step) * step until ceil(visible.right).toInt() step step) {
                    val rect = Rect(x, y, min(sw, x + step), min(sh, y + step))
                    val key = "$sample:$x:$y"
                    val b = tiles[key]
                    if (b != null) {
                        canvas.drawBitmap(b, null, RectF(rect), paint)
                    } else if (key !in failedTiles && pending.add(key)) {
                        executor.execute {
                            val bitmap = runCatching {
                                d.decodeRegion(
                                    rect,
                                    BitmapFactory.Options().apply {
                                        inSampleSize = sample
                                        inPreferredConfig = Bitmap.Config.ARGB_8888
                                    }
                                )
                            }.getOrNull()
                            post {
                                pending.remove(key)
                                if (bitmap == null) {
                                    failedTiles.add(key)
                                    if (fallback == null) failed("部分图片区域无法读取")
                                }
                                if (closed) {
                                    bitmap?.recycle()
                                    return@post
                                }
                                if (bitmap != null) {
                                    tiles.put(key, bitmap)?.let {
                                        bytes -= it.byteCount
                                        it.recycle()
                                    }
                                    bytes += bitmap.byteCount
                                    while (bytes > limit && tiles.size > 1) {
                                        val first = tiles.entries.iterator()
                                        val item = first.next()
                                        bytes -= item.value.byteCount
                                        item.value.recycle()
                                        first.remove()
                                    }
                                }
                                invalidate()
                            }
                        }
                    }
                }
            }
        }
        canvas.restore()
    }

    fun release() {
        closed = true
        cancelAnimations()
        velocityTracker?.recycle()
        velocityTracker = null
        executor.execute {
            decoder?.recycle()
            decoder = null
        }
        executor.shutdown()
        previewBitmap?.recycle()
        previewBitmap = null
        tiles.values.forEach { it.recycle() }
        tiles.clear()
    }
}
