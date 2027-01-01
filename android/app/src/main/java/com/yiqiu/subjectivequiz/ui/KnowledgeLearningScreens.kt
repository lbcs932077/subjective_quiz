@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

internal val QuestionFavoriteIcon = ImageVector.Builder("QuestionFavorite", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(4f, 2f); lineTo(17f, 2f); lineTo(20f, 5f); lineTo(20f, 22f); lineTo(4f, 22f); close()
        moveTo(6f, 4f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 5f); lineTo(15f, 4f); close()
        moveTo(9f, 3f); lineTo(9f, 11f); lineTo(12f, 9f); lineTo(15f, 11f); lineTo(15f, 3f); close()
        moveTo(8f, 14f); lineTo(16f, 14f); lineTo(16f, 16f); lineTo(8f, 16f); close()
    }
}.build()
internal val KnowledgeFavoriteIcon = ImageVector.Builder("KnowledgeFavorite", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(2f, 5f); curveTo(5f, 4f, 8f, 4f, 11f, 6f); lineTo(11f, 21f); curveTo(8f, 19f, 5f, 18f, 2f, 19f); close()
        moveTo(13f, 6f); curveTo(15f, 4f, 19f, 4f, 22f, 5f); lineTo(22f, 19f); curveTo(18f, 18f, 16f, 19f, 13f, 21f); close()
        moveTo(17f, 1f); lineTo(18.3f, 3.7f); lineTo(21.3f, 4.1f); lineTo(19.1f, 6.2f); lineTo(19.6f, 9.2f)
        lineTo(17f, 7.8f); lineTo(14.4f, 9.2f); lineTo(14.9f, 6.2f); lineTo(12.7f, 4.1f); lineTo(15.7f, 3.7f); close()
    }
}.build()

internal const val UNBOUND_SUBJECT = "__unbound_subject__"
internal fun QuizRepository.subjectLabel(id: String) = subjects.firstOrNull { it.id == id }?.name ?: "未绑定科目"
internal fun QuizRepository.questionSubject(ref: QuestionRef) = banks.firstOrNull { it.id == ref.bankId }?.subjectId ?: UNBOUND_SUBJECT

@Composable
internal fun SubjectCapsulePage(title: String, groups: Map<String, Int>, repo: QuizRepository, onBack: () -> Unit, onSelect: (String) -> Unit) {
    Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar(title, onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState()).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("选择科目", style = MaterialTheme.typography.titleMedium)
            groups.toList().sortedBy { repo.subjectLabel(it.first) }.forEach { (id, count) ->
                SubjectSelectionCard(repo.subjectLabel(id), "$count ${when (title) { "知识收藏夹" -> "个知识点"; "错题本" -> "道错题"; else -> "道题目" }}", { onSelect(id) })
            }
            if (groups.isEmpty()) EmptyMessage("这里还没有内容。")
        }
    }
}

@Composable
internal fun KnowledgeFavoritesScreen(repo: QuizRepository, onBack: () -> Unit, onReview: () -> Unit, onImage: (String) -> Unit) {
    var subject by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(subject, repo.subjects.size) {
        if (subject != null && subject != UNBOUND_SUBJECT && repo.subjects.none { it.id == subject }) subject = null
    }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmReview by remember { mutableStateOf(false) }
    val entries = repo.knowledgeFavorites.mapNotNull { f -> repo.knowledge.firstOrNull { it.id == f.knowledgeId } }
    val selected = entries.filter { (repo.knowledgeSubject(it.id) ?: UNBOUND_SUBJECT) == subject }
    fun start() { if (repo.startKnowledgeReview(selected.map { it.id }, false, "知识收藏 · ${repo.subjectLabel(subject!!)}")) onReview() }
    BackHandler { if (subject == null) onBack() else subject = null }
    detail?.let { KnowledgeBrowser(repo, null, { detail = null }, initialDetailId = it, allLibraries = true, detailOnly = true) }
    if (confirmReview) ComfortAlertDialog(onDismissRequest = { confirmReview = false }, title = { Text("开始本组知识复习？") }, text = { Text("当前知识复习进度将被新队列替换，其他练习不受影响。") },
        confirmButton = { AppButton(onClick = { confirmReview = false; start() }) { Text("开始") } }, dismissButton = { AppTextButton(onClick = { confirmReview = false }) { Text("取消") } })
    if (subject == null) SubjectCapsulePage("知识收藏夹", entries.groupingBy { repo.knowledgeSubject(it.id) ?: UNBOUND_SUBJECT }.eachCount(), repo, onBack, { subject = it })
    else Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar("知识收藏 · ${repo.subjectLabel(subject!!)}", { subject = null }, actions = {
        AppBarTextAction("复习", { if (repo.knowledgeReview?.completed == false) confirmReview = true else start() }, enabled = selected.isNotEmpty(), primary = true, icon = Icons.Default.PlayArrow)
    }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentPadding = PaddingValues(AppLayout.page), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(selected, key = { it.id }) { e -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(240)))) {
                AppCard(Modifier.fillMaxWidth().pressFeedback().clickable { detail = e.id }) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MarkdownTitle(e.title, onClick = { detail = e.id }, identity = e.id)
                            Text(repo.libraryName(e.libraryId), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AppIconButton(KnowledgeFavoriteIcon, "取消知识收藏", { repo.toggleKnowledgeFavorite(e.id) }, active = true, activeTint = LocalAppAccents.current.amber)
                    }
                }
            } }
            if (selected.isEmpty()) item { EmptyMessage("此科目暂无收藏知识") }
        }
    }
}

@Composable
internal fun KnowledgeReviewScreen(repo: QuizRepository, onBack: () -> Unit, onImage: (String) -> Unit, initialLibrary: String? = null) {
    var setting by rememberSaveable { mutableStateOf(initialLibrary != null || repo.knowledgeReview == null || repo.knowledgeReview?.completed == true) }
    var selected by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(repo.knowledgeSections.filter { it.libraryId == initialLibrary }.map { it.id }.toSet()) }
    var scopeSubject by rememberSaveable { mutableStateOf<String?>(null) }
    var scopeBasic by rememberSaveable { mutableStateOf<String?>(null) }
    var scopeChapter by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(scopeSubject, scopeBasic, scopeChapter, repo.subjects.size, repo.basicSubjects.size, repo.subjectChapters.size) {
        if (scopeSubject != null && repo.subjects.none { it.id == scopeSubject }) { scopeSubject = null; scopeBasic = null; scopeChapter = null }
        else if (scopeBasic != null && repo.basicSubjects.none { it.id == scopeBasic }) { scopeBasic = null; scopeChapter = null }
        else if (scopeChapter != null && repo.subjectChapters.none { it.id == scopeChapter }) { scopeChapter = null }
    }
    var random by rememberSaveable { mutableStateOf(false) }
    var endless by rememberSaveable { mutableStateOf(repo.knowledgeReview?.endless == true) }
    var replacing by remember { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var exampleCandidate by remember { mutableStateOf<Triple<String, String, QuestionRef>?>(null) }
    var managingExample by remember { mutableStateOf<Triple<String, String, QuestionRef>?>(null) }
    var viewingExample by remember { mutableStateOf<Pair<String, QuestionRef>?>(null) }
    var error by remember { mutableStateOf("") }
    val pages = rememberSaveableStateHolder()
    val review = repo.knowledgeReview
    val entry = review?.ids?.getOrNull(review.index)?.let { id -> repo.knowledge.firstOrNull { it.id == id } }
    var scopeTransition by remember { mutableStateOf(PageTransition.FADE) }
    fun back() {
        scopeTransition = PageTransition.POP
        if (setting && scopeChapter != null) scopeChapter = null
        else if (setting && scopeBasic != null) scopeBasic = null
        else if (setting && scopeSubject != null) scopeSubject = null
        else if (setting && repo.knowledgeReview?.completed == false) setting = false
        else onBack()
    }
    BackHandler { back() }
    fun chaptersFor(id: String) = KnowledgeReviewScope.sectionsForSubject(id, repo.basicSubjects, repo.compositeSubjects, repo.knowledgeSections)
    val liveSelection = selected.intersect(repo.knowledgeSections.map { it.id }.toSet())
    val scopeEntries = KnowledgeReviewScope.entries(liveSelection, repo.basicSubjects, repo.subjectChapters, repo.knowledgeSections, repo.knowledge)
    fun toggle(ids: Set<String>) { selected = KnowledgeReviewScope.toggle(liveSelection, ids) }
    fun selectionState(ids: Set<String>) = when {
        ids.isNotEmpty() && liveSelection.containsAll(ids) -> ToggleableState.On
        ids.any { it in liveSelection } -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }
    fun start() {
        runCatching { repo.startKnowledgeReview(scopeEntries.map { it.id }, random, "已选 ${liveSelection.size} 个小节", endless) }
            .onSuccess { if (it) { error = ""; setting = false } else error = "请选择有知识点的小节" }.onFailure { error = it.message ?: "复习进度保存失败，请重试" }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun reviewAction(action: () -> Unit): Boolean {
        return runCatching(action).onFailure {
            error = it.message ?: "复习进度保存失败，请重试"
            android.widget.Toast.makeText(context, error, android.widget.Toast.LENGTH_SHORT).show()
        }.isSuccess
    }
    fun toggleMode() {
        if (setting) endless = !endless
        else reviewAction { repo.setKnowledgeReviewMode(repo.knowledgeReview?.endless != true); endless = repo.knowledgeReview?.endless == true }
    }
    LaunchedEffect(review?.ids, review?.index, repo.knowledge.toList()) {
        if (!setting && review == null) setting = true
        if (!setting && review != null && !review.completed && entry == null) {
            val next = (review.index until review.ids.size).firstOrNull { i -> repo.knowledge.any { it.id == review.ids[i] } }
                ?: review.ids.indices.lastOrNull { i -> repo.knowledge.any { it.id == review.ids[i] } }
            if (next == null) repo.completeKnowledgeReview() else repo.moveKnowledgeReview(next)
        }
    }
    review?.linkedId?.let { id ->
        if (repo.practiceFor(id) != null) LinkedPracticeHost(repo, id) { repo.clearReviewLinked() }
        else LaunchedEffect(id) { repo.clearReviewLinked() }
    }
    detail?.let { KnowledgeBrowser(repo, null, { detail = null }, initialDetailId = it, allLibraries = true, detailOnly = true) }
    managingExample?.let { (kid, ktitle, exRef) ->
        ExampleManageSheet(
            repo = repo,
            knowledgeTitle = ktitle,
            exampleRef = exRef,
            onOpenExample = { liveRef -> managingExample = null; viewingExample = kid to liveRef },
            onRemoveExample = { liveRef ->
                runCatching { repo.removeExampleQuestion(liveRef.bankId, liveRef.question.id) }
                    .onSuccess {
                        managingExample = null
                        android.widget.Toast.makeText(context, "已移除例题副本", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .onFailure {
                        android.widget.Toast.makeText(context, it.message ?: "移除例题副本失败", android.widget.Toast.LENGTH_LONG).show()
                    }
            },
            onDismiss = { managingExample = null },
            onImage = onImage
        )
    }
    viewingExample?.let { (kid, exRef) ->
        ExampleQuestionViewerDialog(repo = repo, knowledgeId = kid, exampleRef = exRef, onDismiss = { viewingExample = null })
    }
    exampleCandidate?.let { (knowledgeId, knowledgeTitle, ref) ->
        ExampleSetDialog(
            questionLabel = "${ref.bankName} · 第 ${ref.question.number.ifBlank { "—" }} 题",
            knowledgeTitle = knowledgeTitle,
            onConfirm = {
                exampleCandidate = null
                runCatching { repo.setQuestionAsExample(knowledgeId, ref) }
                    .onSuccess { created ->
                        android.widget.Toast.makeText(context,
                            if (created != null) "已设为本知识点的例题" else "本题已是本知识点的例题",
                            android.widget.Toast.LENGTH_SHORT).show()
                    }
                    .onFailure { android.widget.Toast.makeText(context, it.message ?: "设为例题失败", android.widget.Toast.LENGTH_LONG).show() }
            },
            onDismiss = { exampleCandidate = null }
        )
    }
    if (replacing) ComfortAlertDialog(onDismissRequest = { replacing = false }, title = { Text("重开知识复习？") }, text = { Text("现有知识复习位置将替换，普通练习保留。") },
        confirmButton = { AppButton(onClick = { replacing = false; start() }) { Text("开始") } }, dismissButton = { AppTextButton(onClick = { replacing = false }) { Text("取消") } })
    val accents = LocalAppAccents.current
    val rangeTitle = scopeChapter?.let { id -> repo.subjectChapters.firstOrNull { it.id == id }?.name } ?: (scopeBasic ?: scopeSubject)?.let { repo.subjectLabel(it) }
    Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar(if (setting) rangeTitle ?: (if (endless) "无尽复习范围" else "知识复习范围")
        else if (review?.endless == true) "无尽复习 ${review.reviewedCount}" else "知识复习 ${if (review != null) review.index + 1 else 0}/${review?.ids?.size ?: 0}", ::back, actions = {
        if (!setting) AppBarTextAction("范围", { endless = review?.endless == true; setting = true })
        AppBarIconAction(Icons.Default.SwapHoriz, "切换复习模式", ::toggleMode, active = if (setting) endless else review?.endless == true)
        entry?.let { e ->
            val fav = repo.isKnowledgeFavorite(e.id)
            AppBarIconAction(if (fav) KnowledgeFavoriteIcon else Icons.Default.StarOutline, "收藏知识点", { repo.toggleKnowledgeFavorite(e.id) }, active = fav, activeTint = accents.amber)
        }
    }) }, bottomBar = {
      if (setting || (review != null && !review.completed)) Box(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
            .liquidGlass(RoundedCornerShape(26.dp), MaterialTheme.colorScheme.surface.copy(alpha = .94f), 4.dp)
      ) {
        if (setting) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (endless) Text("无尽模式 · 每次下一条随机抽取，已复习的知识点仍可再次出现", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("随机知识点", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Switch(random, { random = it })
            }
            Text("已选 ${liveSelection.size} 个小节 · ${scopeEntries.size} 个知识点", style = MaterialTheme.typography.bodyMedium)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            AppButton(enabled = scopeEntries.isNotEmpty(), onClick = { if (review?.completed == false) replacing = true else start() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("开始复习")
            }
            if (review?.completed == false) AppTonalButton(onClick = { setting = false }, modifier = Modifier.fillMaxWidth()) { Text("继续上次复习") }
        }
        if (!setting && review != null && !review.completed) Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Swipe, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .68f))
                Text(if (review.endless) "左滑抽取下一条" else "左右滑动切换知识点", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!review.endless) AppTonalButton(enabled = review.index > 0, onClick = { reviewAction { repo.moveKnowledgeReview(review.index - 1) } }, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) {
                    Icon(Icons.Default.ChevronLeft, null, Modifier.size(19.dp)); Spacer(Modifier.width(3.dp)); Text("上一条")
                }
                AppButton(onClick = { reviewAction { repo.nextKnowledgeReview() } }, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) {
                    Text(if (!review.endless && review.index == review.ids.lastIndex) "完成复习" else "下一条"); Spacer(Modifier.width(3.dp)); Icon(Icons.Default.ChevronRight, null, Modifier.size(19.dp))
                }
            }
        }
      }
    }) { padding ->
        if (setting) pages.SaveableStateProvider("scope:$scopeSubject:$scopeBasic:$scopeChapter") {
          PageEntrance("scope:$scopeSubject:$scopeBasic:$scopeChapter", Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), transition = scopeTransition) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (scopeSubject == null) {
                    item { Text("勾选整科目，或点击科目选择章节", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(repo.subjects, key = { it.id }) { subject ->
                        val ids = chaptersFor(subject.id)
                        val total = KnowledgeReviewScope.entries(ids, repo.basicSubjects, repo.subjectChapters, repo.knowledgeSections, repo.knowledge).size
                        SubjectSelectionCard(subject.name, "${if (repo.isComposite(subject.id)) "综合科目" else "基础科目"} · $total 个知识点", { scopeTransition = PageTransition.PUSH; scopeSubject = subject.id }, selection = selectionState(ids), onToggle = { toggle(ids) })
                    }
                    if (repo.subjects.isEmpty()) item { EmptyMessage("暂无科目，请先在题库页创建科目") }
                } else if (repo.isComposite(scopeSubject) && scopeBasic == null) {
                    items(repo.basicSubjects.filter { it.id in repo.basicIdsForSubject(scopeSubject) }, key = { it.id }) { subject ->
                        val ids = chaptersFor(subject.id)
                        SubjectSelectionCard(subject.name, "${ids.size} 个小节 · 已选 ${ids.count { it in liveSelection }} 个", { scopeTransition = PageTransition.PUSH; scopeBasic = subject.id }, selection = selectionState(ids), onToggle = { toggle(ids) })
                    }
                } else if (scopeChapter == null) {
                    val basic = scopeBasic ?: scopeSubject!!
                    val ids = chaptersFor(basic)
                    item { Row(Modifier.fillMaxWidth().clickable { toggle(ids) }, verticalAlignment = Alignment.CenterVertically) {
                        TriStateCheckbox(selectionState(ids), { toggle(ids) }); Text("选择全部章节")
                    } }
                    items(repo.subjectChapters.filter { it.basicSubjectId == basic }.sortedBy { it.order }, key = { it.id }) { chapter ->
                        val sectionIds = KnowledgeReviewScope.sectionsForChapter(chapter.id, repo.knowledgeSections)
                        SubjectSelectionCard(chapter.name, "${sectionIds.size} 个小节 · ${repo.knowledge.count { it.sectionId in sectionIds }} 个知识点",
                            { scopeTransition = PageTransition.PUSH; scopeChapter = chapter.id }, selection = selectionState(sectionIds), onToggle = { toggle(sectionIds) }, selectionDescription = "选择章节 ${chapter.name}")
                    }
                    if (ids.isEmpty()) item { EmptyMessage("本科目暂无小节") }
                } else {
                    val sections = repo.knowledgeSections.filter { it.chapterId == scopeChapter }.sortedBy { it.order }
                    val ids = sections.map { it.id }.toSet()
                    item { Row(Modifier.fillMaxWidth().clickable { toggle(ids) }, verticalAlignment = Alignment.CenterVertically) {
                        TriStateCheckbox(selectionState(ids), { toggle(ids) }); Text("选择本章全部小节")
                    } }
                    items(sections, key = { it.id }) { section ->
                        AppCard(Modifier.fillMaxWidth().pressFeedback().clickable { toggle(setOf(section.id)) }) {
                            Row(Modifier.heightIn(min = 96.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Checkbox(section.id in liveSelection, { toggle(setOf(section.id)) }, modifier = Modifier.semantics { contentDescription = "选择小节 ${section.name}" })
                                Column(Modifier.weight(1f)) { Text(section.name, style = MaterialTheme.typography.titleMedium); Text("${repo.knowledge.count { it.sectionId == section.id }} 个知识点", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                    if (sections.isEmpty()) item { EmptyMessage("本章暂无小节") }

                }
            }
          }
        } else if (review?.completed == true) PageEntrance("completed", Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                AppCard(Modifier.fillMaxWidth(), role = CardRole.STATISTIC) {
                    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(Icons.Default.DoneAll, null, Modifier.padding(20.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Text("知识复习完成", style = MaterialTheme.typography.headlineSmall)
                        Text("已复习 ${review.ids.size} 个知识点", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AppButton(onClick = { setting = true }, modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 56.dp)) { Text("选择新的范围") }
            }
        }
        else entry?.let { currentEntry ->
          val readingPage: @Composable (KnowledgeEntry, String) -> Unit = { e, identity ->
            pages.SaveableStateProvider(e.id) {
                val readingScroll = rememberScrollState()
                LaunchedEffect(identity, review?.endless) { if (review?.endless == true) readingScroll.scrollTo(0) }
                Column(Modifier.fillMaxSize().verticalScroll(readingScroll).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (review?.endless == true) Text("${repo.libraryName(e.libraryId)} · 范围池 ${review.ids.size} 条 · 已复习 ${review.reviewedCount} 次",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else StudyProgressHeader(repo.libraryName(e.libraryId), ((review?.index ?: 0) + 1).toFloat() / (review?.ids?.size ?: 1).coerceAtLeast(1))
                    ReadingCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = .075f)) {
                                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(KnowledgeIcon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("知识卡片", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            MarkdownTitle(e.title, style = MaterialTheme.typography.headlineSmall, identity = e.id)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .42f))
                            KnowledgePrerequisiteLinks(repo,e.id,{detail=it})
                            KnowledgeBlocksContent(e.content(), onImage)
                        }
                    }
                    AppTonalButton(onClick = { detail = e.id }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, modifier = Modifier.align(Alignment.Start)) {
                        Icon(Icons.Default.EditNote, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("编辑／查看知识详情")
                    }
                    val refs = repo.knowledgeReferences(e.id)
                    val examples = refs.filter { repo.isExampleBank(it.bankId) }
                    val ordinary = refs.filterNot { repo.isExampleBank(it.bankId) }
                    StudySectionTitle("关联题目 (${refs.size})", Icons.Default.Link)
                    if (examples.isNotEmpty()) {
                        examples.forEach { exRef ->
                            key(exRef.question.id) {
                                ExampleQuestionCard(
                                    repo = repo,
                                    ref = exRef,
                                    onOpen = { viewingExample = e.id to exRef },
                                    onImage = onImage,
                                    actionLabel = "查看例题",
                                    onManage = { managingExample = Triple(e.id, e.title, exRef) }
                                )
                            }
                        }
                    }
                    if (ordinary.isNotEmpty()) {
                        if (examples.isNotEmpty()) {
                            Text("其他关联题目", style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        AppCard(Modifier.fillMaxWidth(), role = CardRole.READING) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                ordinary.forEachIndexed { index, ref ->
                                    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp)
                                        .clickable(enabled = ref.question.isReady()) { repo.openReviewQuestion(ref.bankId, ref.question.id) },
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("${ref.bankName} · 第 ${ref.question.number} 题${if (!ref.question.isReady()) "（待补全）" else ""}",
                                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                            color = if (ref.question.isReady()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (ref.question.isReady()) {
                                            val existingEx = repo.findExampleQuestion(e.id, ref.question.prompt, ref.question.answer)
                                            if (existingEx != null) ExampleCommittedChip(onClick = { managingExample = Triple(e.id, e.title, existingEx) }, compact = true)
                                            else ExampleActionButton("设为例题", { exampleCandidate = Triple(e.id, e.title, ref) }, compact = true)
                                        }
                                        Icon(Icons.Default.ChevronRight, "打开题目", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (index < ordinary.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .32f))
                                }
                            }
                        }
                    }
                    if (refs.isEmpty()) EmptyMessage("暂无关联题目，可以直接复习下一条知识。")
                }
            }
          }
          val pageModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
          if (review?.endless == true) {
              val identity = "${currentEntry.id}:${review.reviewedCount}"
              KnowledgeReviewEndlessSwipe(identity, onNext = { reviewAction { repo.nextKnowledgeReview() } }, modifier = pageModifier) {
                  readingPage(currentEntry, identity)
              }
          } else if (review != null) {
              KnowledgeReviewPager(review.id, review.ids, review.index,
                  onNavigate = { target -> reviewAction { repo.moveKnowledgeReview(target) } }, modifier = pageModifier) { id ->
                  repo.knowledge.firstOrNull { it.id == id }?.let { point -> readingPage(point, id) }
              }
          }
        }
    }
}
