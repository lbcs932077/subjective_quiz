@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.image.ImageProcessor
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun MeScreen(repo: QuizRepository, onSettings: () -> Unit, onFavorites: () -> Unit = {}, onKnowledgeFavorites: () -> Unit = {}) {
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomBarClearance.current
    val readyCount by remember(repo) {
        derivedStateOf { repo.banks.sumOf { b -> b.questions.count { it.isReady() } } }
    }
    val pendingCount by remember(repo) {
        derivedStateOf { repo.banks.sumOf { b -> b.questions.count { !it.isReady() } } }
    }
    val knowledgeCount by remember(repo) {
        derivedStateOf { repo.knowledge.size }
    }
    val breakdown = remember(repo.activities.size, repo.activities.lastOrNull()) {
        repo.dailyActivityBreakdown()
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = UiSpacing.page, end = UiSpacing.page, top = UiSpacing.page, bottom = UiSpacing.page + bottomInset),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("我的", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            AppBarIconAction(Icons.Default.Settings, "设置", onSettings)
        }
        ProfileCard(repo)
        val statistics = listOf("可练习" to readyCount, "待补全" to pendingCount, "知识点" to knowledgeCount)
        Box(Modifier.fillMaxWidth()) {
            val accessibleRows = LocalDensity.current.fontScale >= 1.3f || statistics.any { it.second >= 10000 }
            if (accessibleRows) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                statistics.forEach { (label, value) -> StatCard(label, value, Modifier.fillMaxWidth(), horizontal = true) }
            } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                statistics.forEach { (label, value) -> StatCard(label, value, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        SectionTitle("学习概览")
        GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(UiSpacing.cardRadius)) {
            ContributionHeatmap(breakdown, Modifier
                .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .035f), Color.Transparent)))
                .padding(18.dp))
        }
    }
}

@Composable
internal fun ProfileCard(repo: QuizRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editName by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf(repo.profileName) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val path = runCatching { withContext(Dispatchers.IO) { ImageProcessor.saveAvatar(context, uri) } }.getOrNull()
                if (path != null) repo.updateProfile(repo.profileName, path)
                busy = false
            }
        }
    }
    if (editName) NameDialog("设置用户名", nameInput, { nameInput = it }, "保存", { repo.updateProfile(nameInput.trim(), repo.profileAvatarPath); editName = false }, { editName = false })
    val accents = LocalAppAccents.current
    val scheme = MaterialTheme.colorScheme
    GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(UiSpacing.cardRadius)) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
            scheme.primary.copy(alpha = .13f), accents.mint.copy(alpha = .055f), Color.Transparent
        )))) {
            Box(Modifier.align(Alignment.TopEnd).offset(x = 30.dp, y = (-30).dp).size(130.dp)
                .background(Brush.radialGradient(listOf(accents.rose.copy(alpha = .20f), Color.Transparent)), CircleShape))
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(
                    Modifier.size(72.dp).pressFeedback()
                        .clickable(onClickLabel = "更换头像") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                ) {
                    val avatar = repo.profileAvatarPath?.let { rememberLocalImage(it, 256) }
                    Box(Modifier.fillMaxSize().clip(CircleShape)
                        .background(Brush.linearGradient(listOf(scheme.primary, accents.mint, accents.rose)))) {
                        Box(Modifier.fillMaxSize().padding(3.dp).clip(CircleShape).background(scheme.primaryContainer)) {
                            if (avatar != null) Image(avatar.asImageBitmap(), "头像", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Default.Person, null, Modifier.align(Alignment.Center).size(34.dp), tint = scheme.onPrimaryContainer)
                        }
                    }
                    Surface(Modifier.align(Alignment.BottomEnd).size(25.dp), shape = CircleShape,
                        color = scheme.primary, border = BorderStroke(2.dp, scheme.surface)) {
                        Icon(Icons.Default.Edit, null, Modifier.padding(6.dp), tint = scheme.onPrimary)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "修改用户名") {
                        nameInput = repo.profileName; editName = true
                    }, contentAlignment = Alignment.CenterStart) {
                        Text(repo.profileName.ifBlank { "点击设置用户名" }, style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (repo.profileName.isBlank()) scheme.onSurfaceVariant else scheme.onSurface)
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

