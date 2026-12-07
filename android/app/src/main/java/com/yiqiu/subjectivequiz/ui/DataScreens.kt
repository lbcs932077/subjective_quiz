@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DataScreen(repo: QuizRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var clearCache by remember { mutableStateOf(false) }
    if (clearCache) ComfortAlertDialog(onDismissRequest = { clearCache = false }, title = { Text("清理拍照临时缓存？") }, text = { Text("已保存到题目或知识的图片不会删除。") }, confirmButton = { AppButton(onClick = { message = "已清理 ${repo.clearTemporaryImageCache()} 个临时文件"; clearCache = false }) { Text("清理") } }, dismissButton = { AppTextButton(onClick = { clearCache = false }) { Text("取消") } })
    BackHandler { if (!busy) onBack() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use(repo::exportBackup) } }
                    .onSuccess { message = "备份已导出" }.onFailure { message = "导出失败：${it.message}" }
                busy = false
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { repo.importBackup(uri) } }
                    .onSuccess { message = "备份已恢复" }.onFailure { message = "恢复失败：${it.message}" }
                busy = false
            }
        }
    }
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        AppTopBar("数据管理", onBack, backEnabled = !busy)
    }) { p ->
        Column(Modifier.padding(p).consumeWindowInsets(p).fillMaxSize().verticalScroll(rememberScrollState()).padding(AppLayout.page),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ReadingCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("整库备份", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("包含基础与综合科目、章节、小节、题库与例题题库、图片、知识、收藏、错题、草稿、练习进度、打卡及外观设置。本版使用独立 v13 数据区；首次升级请恢复配套整理版 ZIP，原 v12 数据保留。",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton(enabled = !busy, onClick = { export.launch("主观题备份-${System.currentTimeMillis()}.zip") }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("导出整库备份")
                    }
                    AppTonalButton(enabled = !busy, onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("恢复整库备份")
                    }
                    AppOutlinedButton(colors = appOutlinedButtonColors(), onClick = { clearCache = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.CleaningServices, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("清理拍照临时图片缓存")
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = busy) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    androidx.compose.animation.AnimatedVisibility(visible = message.isNotBlank()) {
                        Text(message, style = MaterialTheme.typography.bodySmall,
                            color = if (message.contains("失败")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        AppTopBar("关于", onBack)
    }) { p ->
        val accents = LocalAppAccents.current
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppCard(Modifier.fillMaxWidth(), role = CardRole.STATISTIC) {
                Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(60.dp).background(Brush.linearGradient(listOf(
                        MaterialTheme.colorScheme.primary, accents.mint, accents.rose)), RoundedCornerShape(19.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(KnowledgeIcon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("主观题", style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text("版本 ${com.yiqiu.subjectivequiz.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            ReadingCard(Modifier.fillMaxWidth()) {
                Text("面向 Markdown、数学公式和扫描图片的离线主观题练习工具。图片处理全程在设备本地完成，不上传图片。",
                    Modifier.padding(18.dp), style = MaterialTheme.typography.bodyMedium)
            }
            SectionTitle("开源组件")
            ReadingCard(Modifier.fillMaxWidth()) {
                Text("Markwon 4.6.2（Apache-2.0）\nJLaTeXMath（GPL-2.0 with font exception）\nOpenCV 4.12（Apache-2.0）\nDocShot 扫描核心（MIT）\nopenai-kotlin 3.8.2（MIT）\nKtor / OkHttp（Apache-2.0）",
                    Modifier.padding(18.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 24.sp)
            }
        }
    }
}

@Composable
internal fun FullImageDialog(path:String,onClose:()->Unit) = OriginalImageViewer(path,onClose)
