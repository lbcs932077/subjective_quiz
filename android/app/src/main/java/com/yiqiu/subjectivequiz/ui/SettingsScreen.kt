@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.yiqiu.subjectivequiz.BuildConfig
import com.yiqiu.subjectivequiz.image.ImageProcessor
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.AppUpdateManager
import com.yiqiu.subjectivequiz.state.QuizRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun SettingsScreen(repo: QuizRepository, onBack: () -> Unit, onData: () -> Unit, onAbout: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backgroundHelp by rememberSaveable {mutableStateOf(false)}
    var showBackgrounds by rememberSaveable { mutableStateOf(false) }
    var showTheme by rememberSaveable { mutableStateOf(false) }
    var showAi by rememberSaveable { mutableStateOf(false) }
    var showEyeComfort by rememberSaveable { mutableStateOf(false) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true; error = ""
            runCatching { withContext(Dispatchers.IO) { ImageProcessor.saveProfileBackground(context, uri) } }
                .onSuccess { path -> runCatching { repo.updateProfileBackground(ProfileBackground.Image(path)) }
                    .onFailure { File(path).delete(); error = "背景保存失败：${it.message}" } }
                .onFailure { error = "图片无法使用：${it.message}" }
            busy = false
        }
    }
    Scaffold(containerColor = Color.Transparent, topBar = {
        AppTopBar("设置", onBack)
    }) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            SettingsGroup("外观") {
                SettingsRow("护眼模式", if (repo.eyeComfortPreferences.enabled) "已开启 · 暖色与柔和亮度" else "暖色显示、减少蓝色输出", Icons.Default.Visibility) { showEyeComfort = true }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("主题颜色", THEME_PRESETS.firstOrNull { it.seedColor == repo.themePreferences.seedColor }?.label ?: repo.themePreferences.seedHex,
                    Icons.Default.Palette) { showTheme = true }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("应用背景", when (val bg = repo.profileBackground) {
                    ProfileBackground.Default -> "默认背景"
                    is ProfileBackground.Preset -> bg.id.label
                    is ProfileBackground.Image -> "自选图片"
                }, Icons.Default.Wallpaper) { showBackgrounds = true }
            }
            SettingsGroup("学习辅助") { SettingsRow("AI 知识点查找", if (repo.aiPreferences.enabled) "已启用 · ${repo.aiPreferences.model}" else "自定义 URL、Key 与模型", Icons.Default.AutoAwesome) { showAi = true } }
            SettingsGroup("切屏与后台") {SettingsRow("切屏与后台帮助","编辑现场保护、系统后台设置",Icons.Default.Settings){backgroundHelp=true}}
            SettingsGroup("数据管理") { SettingsRow("备份与恢复", "整库备份、恢复与缓存清理", Icons.Default.Storage, onData) }
            SettingsGroup("关于") {
                SettingsSwitchRow(
                    title = "自动检查更新",
                    subtitle = if (repo.updatePreferences.autoCheckEnabled) "启动时自动检查 GitHub 新版本" else "已关闭自动检查，可随时手动检查",
                    icon = Icons.Default.SystemUpdateAlt,
                    checked = repo.updatePreferences.autoCheckEnabled,
                    onCheckedChange = { enabled ->
                        runCatching { repo.updateAppUpdatePreferences(repo.updatePreferences.copy(autoCheckEnabled = enabled)) }
                            .onFailure { Toast.makeText(context, it.message ?: "设置保存失败", Toast.LENGTH_SHORT).show() }
                    }
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    title = "检查新版本",
                    subtitle = if (checkingUpdate) "正在从 GitHub 获取最新版本…" else "当前版本 v${BuildConfig.VERSION_NAME} · 点击立即检查",
                    icon = Icons.Default.NewReleases
                ) {
                    if (!checkingUpdate) {
                        checkingUpdate = true
                        scope.launch {
                            when (val result = AppUpdateManager.checkLatestRelease(BuildConfig.VERSION_NAME)) {
                                is UpdateCheckResult.UpdateAvailable -> availableRelease = result.release
                                is UpdateCheckResult.UpToDate -> Toast.makeText(context, "当前已是最新版本 v${result.currentVersion}", Toast.LENGTH_SHORT).show()
                                is UpdateCheckResult.Failed -> Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                            }
                            checkingUpdate = false
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("关于与开源许可", "版本信息与开源项目", Icons.Default.Info, onAbout)
            }
        }
    }
    availableRelease?.let { release -> AppUpdateDialog(release = release, onDismiss = { availableRelease = null }) }
    if(backgroundHelp)BackgroundHelp {backgroundHelp=false}
    if (showBackgrounds) BackgroundChooser(repo.profileBackground, busy, error,
        onSelect = { runCatching { repo.updateProfileBackground(it) }.onSuccess { error = "" }.onFailure { error = "背景保存失败：${it.message}" } },
        onPickImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onDismiss = { if (!busy) showBackgrounds = false })
    if (showTheme) ThemeColorChooser(repo, onDismiss = { showTheme = false })
    if (showAi) AiSettingsSheet(repo, onDismiss = { showAi = false })
    if (showEyeComfort) EyeComfortChooser(repo, onDismiss = { showEyeComfort = false })
}

@Composable
private fun EyeComfortChooser(repo: QuizRepository, onDismiss: () -> Unit) {
    val preferences = repo.eyeComfortPreferences
    var error by remember { mutableStateOf("") }
    fun save(value: EyeComfortPreferences) {
        runCatching { repo.updateEyeComfortPreferences(value) }.onSuccess { error = "" }
            .onFailure { error = "护眼设置保存失败：${it.message}" }
    }
    // Changes preview in every window immediately and survive dismissal/restart.
    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * .8f).dp)
            .navigationBarsPadding().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("护眼模式", style = MaterialTheme.typography.headlineSmall)
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .toggleable(value = preferences.enabled, role = Role.Switch,
                        onValueChange = { save(preferences.copy(enabled = it)) })
                    .semantics { contentDescription = "启用护眼模式" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("启用暖色与调暗", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = preferences.enabled, onCheckedChange = null)
                }
                Column {
                    Text("暖色强度 · ${preferences.warmth}%", style = MaterialTheme.typography.titleSmall)
                    Slider(value = preferences.warmth.toFloat(), onValueChange = { save(preferences.copy(warmth = it.toInt())) },
                        valueRange = 0f..100f, steps = 19, enabled = preferences.enabled,
                        modifier = Modifier.semantics { contentDescription = "护眼暖色强度" })
                    Text("从轻微暖色到浓暖色，蓝色通道只减不增。", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column {
                    Text("额外调暗 · ${preferences.dimming}%", style = MaterialTheme.typography.titleSmall)
                    Slider(value = preferences.dimming.toFloat(), onValueChange = { save(preferences.copy(dimming = it.toInt())) },
                        valueRange = 0f..30f, steps = 5, enabled = preferences.enabled,
                        modifier = Modifier.semantics { contentDescription = "护眼额外调暗" })
                    Text("按环境亮度调整，避免屏幕过暗。", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ReadingCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("舒适阅读", style = MaterialTheme.typography.titleMedium)
                        Text("纸张、公式和图片一起变暖，内容与原图保持不变。")
                        Text("每阅读 20 分钟，看约 6 米外至少 20 秒；记得眨眼，保持合适距离。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("设置立即生效并自动保存。只调整本应用显示；系统键盘与其他应用可使用手机自带的护眼模式。暖色滤镜不能代替休息。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AppTextButton(onClick = { save(EyeComfortPreferences()) }) { Text("恢复默认护眼设置") }
                AppButton(onClick = onDismiss) { Text("完成") }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    val accents = LocalAppAccents.current
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.width(4.dp).height(16.dp).background(
                Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, accents.mint)), RoundedCornerShape(50)))
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).height(1.dp).background(
                Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), Color.Transparent))))
        }
        AppCard(Modifier.fillMaxWidth()) { Column(content = content) }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val accents = LocalAppAccents.current
    val haptics = LocalAppHaptics.current
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        leadingContent = {
            Box(Modifier.size(40.dp).background(Brush.linearGradient(listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = .16f), accents.mint.copy(alpha = .10f))),
                RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
        },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = null)
        },
        modifier = Modifier
            .toggleable(value = checked, role = Role.Switch, onValueChange = { haptics.tick(); onCheckedChange(it) })
            .heightIn(min = 76.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun SettingsRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val accents = LocalAppAccents.current
    ListItem(headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) }, supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }, leadingContent = {
        Box(Modifier.size(40.dp).background(Brush.linearGradient(listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = .16f), accents.mint.copy(alpha = .10f))),
            androidx.compose.foundation.shape.RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
    },
        trailingContent = { Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f)) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 76.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent))
}

@Composable
internal fun ThemeColorChooser(repo: QuizRepository, onDismiss: () -> Unit) {
    var hex by rememberSaveable { mutableStateOf(repo.themePreferences.seedHex) }
    var error by remember { mutableStateOf("") }
    val parsed = parseThemeSeed(hex)
    val preview = LocalThemePreview.current
    LaunchedEffect(parsed) { if (parsed != null) preview.seedColor = parsed }
    DisposableEffect(Unit) { onDispose { preview.seedColor = null } }
    val initialHsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(parsed ?: repo.themePreferences.seedColor, it) } }
    var hue by rememberSaveable { mutableFloatStateOf(initialHsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initialHsv[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(initialHsv[2]) }
    val hsv = floatArrayOf(hue, saturation, brightness)
    fun changeHex(value: String) {
        hex = value; error = ""
        parseThemeSeed(value)?.let { color ->
            val values = FloatArray(3); android.graphics.Color.colorToHSV(color, values)
            hue = values[0]; saturation = values[1]; brightness = values[2]
        }
    }
    fun changeComponent(index: Int, value: Float) {
        when (index) { 0 -> hue = value; 1 -> saturation = value; else -> brightness = value }
        hex = ThemePreferences(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness))).seedHex
    }
    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * .8f).dp).imePadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("主题颜色", "应用后保存，取消恢复原主题")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    THEME_PRESETS.forEach { preset ->
                        FilterChip(selected = parsed == preset.seedColor, onClick = { changeHex(ThemePreferences(preset.seedColor).seedHex) }, label = { Text(preset.label) },
                            leadingIcon = { Box(Modifier.size(16.dp).background(Color(preset.seedColor), CircleShape)) })
                    }
                }
                OutlinedTextField(value = hex, onValueChange = { changeHex(it) }, label = { Text("颜色值 #RRGGBB") }, singleLine = true, isError = parsed == null,
                    supportingText = { Text(if (parsed == null) "请输入六位十六进制颜色，例如 #6750A4" else "自动适配深浅色，保证操作文字清晰") }, modifier = Modifier.fillMaxWidth())
                listOf("色相" to 360f, "饱和度" to 1f, "明度" to 1f).forEachIndexed { index, (label, range) ->
                    val spectrum = when (index) {
                        0 -> (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }
                        1 -> listOf(Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, brightness))), Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, brightness))))
                        else -> listOf(Color.Black, Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f))))
                    }
                    Column {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(4.dp).background(Brush.horizontalGradient(spectrum), CircleShape))
                            Slider(value = hsv[index], onValueChange = { changeComponent(index, it) }, valueRange = 0f..range,
                                modifier = Modifier.semantics { contentDescription = "$label 选择器" },
                                colors = SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent))
                        }
                    }
                }
                val scheme = MaterialTheme.colorScheme
                val previewAccents = LocalAppAccents.current
                Surface(
                    color = scheme.surfaceContainerLow,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(.8.dp, scheme.outlineVariant.copy(alpha = .5f))
                ) {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Brush.horizontalGradient(listOf(
                                scheme.primaryContainer.copy(alpha = .68f),
                                scheme.tertiaryContainer.copy(alpha = .42f),
                                Color.Transparent
                            )))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier.size(36.dp).background(Brush.linearGradient(listOf(scheme.primary, previewAccents.mint)), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.CheckCircle, null, Modifier.size(20.dp), tint = scheme.onPrimary)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("主题色彩预览", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                            Text("背景光晕、卡片层次与按钮配色将同步生效", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                        Surface(shape = CircleShape, color = scheme.primary) {
                            Box(Modifier.size(12.dp))
                        }
                        Surface(shape = CircleShape, color = previewAccents.mint) {
                            Box(Modifier.size(12.dp))
                        }
                        Surface(shape = CircleShape, color = previewAccents.rose) {
                            Box(Modifier.size(12.dp))
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                AppTextButton(onClick = { changeHex(ThemePreferences().seedHex) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("默认") }
                AppOutlinedButton(colors = appOutlinedButtonColors(), onClick = onDismiss, shape = AppButtonStyle.pillShape, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("取消") }
                AppButton(enabled = parsed != null, shape = AppButtonStyle.pillShape, onClick = {
                    parsed?.let { seed -> runCatching { repo.updateThemePreferences(ThemePreferences(seed)) }
                        .onSuccess { onDismiss() }.onFailure { error = "主题保存失败：${it.message}" } }
                }, modifier = Modifier.weight(1.15f).heightIn(min = 48.dp)) { Text("应用") }
            }
        }
    }
}
