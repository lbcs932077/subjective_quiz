package com.yiqiu.subjectivequiz.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.yiqiu.subjectivequiz.image.ImageProcessor
import com.yiqiu.subjectivequiz.image.RectangleSelection
import com.yiqiu.subjectivequiz.model.DemoireMode
import com.yiqiu.subjectivequiz.model.QuestionImage
import com.yiqiu.subjectivequiz.model.ScanFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScanScreen(uri: Uri, onCancel: () -> Unit, onComplete: (QuestionImage) -> Unit, originalPath:String?=null, recipe:String?=null,retainOriginal:Boolean=true) {
    key(uri) { ScanScreenContent(uri, onCancel, onComplete,originalPath,recipe,retainOriginal) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScanScreenContent(uri: Uri, onCancel: () -> Unit, onComplete: (QuestionImage) -> Unit,originalPath:String?,recipe:String?,retainOriginal:Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalAppHaptics.current
    val accents = LocalAppAccents.current
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var corners by rememberSaveable(uri, stateSaver = CornersSaver) { mutableStateOf(ImageProcessor.fullFrameNormalized()) }
    var initialized by rememberSaveable(uri) { mutableStateOf(false) }
    var scan by rememberSaveable { mutableStateOf(true) }
    var filter by rememberSaveable { mutableStateOf(ScanFilter.BLACK_WHITE) }
    var demoire by rememberSaveable { mutableStateOf(DemoireMode.OFF) }
    var compareOriginal by remember { mutableStateOf(false) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("正在载入图片…") }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }
    var previewBusy by remember { mutableStateOf(true) }
    BackHandler { if (!saving) onCancel() }

    val needsProcessing = filter != ScanFilter.ORIGINAL || demoire != DemoireMode.OFF

    fun redetect() {
        val b = bitmap ?: return
        busy = true; message = "正在重新识别…"
        scope.launch {
            val found = withContext(Dispatchers.Default) { ImageProcessor.detect(b) }
            corners = RectangleSelection.from(found).corners()
            busy = false
            message = if (found == ImageProcessor.fullFrameNormalized()) "未识别到边缘，请拖动裁剪矩形" else "请拖动矩形的角、边或内部调整"
        }
    }

    LaunchedEffect(uri) {
        if(!initialized && recipe!=null) {
            val j=org.json.JSONObject(recipe)
            scan=j.optBoolean("scan",true)
            filter=ScanFilter.valueOf(j.getString("filter"))
            demoire=DemoireMode.fromNameOrDefault(j.optString("demoire"))
            rotation=j.optInt("rotation")
            val a=j.getJSONArray("corners");corners=(0..3).map {com.yiqiu.subjectivequiz.image.NormalizedPoint(a.getJSONObject(it).getDouble("x").toFloat(),a.getJSONObject(it).getDouble("y").toFloat())};initialized=true
        }
        busy = true
        message = "正在载入图片…"
        val loaded = runCatching { withContext(Dispatchers.IO) {
            var source = ImageProcessor.load(context, uri, ImageProcessor.WORKING_MAX_SIDE)
            repeat(rotation % 4) { val rotated = rotate90(source); if (rotated !== source) source.recycle(); source = rotated }
            source
        } }.getOrNull()
        if (loaded == null) {
            bitmap = null
            message = "图片无法读取"
            busy = false
            return@LaunchedEffect
        }
        bitmap = loaded
        if (initialized) {
            message = "已恢复图片调整"
        } else if (scan) {
            message = "正在识别纸张边缘…"
            val found = withContext(Dispatchers.Default) { ImageProcessor.detect(loaded) }
            corners = RectangleSelection.from(found).corners()
            message = if (found == ImageProcessor.fullFrameNormalized()) "未识别到边缘，已选中整张图片" else "已自动选中矩形区域，可拖动调整"
        } else {
            corners = ImageProcessor.fullFrameNormalized()
            message = "拖动矩形裁剪，也可旋转后再调整"
        }
        initialized = true
        busy = false
    }

    LaunchedEffect(bitmap, filter, demoire, scan) {
        val source = bitmap
        if (source == null || !needsProcessing) {
            preview = null
            previewBusy = false
            compareOriginal = false
            return@LaunchedEffect
        }
        previewBusy = true
        val result = runCatching {
            withContext(Dispatchers.Default) {
                ImageProcessor.applyProcessing(source, filter, demoire)
            }
        }
        result.onSuccess { preview = it }.onFailure { message = "预览失败：${it.message}" }
        previewBusy = false
    }

    fun saveImage() {
        val prepared = if (!needsProcessing) bitmap else preview
        if (prepared == null || previewBusy || saving) return
        saving = true
        val saveCorners = corners.toList()
        val saveScan = scan
        val saveFilter = filter
        val saveDemoire = demoire
        scope.launch {
            val result = runCatching {
                val recipeJson = org.json.JSONObject()
                    .put("scan", saveScan)
                    .put("filter", saveFilter.name)
                    .put("demoire", saveDemoire.name)
                    .put("rotation", rotation % 4)
                    .put("corners", org.json.JSONArray().apply {
                        saveCorners.forEach { put(org.json.JSONObject().put("x", it.x).put("y", it.y)) }
                    })
                    .toString()
                withContext(Dispatchers.Default) {
                    ImageProcessor.savePrepared(
                        context = context,
                        uri = uri,
                        prepared = prepared,
                        corners = saveCorners,
                        scan = saveScan,
                        filter = saveFilter,
                        originalPath = originalPath,
                        editRecipe = recipeJson,
                        retainOriginal = retainOriginal,
                        demoire = saveDemoire
                    )
                }
            }
            result.onSuccess(onComplete).onFailure { message = "处理失败：${it.message}"; saving = false }
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        AppTopBar(if (scan) "扫描处理" else "普通图片", onCancel, backLabel = "取消", backEnabled = !saving)
    }, bottomBar = {
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            AppButton(
                enabled = !busy && !previewBusy && !saving && bitmap != null && (!needsProcessing || preview != null),
                onClick = ::saveImage,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(if (busy || previewBusy || saving) "处理中…" else "确认使用")
            }
        }
    }) { pad ->
        BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
        val imageHeight = (maxHeight * 0.44f).coerceAtLeast(200.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true to "扫描处理", false to "普通图片").forEachIndexed { i, (v, label) ->
                    SegmentedButton(enabled = !busy && !saving && bitmap != null, selected = scan == v, onClick = {
                        if (scan != v) {
                            haptics.tick()
                            scan = v
                            if (v) { filter = ScanFilter.BLACK_WHITE; redetect() }
                            else { filter = ScanFilter.ORIGINAL }
                        }
                    }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            Text("矩形裁剪 · 拖动四角、边线或框内区域", style = MaterialTheme.typography.titleSmall)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.fillMaxWidth().height(imageHeight).clip(RoundedCornerShape(18.dp)).background(Color.Black)) {
                val shown = if (compareOriginal) bitmap else (preview ?: bitmap)
                if (shown != null) RectangleEditor(shown, corners, !busy && !saving) { corners = it }
                else CircularProgressIndicator(Modifier.align(Alignment.Center).padding(40.dp))

                if (needsProcessing && preview != null && !busy) {
                    val compareBg = if (compareOriginal) Color.White else Color(0xFF12161E).copy(alpha = 0.78f)
                    val compareFg = if (compareOriginal) Color(0xFF101318) else Color.White
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(AppButtonStyle.pillShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = LocalIndication.current,
                                role = Role.Button
                            ) {
                                haptics.tick()
                                compareOriginal = !compareOriginal
                            }
                            .testTag("scan-compare-original"),
                        shape = AppButtonStyle.pillShape,
                        color = compareBg,
                        border = BorderStroke(.8.dp, if (compareOriginal) Color.White else Color.White.copy(alpha = 0.24f))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Compare, null, Modifier.size(14.dp), tint = compareFg)
                            Text(
                                if (compareOriginal) "原图预览中" else "对比原图",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = compareFg
                            )
                        }
                    }
                }

                if (previewBusy && bitmap != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                        shape = AppButtonStyle.pillShape,
                        color = Color(0xFF12161E).copy(alpha = 0.82f),
                        border = BorderStroke(.8.dp, Color.White.copy(alpha = 0.20f))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                            Text(
                                if (demoire != DemoireMode.OFF) "正在消除屏幕摩尔纹…" else "正在更新效果…",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTonalButton(enabled = !busy && !saving, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, onClick = {
                    val source = bitmap ?: return@AppTonalButton
                    haptics.tick()
                    preview = null
                    bitmap = rotate90(source)
                    corners = ImageProcessor.rotate(corners)
                    rotation++
                    message = "已旋转，可继续拖动矩形裁剪"
                }) { Icon(Icons.Default.RotateRight, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("旋转 90°") }
                AppOutlinedButton(colors = appOutlinedButtonColors(), enabled = !busy && !saving, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, onClick = { haptics.tick(); corners = ImageProcessor.fullFrameNormalized() }) { Text("重置裁剪") }
                if (scan) AppTextButton(enabled = !busy && !saving, onClick = { haptics.tick(); redetect() }) { Icon(Icons.Default.Refresh, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("重新检测") }
            }

            // Screen demoiré card (FFT spectral notch + multi-scale YCrCb chroma suppression)
            val demoireActive = demoire != DemoireMode.OFF
            val teal = accents.teal
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("scan-demoire-card"),
                shape = RoundedCornerShape(18.dp),
                color = if (demoireActive) teal.copy(alpha = .085f) else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    if (demoireActive) 1.2.dp else .8.dp,
                    if (demoireActive) teal.copy(alpha = .48f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .50f)
                )
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .background(
                                    (if (demoireActive) teal else MaterialTheme.colorScheme.primary).copy(alpha = .14f),
                                    RoundedCornerShape(10.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.GridOff,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                                tint = if (demoireActive) teal else MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("拍屏去摩尔纹", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (demoireActive) {
                                    Surface(
                                        shape = AppButtonStyle.pillShape,
                                        color = teal.copy(alpha = .16f),
                                        border = BorderStroke(.65.dp, teal.copy(alpha = .36f))
                                    ) {
                                        Text(
                                            "已开启 · ${demoire.label}",
                                            Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = teal
                                        )
                                    }
                                }
                            }
                            Text(
                                "拍摄手机／平板屏幕时开启，局部频域＋多尺度消除弯曲波纹与彩纹，配合黑白扫描更干净",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        DemoireMode.entries.forEachIndexed { i, mode ->
                            SegmentedButton(
                                enabled = !busy && !saving,
                                selected = demoire == mode,
                                onClick = {
                                    if (demoire != mode) {
                                        haptics.tick()
                                        compareOriginal = false
                                        demoire = mode
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(i, DemoireMode.entries.size),
                                modifier = Modifier.testTag("demoire-mode:${mode.name}")
                            ) { Text(mode.label) }
                        }
                    }
                }
            }

            Text("图片效果", style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ScanFilter.entries.forEachIndexed { i, f ->
                    SegmentedButton(enabled = !busy && !saving, selected = filter == f, onClick = {
                        if (filter != f) {
                            haptics.tick()
                            compareOriginal = false
                            filter = f
                        }
                    }, shape = SegmentedButtonDefaults.itemShape(i, ScanFilter.entries.size)) { Text(f.label) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        }
    }
}

private fun rotate90(bitmap: Bitmap): Bitmap =
    Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(90f) }, true)

/** The scan owns an opaque window, including system-bar areas outside Compose's content bounds. */
@Composable
internal fun ScanWindowEffect() {
    val color = MaterialTheme.colorScheme.background
    SheetWindowEffect(color, fillWindow = true)
    val view = LocalView.current
    val window = (view as? DialogWindowProvider)?.window
        ?: (view.parent as? DialogWindowProvider)?.window
        ?: (view.rootView as? DialogWindowProvider)?.window
    DisposableEffect(window, color) {
        window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color.toArgb()))
        onDispose { }
    }
    SideEffect {
        window?.let {
            it.statusBarColor = color.toArgb()
            it.navigationBarColor = color.toArgb()
            if (it.attributes.width != android.view.ViewGroup.LayoutParams.MATCH_PARENT || it.attributes.height != android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                it.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
}
