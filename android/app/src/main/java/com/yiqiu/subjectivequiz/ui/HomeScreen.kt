@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun HomeScreen(repo: QuizRepository, onRecord: () -> Unit, onPractice: () -> Unit, onWrong: () -> Unit,
    onFavorites: () -> Unit, onKnowledgeFavorites: () -> Unit, onKnowledgeReview: () -> Unit, onRecordKnowledge: () -> Unit) {
    val context = LocalContext.current
    val accents = LocalAppAccents.current
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var draftEpoch by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) draftEpoch++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val hasQuestionDraft = remember(draftEpoch, repo.banks.size) {
        com.yiqiu.subjectivequiz.state.EditorDraftStore(context).read() != null
    }
    val hasKnowledgeDraft = remember(draftEpoch, repo.knowledge.size) {
        com.yiqiu.subjectivequiz.state.KnowledgeDraftStore(context).read() != null
    }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomBarClearance.current
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = UiSpacing.page, end = UiSpacing.page, top = 14.dp, bottom = 24.dp + bottomInset),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (repo.subjects.isEmpty()) item {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("欢迎使用章节与小节目录", style = MaterialTheme.typography.titleMedium)
                    Text("首次使用 v13 版本，请到「我的 → 设置 → 备份与恢复」导入随安装包提供的 v13 整理版 ZIP。原 v12 数据仍保留在本机。", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { HomeSectionTitle("开始学习") }
        item {
            val practiceActive = repo.practiceSession?.completed == false
            val reviewActive = repo.knowledgeReview?.completed == false
            HomeActionPair(
                { m, compact -> HomeAction(if (practiceActive) "继续练习" else "开始练习", "题目练习与巩固", Icons.Default.PlayArrow, m, onPractice, compact, MaterialTheme.colorScheme.primary, activeBadge = if (practiceActive) "进行中" else null) },
                { m, compact -> HomeAction(if (reviewActive) "继续知识复习" else "知识复习", "左右滑动，逐条回顾", KnowledgeIcon, m, onKnowledgeReview, compact, accents.mint, activeBadge = if (reviewActive) "进行中" else null) }
            )
        }
        item { HomeSectionTitle("积累新知", Modifier.padding(top = 4.dp)) }
        item { HomeActionPair(
            { m, compact -> HomeAction("录入题目", if (hasQuestionDraft) "继续录题草稿" else "通过题目学习", Icons.Default.PostAdd, m, onRecord, compact, accents.rose, activeBadge = if (hasQuestionDraft) "有草稿" else null) },
            { m, compact -> HomeAction("录入知识点", if (hasKnowledgeDraft) "继续知识点草稿" else "选择小节录入", KnowledgeIcon, m, onRecordKnowledge, compact, accents.mint, activeBadge = if (hasKnowledgeDraft) "有草稿" else null) }) }
        item { HomeSectionTitle("巩固与复习", Modifier.padding(top = 4.dp)) }
        item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CatalogRow("错题本", "${repo.wrongBook.size} 道错题", onWrong, leadingIcon = Icons.Default.HistoryEdu, accent = accents.rose)
            CatalogRow("题目收藏夹", "${repo.favorites.size} 道题目", onFavorites, leadingIcon = Icons.Default.BookmarkBorder, accent = accents.amber)
            CatalogRow("知识收藏夹", "${repo.knowledgeFavorites.size} 个知识点", onKnowledgeFavorites, leadingIcon = Icons.Default.StarBorder, accent = accents.mint)
        } }
    }
}

@Composable
private fun HomeSectionTitle(title: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(5.dp).height(22.dp).background(
            Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)),
            RoundedCornerShape(50)))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Box(Modifier.weight(1f).padding(start = 4.dp).height(1.dp).background(
            Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.outlineVariant.copy(alpha = .62f), Color.Transparent))))
    }
}

@Composable
private fun HomeActionPair(first: @Composable (Modifier, Boolean) -> Unit, second: @Composable (Modifier, Boolean) -> Unit) {
    BoxWithConstraints {
        val stacked = maxWidth < 288.dp || LocalDensity.current.fontScale >= 1.3f
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { first(Modifier.fillMaxWidth(), true); second(Modifier.fillMaxWidth(), true) }
        else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) { first(Modifier.weight(1f).fillMaxHeight(), false); second(Modifier.weight(1f).fillMaxHeight(), false) }
    }
}

@Composable
internal fun StatCard(label: String, value: Int, modifier: Modifier, horizontal: Boolean = false) {
    val count by animateIntAsState(value, tween(LocalEffects.current.duration(620), easing = FastOutSlowInEasing), label = "统计数字")
    val accents = LocalAppAccents.current
    AppCard(modifier, role = CardRole.STATISTIC) {
        if (horizontal) Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(4.dp).height(24.dp).background(
                Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, accents.mint)), RoundedCornerShape(50)))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(count.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
        } else Column(Modifier.fillMaxWidth().heightIn(min = 108.dp).padding(horizontal = 14.dp, vertical = 15.dp),
            horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(count.toString(), style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.width(20.dp).height(3.dp).background(
                Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary, accents.mint)), RoundedCornerShape(50)))
        }
    }
}

@Composable
internal fun HomeAction(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit,
    compact: Boolean = false, accent: Color = MaterialTheme.colorScheme.primary, activeBadge: String? = null) {
    val haptics = LocalAppHaptics.current
    AppCard(modifier.pressFeedback().clickable(role = Role.Button) { haptics.tick(); onClick() }) {
        val scheme = MaterialTheme.colorScheme
        val actionIcon: @Composable () -> Unit = {
            Surface(shape = RoundedCornerShape(15.dp), color = accent.copy(alpha = .15f),
                border = BorderStroke(.8.dp, accent.copy(alpha = .20f))) {
                Icon(icon, null, Modifier.padding(11.dp).size(24.dp), tint = accent)
            }
        }
        val statusPill: @Composable () -> Unit = {
            if (activeBadge != null) Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = .14f)) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
                    Text(activeBadge, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (compact) Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            actionIcon()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    statusPill()
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Surface(shape = CircleShape, color = accent.copy(alpha = .10f)) {
                Icon(Icons.Default.ChevronRight, null, Modifier.padding(6.dp).size(16.dp), tint = accent)
            }
        } else Column(Modifier.fillMaxWidth().heightIn(min = 148.dp)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = .095f), Color.Transparent)))
            .padding(17.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                actionIcon()
                Spacer(Modifier.weight(1f))
                if (activeBadge != null) statusPill()
                else Surface(shape = CircleShape, color = accent.copy(alpha = .09f)) {
                    Icon(Icons.Default.NorthEast, null, Modifier.padding(6.dp).size(15.dp), tint = accent.copy(alpha = .85f))
                }
            }
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}
