@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight

@Composable
internal fun CollectionScreen(title: String, questions: List<QuestionRef>, onBack: () -> Unit, onStart: (() -> Unit)?, onImage: (String) -> Unit, onDelete: (QuestionRef) -> Unit, header: (@Composable () -> Unit)? = null, repo: QuizRepository? = null) {
    var removing by remember { mutableStateOf<QuestionRef?>(null) }
    removing?.let { ref -> ComfortAlertDialog(onDismissRequest = { removing = null }, title = { Text("移除这道题？") },
        text = { Text("仅从当前列表移除，题库原题和知识会保留。") },
        confirmButton = { AppDestructiveButton(onClick = { onDelete(ref); removing = null }) { Text("移除") } },
        dismissButton = { AppTextButton(onClick = { removing = null }) { Text("取消") } }) }
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        AppTopBar(title, onBack, actions = {
            if (onStart != null) AppBarTextAction("练习", onStart, enabled = questions.isNotEmpty(), primary = true, icon = Icons.Default.PlayArrow)
        })
    }) { p ->
        LazyColumn(Modifier.padding(p).consumeWindowInsets(p).fillMaxSize(), contentPadding = PaddingValues(AppLayout.page), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (header != null) item { header() }
            item { SectionTitle(title, "${questions.size} 道题目") }
            if (questions.isNotEmpty()) item {
                Text("展开查看完整题目；移除不删除题库原题", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(questions, key = { it.bankId + it.question.id }) { q ->
                Box(Modifier.animateItemPlacement(tween(LocalEffects.current.duration(240)))) {
                    ReadingCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val label = repo?.bankListName(q.bankId)?.ifBlank { q.bankName } ?: q.bankName
                                Text("$label · 第 ${q.question.number} 题", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                AppIconButton(Icons.Default.DeleteOutline, "移除题目", { removing = q }, destructive = true)
                            }
                            ExpandableQuestionContent(q.question.prompt, onImage, q.question.id, label = "题目")
                            if (repo != null) QuestionKnowledgeTags(repo, q.question.id)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
                            Text("参考答案", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ExpandableQuestionContent(q.question.answer, onImage, "answer:" + q.question.id, label = "答案")
                        }
                    }
                }
            }
            if (questions.isEmpty()) item { EmptyMessage("这里还没有题目。复习时可随时加入。") }
        }
    }
}

@Composable
internal fun WrongBookScreen(repo: QuizRepository, onBack: () -> Unit, onStartBank: (String) -> Unit, onImage: (String) -> Unit) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }
    var bank by rememberSaveable { mutableStateOf<String?>(null) }
    var transition by remember { mutableStateOf(PageTransition.FADE) }
    LaunchedEffect(subject, bank, repo.subjects.size, repo.banks.size) {
        if (subject != null && subject != UNBOUND_SUBJECT && repo.subjects.none { it.id == subject }) { subject = null; bank = null }
        else if (bank != null && repo.banks.none { it.id == bank }) { bank = null }
    }
    fun back() { transition = PageTransition.POP; if (bank != null) bank = null else if (subject != null) subject = null else onBack() }
    BackHandler { back() }
    val all = repo.wrongBook.mapNotNull { repo.liveQuestion(it.bankId, it.question.id) }
    PageEntrance("$subject:$bank", Modifier.fillMaxSize(), transition = transition) {
    if (subject == null) SubjectCapsulePage("错题本", all.groupingBy { repo.questionSubject(it) }.eachCount(), repo, onBack, { transition = PageTransition.PUSH; subject = it })
    else if (bank == null) {
        val groups = all.filter { repo.questionSubject(it) == subject }.groupBy { it.bankId }
        Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar("错题本 · ${repo.subjectLabel(subject!!)}", ::back) }) { p ->
            LazyColumn(Modifier.padding(p).consumeWindowInsets(p).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(groups.toList(), key = { it.first }) { (id, refs) -> CatalogRow(repo.bankListName(id), "${refs.size} 道错题", { transition = PageTransition.PUSH; bank = id }, leadingIcon = Icons.Default.HistoryEdu, accent = LocalAppAccents.current.rose) }
                if (groups.isEmpty()) item { EmptyMessage("这个科目的错题已清空。") }
            }
        }
    } else {
        val selectedBank = bank!!
        CollectionScreen("错题 · ${repo.bankListName(selectedBank)}", all.filter { it.bankId == selectedBank }, ::back, { onStartBank(selectedBank) }, onImage, repo::removeWrongEntry, repo = repo)
    }
    }
}

@Composable
internal fun FavoritesScreen(repo: QuizRepository, onBack: () -> Unit, onImage: (String) -> Unit) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }
    var transition by remember { mutableStateOf(PageTransition.FADE) }
    LaunchedEffect(subject, repo.subjects.size) {
        if (subject != null && subject != UNBOUND_SUBJECT && repo.subjects.none { it.id == subject }) subject = null
    }
    BackHandler { if (subject != null) { transition = PageTransition.POP; subject = null } else onBack() }
    val all = repo.favorites.mapNotNull { repo.liveQuestion(it.bankId, it.question.id) }
    PageEntrance(subject, Modifier.fillMaxSize(), transition = transition) {
        if (subject == null) SubjectCapsulePage("题目收藏夹", all.groupingBy { repo.questionSubject(it) }.eachCount(), repo, onBack, { transition = PageTransition.PUSH; subject = it })
        else CollectionScreen("题目收藏 · ${repo.subjectLabel(subject!!)}", all.filter { repo.questionSubject(it) == subject }, { transition = PageTransition.POP; subject = null }, null, onImage, repo::removeFavorite, repo = repo)
    }
}

@Composable
private fun ExpandableQuestionContent(content: QuestionContent, onImage: (String) -> Unit, id: String, label: String = "题目") {
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(LocalEffects.current.duration(AppMotion.state)), label = "展开箭头")
    Column(Modifier.animateContentSize(tween(LocalEffects.current.duration(AppMotion.state), easing = AppMotion.arrival))) {
        // The compact preview is always accompanied by an explicit full-content action.
        if (expanded) QuestionContentView(content, Modifier.fillMaxWidth(), onImage)
        else QuestionPreviewView(content, onImage)
        AppTextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (expanded) "收起$label" else "展开完整$label")
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = rotation })
        }
    }
}
