@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.state.ToggleableState
import kotlinx.coroutines.delay

@Composable
internal fun BankTreeSelector(repo: QuizRepository, selected: Set<String>, onSelected: (Set<String>) -> Unit) {
    fun toggle(ids: Set<String>) { onSelected(if (ids.isNotEmpty() && selected.containsAll(ids)) selected - ids else selected + ids) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        repo.subjects.forEach { subject ->
            val banks = repo.banks.filter { it.subjectId == subject.id }
            key(subject.id) {
                BankRangeGroup("subject:${subject.id}", subject.name, banks, selected, ::toggle) {
                    if (repo.isComposite(subject.id)) {
                        banks.forEach { bank -> BankRangeBankRow(bank, selected, 1, ::toggle) }
                    } else {
                        repo.subjectChapters.filter { it.basicSubjectId == subject.id }.sortedBy { it.order }.forEach { chapter ->
                            val chapterBanks = banks.filter { it.chapterId == chapter.id }
                            if (chapterBanks.isNotEmpty()) BankRangeGroup("chapter:${chapter.id}", chapter.name, chapterBanks, selected, ::toggle, 1) {
                                val directBanks = chapterBanks.filter { it.sectionId == null }
                                if (directBanks.isNotEmpty()) BankRangeGroup("exercises:${chapter.id}", "本章习题", directBanks, selected, ::toggle, 2) {
                                    directBanks.forEach { bank -> BankRangeBankRow(bank, selected, 3, ::toggle) }
                                }
                                repo.knowledgeSections.filter { it.chapterId == chapter.id }.sortedBy { it.order }.forEach { section ->
                                    val sectionBanks = chapterBanks.filter { it.sectionId == section.id }
                                        .sortedWith(compareBy({ it.kind != BankKind.EXAMPLE }, { it.name }))
                                    if (sectionBanks.isNotEmpty()) BankRangeGroup("section:${section.id}", section.name, sectionBanks, selected, ::toggle, 2) {
                                        sectionBanks.forEach { bank -> BankRangeBankRow(bank, selected, 3, ::toggle) }
                                    }
                                }
                            }
                        }
                        val comprehensive = banks.filter { it.chapterId == null && it.sectionId == null }
                        if (comprehensive.isNotEmpty()) BankRangeGroup("comprehensive:${subject.id}", "综合部分", comprehensive, selected, ::toggle, 1) {
                            comprehensive.forEach { bank -> BankRangeBankRow(bank, selected, 2, ::toggle) }
                        }
                    }
                }
            }
        }
        if (repo.banks.isEmpty()) Text("请先在题库页创建科目和题库")
    }
}

@Composable
private fun BankRangeGroup(id: String, title: String, banks: List<QuizBank>, selected: Set<String>,
    onToggle: (Set<String>) -> Unit, depth: Int = 0, content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    val ids = banks.map { it.id }.toSet()
    val duration = LocalEffects.current.duration(AppMotion.state)
    val selection = when {
        ids.isNotEmpty() && selected.containsAll(ids) -> ToggleableState.On
        ids.any { it in selected } -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(start = (depth * 12).dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            TriStateCheckbox(selection, onClick = { onToggle(ids) }, enabled = ids.isNotEmpty(),
                modifier = Modifier.semantics { contentDescription = "选择范围 $title" })
            Column(Modifier.weight(1f).clickable(enabled = ids.isNotEmpty()) { expanded = !expanded }.padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text("${ids.size} 个题库 · 已选 ${ids.count { it in selected }} 个", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val chevronRot by animateFloatAsState(if (expanded) 180f else 0f, tween(duration), label = "树展开箭头")
            AppIconButton(
                icon = Icons.Default.ExpandMore,
                contentDescription = "展开 $title",
                onClick = { expanded = !expanded },
                enabled = ids.isNotEmpty(),
                modifier = Modifier.graphicsLayer { rotationZ = chevronRot }
            )
        }
        AnimatedVisibility(expanded, enter = fadeIn(tween(duration)) + expandVertically(tween(duration, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(duration)) + shrinkVertically(tween(duration, easing = FastOutSlowInEasing))) {
            Column(Modifier.padding(bottom = 6.dp), content = content)
        }
    }
}

@Composable
private fun BankRangeBankRow(bank: QuizBank, selected: Set<String>, depth: Int, onToggle: (Set<String>) -> Unit) {
    val example = bank.kind == BankKind.EXAMPLE
    Row(Modifier.fillMaxWidth().padding(start = (depth * 12).dp).heightIn(min = 48.dp).clickable { onToggle(setOf(bank.id)) },
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(bank.id in selected, { onToggle(setOf(bank.id)) },
            modifier = Modifier.semantics { contentDescription = "选择题库 ${bank.name}" })
        if (example) {
            ExampleBadge(Modifier.padding(end = 6.dp))
        }
        Text("${if (example) "例题" else bank.name}（${bank.questions.count { it.isReady() }} 题）", style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp))
    }
}

@Composable
internal fun PracticeSetup(repo: QuizRepository, onStart: () -> Unit, onResume: () -> Unit = onStart, onKnowledgeStart: () -> Unit = onStart, onBack: (() -> Unit)? = null) {
    val modeStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var knowledgeMode by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(repo.banks.map { it.id }.toSet()) }
    var count by rememberSaveable { mutableStateOf("20") }
    var random by rememberSaveable { mutableStateOf(true) }
    var perSection by rememberSaveable { mutableStateOf(false) }
    var sectionCount by rememberSaveable { mutableStateOf("5") }
    var error by remember { mutableStateOf("") }
    var restart by remember { mutableStateOf(false) }
    var linked by rememberSaveable { mutableStateOf<String?>(null) }
    linked?.let { id -> LinkedPracticeHost(repo, id) { linked = null } }
    val available = repo.banks.filter { it.id in selected }.sumOf { b -> b.questions.count { it.isReady() } }
    val requested = (if (perSection) sectionCount else count).toIntOrNull() ?: 0
    val sampledCount = PracticeSampling.count(repo.banks, selected, requested)
    fun start() {
        runCatching { repo.startPractice(selected, requested, if (perSection) true else random, perSection = perSection) }
            .onSuccess { if (it) onStart() else error = "无法开始，请检查题库范围和题量" }
            .onFailure { error = it.message ?: "练习保存失败，请重试" }
    }
    if (restart) ComfortAlertDialog(onDismissRequest = { restart = false }, title = { Text("开始新的练习？") }, text = { Text("现有练习将结束，已确认的题目仍保留打卡。") }, confirmButton = { AppButton(onClick = { restart = false; start() }) { Text("开始新练习") } }, dismissButton = { AppTextButton(onClick = { restart = false }) { Text("取消") } })
    val canStartRange = available > 0 && (if (perSection) requested > 0 else !random || requested > 0)
    Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar(if (knowledgeMode) "按知识点练习" else "范围练习", onBack = onBack, actions = {
        AppBarTextAction("切换模式", { knowledgeMode = !knowledgeMode })
    }) }, bottomBar = {
        if (!knowledgeMode) Box(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
                .liquidGlass(RoundedCornerShape(26.dp), MaterialTheme.colorScheme.surface.copy(alpha = .94f), 4.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                AppButton(enabled = canStartRange, onClick = { if (repo.practiceSession?.completed == false) restart = true else start() }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("开始练习")
                }
                repo.practiceSession?.takeUnless { it.completed }?.let {
                    AppTonalButton(onClick = onResume, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) { Text("继续上次练习") }
                }
            }
        }
    }) { p ->
        PageEntrance(knowledgeMode, Modifier.padding(p).consumeWindowInsets(p).fillMaxSize(), transition = PageTransition.FADE) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (knowledgeMode) modeStates.SaveableStateProvider("knowledge") { KnowledgePracticeSetup(repo, onKnowledgeStart) }
            else {
                AppCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudySectionTitle("题库范围", Icons.Default.Layers); BankTreeSelector(repo, selected) { selected = it }
                } }
                AppCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { StudySectionTitle("刷题方式", Icons.Default.Tune) }
                        AppBarIconAction(Icons.Default.SwapHoriz, "切换抽题模式", { perSection = !perSection; error = "" }, active = perSection)
                    }
                    PageEntrance(perSection, transition = PageTransition.FADE) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (perSection) {
                                Text("按小节随机抽题", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                OutlinedTextField(sectionCount, { sectionCount = it.filter(Char::isDigit).take(6) }, label = { Text("每小节题量") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                                Text("每个小节从已选题库中随机抽题，不足时全取。本章习题和综合部分按每个题库单独抽取。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                StudyCountBadge("本次抽取 $sampledCount 道 · 范围内共 $available 道完整题目")
                            } else {
                                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { listOf(true to "随机刷题", false to "顺序刷题").forEachIndexed { i, choice ->
                                    SegmentedButton(selected = random == choice.first, onClick = { random = choice.first }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(choice.second) }
                                } }
                                if (random) OutlinedTextField(count, { count = it.filter(Char::isDigit).take(6) }, label = { Text("题量") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                                StudyCountBadge("共 $available 道完整题目")
                            }
                        }
                    }
                } }
            }
            repo.linkedPractices.firstOrNull()?.let { s -> AppTonalButton(onClick = { linked = s.activitySessionId }, modifier = Modifier.fillMaxWidth()) { Text("继续关联题目练习") } }
        } }
    }
}

@Composable
internal fun PracticeScreen(repo: QuizRepository, onClose: () -> Unit, onImage: (String) -> Unit, onNote: (QuestionRef) -> Unit, onPause: () -> Unit = onClose, onEdit: ((QuestionRef) -> Unit)? = null, sessionId: String? = null) {
    val context = LocalContext.current
    fun confirm(target: Int) {
        val session = repo.practiceFor(sessionId) ?: return
        val id = session.questions[session.index].question.id
        val message = when {
            id !in session.revealedIds -> "请先查看参考答案，再切换题目"
            session.gradeDrafts[id] == null -> "请先完成本题自评，再切换题目"
            !repo.movePractice(target, sessionId) -> "复习进度保存失败，请重试"
            else -> null
        }
        message?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    }
    val s = repo.practiceFor(sessionId)
    if (s == null) { LaunchedEffect(Unit) { onClose() }; return }
    if (s.completed) { ResultScreen(s.committed.values, onClose); return }
    val snapshot = s.questions[s.index]
    val liveRef = repo.liveQuestion(snapshot.bankId, snapshot.question.id)
    val ref = when {
        snapshot.question.id in s.committed -> snapshot
        sessionId == null -> repo.currentQuestion(snapshot)
        else -> liveRef
    }
    if (ref == null) { LaunchedEffect(Unit) { onClose() }; return }
    val id = ref.question.id
    var knowledgePanel by rememberSaveable(id) { mutableStateOf(false) }
    if (knowledgePanel) QuestionKnowledgePanel(repo, ref, onDismiss = { knowledgePanel = false }, onImage = onImage)
    val revealed = id in s.revealedIds
    val grade = s.gradeDrafts[id]
    val revealDuration = LocalEffects.current.duration(280)
    var ending by rememberSaveable { mutableStateOf(false) }
    val accents = LocalAppAccents.current
    var lastIndex by remember(s.activitySessionId) { mutableIntStateOf(s.index) }
    val questionTransition = remember(s.index) {
        val t = when {
            s.index > lastIndex -> PageTransition.PUSH
            s.index < lastIndex -> PageTransition.POP
            else -> PageTransition.FADE
        }
        lastIndex = s.index
        t
    }
    if (ending) ComfortAlertDialog(onDismissRequest = { ending = false }, title = { Text("结束本次练习？") },
        text = { Text(if (sessionId == null || sessionId == KNOWLEDGE_PRACTICE_SESSION_ID) "已确认的题目会计入学习打卡。点击左上角退出可以保留进度，稍后继续。"
            else "已确认的题目会计入学习打卡。返回知识页面时，未自评的题目不计数。") },
        confirmButton = { AppDestructiveButton(onClick = { ending = false; onClose() }) { Text("结束练习") } },
        dismissButton = { AppTextButton(onClick = { ending = false }) { Text("继续练习") } })
    BackHandler { onPause() }
    val scroll = rememberQuestionScroll(id)
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        Column {
        AppTopBar(
            title = "${if (sessionId == KNOWLEDGE_PRACTICE_SESSION_ID) "知识点练习" else s.source.label} ${s.index + 1}/${s.questions.size}",
            titleStyle = MaterialTheme.typography.titleMedium,
            onBack = onPause, backIcon = Icons.Default.Close, backLabel = "退出",
            actions = {
                if (liveRef != null) AppBarIconAction(KnowledgeIcon, "知识库", { knowledgePanel = true })
                if (onEdit != null) AppBarIconAction(Icons.Default.Edit, "编辑本题", { onEdit(ref) }, enabled = repo.banks.any { b -> b.id == ref.bankId && b.questions.any { it.id == id } })
                AppBarIconAction(if (repo.hasNote(id)) Icons.Default.EditNote else Icons.Default.NoteAdd, "知识", { onNote(ref) }, enabled = liveRef != null)
                val isFav = repo.isFavorite(ref)
                AppBarIconAction(if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    "收藏夹", { repo.toggleFavorite(ref) }, active = isFav, activeTint = accents.rose)
            }
        )
        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            StudyProgressHeader("第 ${ref.question.number.ifBlank { "—" }} 题 · ${ref.bankName}",
                (s.index + 1).toFloat() / s.questions.size)
        }
        }
    }, bottomBar = {
        Box(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
                .liquidGlass(RoundedCornerShape(28.dp), MaterialTheme.colorScheme.surface.copy(alpha = .94f), 4.dp)
        ) {
            val dockDur = LocalEffects.current.duration(AppMotion.state)
            AnimatedContent(
                targetState = revealed,
                transitionSpec = {
                    if (dockDur == 0) fadeIn(snap()) togetherWith fadeOut(snap())
                    else (fadeIn(tween(dockDur)) + slideInVertically(tween(dockDur, easing = AppMotion.arrival)) { it / 3 })
                        .togetherWith(fadeOut(tween(dockDur / 2)) + slideOutVertically(tween(dockDur / 2)) { -it / 4 })
                },
                label = "底部操作切换"
            ) { isRevealed ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!isRevealed) {
                        AppButton(onClick = { repo.revealPractice(sessionId) }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Icon(Icons.Default.Visibility, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("查看参考答案")
                        }
                    } else {
                        if (grade == null) Text("请先在上方完成自评", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.align(Alignment.CenterHorizontally))
                        AppButton(enabled = grade != null, onClick = { confirm(s.index + 1) }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(if (s.index == s.questions.lastIndex) "完成练习" else "确认并进入下一题")
                            Spacer(Modifier.width(6.dp))
                            Icon(if (s.index == s.questions.lastIndex) Icons.Default.DoneAll else Icons.Default.ChevronRight, null, Modifier.size(19.dp))
                        }
                    }
                }
            }
        }
    }) { p ->
      PageEntrance(id, Modifier.padding(p).consumeWindowInsets(p).fillMaxSize(), transition = questionTransition) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(AppLayout.page), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ReadingCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudySectionTitle("题面", Icons.Default.Description)
                    QuestionContentView(ref.question.prompt, Modifier.fillMaxWidth(), onImage)
                    QuestionKnowledgeTags(repo, id, snapshotTags = s.knowledgeTagSnapshots[id].orEmpty(), snapshotCaptured = liveRef == null && id in s.knowledgeTagSnapshots)
                }
            }
            AnimatedVisibility(revealed,
                enter = fadeIn(tween(revealDuration)) + expandVertically(tween(revealDuration, easing = AppMotion.arrival)),
                exit = fadeOut(tween(0))) {
              Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ReadingCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudySectionTitle("参考答案", Icons.Default.CheckCircleOutline)
                        QuestionContentView(ref.question.answer, Modifier.fillMaxWidth(), onImage)
                    }
                }
                Text(if (id in s.committed) "本题已结算，自评已锁定。" else "请根据最终作答自评，点击底部按钮确认并计入学习打卡。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val locked = id in s.committed
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val correctSelected = grade == true
                    val wrongSelected = grade == false
                    val scheme = MaterialTheme.colorScheme
                    val haptics = LocalAppHaptics.current
                    val animDur = LocalEffects.current.duration(AppMotion.state)
                    val correctBg by animateColorAsState(if (correctSelected) accents.success else scheme.surfaceContainerHigh, tween(animDur), label = "答对底色")
                    val correctFg by animateColorAsState(if (correctSelected) Color.White else scheme.onSurface, tween(animDur), label = "答对文字")
                    val wrongBg by animateColorAsState(if (wrongSelected) scheme.error else scheme.surfaceContainerHigh, tween(animDur), label = "答错底色")
                    val wrongFg by animateColorAsState(if (wrongSelected) scheme.onError else scheme.onSurface, tween(animDur), label = "答错文字")
                    val correctScale by animateFloatAsState(if (correctSelected) 1.02f else if (wrongSelected) .97f else 1f, if (animDur == 0) snap() else AppMotion.snappySpring, label = "答对弹性")
                    val wrongScale by animateFloatAsState(if (wrongSelected) 1.02f else if (correctSelected) .97f else 1f, if (animDur == 0) snap() else AppMotion.snappySpring, label = "答错弹性")
                    AppButton(
                        enabled = !locked,
                        onClick = { haptics.confirm(); repo.gradePractice(true, sessionId) },
                        shape = AppButtonStyle.pillShape,
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).graphicsLayer { scaleX = correctScale; scaleY = correctScale },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = correctBg,
                            contentColor = correctFg,
                            disabledContainerColor = if (correctSelected) accents.success.copy(alpha = .75f) else scheme.surfaceVariant.copy(alpha = .5f),
                            disabledContentColor = if (correctSelected) Color.White else scheme.onSurfaceVariant
                        ),
                        elevation = ButtonDefaults.buttonElevation(if (correctSelected) 2.dp else 0.dp)
                    ) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("我答对了")
                    }
                    AppButton(
                        enabled = !locked,
                        onClick = { haptics.reject(); repo.gradePractice(false, sessionId) },
                        shape = AppButtonStyle.pillShape,
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).graphicsLayer { scaleX = wrongScale; scaleY = wrongScale },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = wrongBg,
                            contentColor = wrongFg,
                            disabledContainerColor = if (wrongSelected) scheme.error.copy(alpha = .75f) else scheme.surfaceVariant.copy(alpha = .5f),
                            disabledContentColor = if (wrongSelected) scheme.onError else scheme.onSurfaceVariant
                        ),
                        elevation = ButtonDefaults.buttonElevation(if (wrongSelected) 2.dp else 0.dp)
                    ) {
                        Icon(Icons.Default.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("我答错了")
                    }
                }
              }
            }
            AnswerCard(
                s.questions.map { q ->
                    when {
                        q.question.id in s.committed -> if (s.committed[q.question.id] == true) AnswerCardState.CORRECT else AnswerCardState.WRONG
                        q.question.id in s.gradeDrafts -> if (s.gradeDrafts[q.question.id] == true) AnswerCardState.CORRECT else AnswerCardState.WRONG
                        q.question.id in s.revealedIds -> AnswerCardState.PENDING_GRADE
                        else -> AnswerCardState.NOT_VIEWED
                    }
                },
                s.index
            ) { if (it != s.index) confirm(it) }
            AppDestructiveTextButton(onClick = { ending = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("结束本次练习") }
        }
      }
    }
}

@Composable
internal fun AnswerCard(states: List<AnswerCardState>, current: Int, onClick: (Int) -> Unit) {
    val list = rememberLazyListState()
    val effects = LocalEffects.current
    val haptics = LocalAppHaptics.current
    LaunchedEffect(current) {
        if (effects.duration(AppMotion.state) == 0) list.scrollToItem(current)
        else list.animateScrollToItem(current)
    }
    AppCard(Modifier.fillMaxWidth(), role = CardRole.STATISTIC) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StudySectionTitle("答题卡", Icons.Default.GridView)
        LazyRow(Modifier.fillMaxWidth(), state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(states, key = { index, _ -> index }) { i, state ->
                val background by animateColorAsState(when {
                    i == current -> MaterialTheme.colorScheme.primaryContainer
                    state == AnswerCardState.CORRECT -> LocalAppAccents.current.success.copy(alpha = .22f)
                    state == AnswerCardState.WRONG -> MaterialTheme.colorScheme.errorContainer.copy(alpha = .50f)
                    else -> MaterialTheme.colorScheme.surface
                }, tween(effects.duration(AppMotion.state)), label = "答题状态")
                AssistChip(onClick = { haptics.tick(); onClick(i) }, label = { Text("${i + 1} ${state.label}") },
                    modifier = Modifier.heightIn(min = 48.dp).pressFeedback().semantics { selected = i == current },
                    border = BorderStroke(if (i == current) 1.5.dp else .5.dp, if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    colors = AssistChipDefaults.assistChipColors(containerColor = background))
            }
        }
      }
    }
}

@Composable
internal fun ResultScreen(results: Collection<Boolean>, onClose: () -> Unit) {
    BackHandler { onClose() }
    val correct = results.count { it }
    val rate = if (results.isEmpty()) 0 else correct * 100 / results.size
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(if (entered) rate / 100f else 0f,
        tween(LocalEffects.current.duration(650), easing = FastOutSlowInEasing), label = "完成进度")
    val animatedRate by animateIntAsState(if (entered) rate else 0,
        tween(LocalEffects.current.duration(650), easing = FastOutSlowInEasing), label = "正确率")
    PageEntrance(Unit, Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(72.dp).background(Brush.radialGradient(listOf(
                MaterialTheme.colorScheme.primary.copy(alpha = .20f), Color.Transparent)), CircleShape),
                contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.DoneAll, null, Modifier.padding(18.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("已完成", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text("自评 ${results.size} 题 · 正确 $correct · 错误 ${results.size - correct}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            AppCard(Modifier.fillMaxWidth(), role = CardRole.STATISTIC) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(152.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize(), strokeWidth = 8.dp,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = .10f), strokeCap = StrokeCap.Round)
                        Icon(Icons.Default.Check, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text("正确率 $animatedRate%", style = MaterialTheme.typography.headlineMedium)
                    Text("已计入学习打卡", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AppButton(onClick = onClose, shape = AppButtonStyle.pillShape, modifier = Modifier.padding(top = 24.dp).fillMaxWidth().heightIn(min = 56.dp)) { Text("返回首页") }
        }
    }
}

@Composable
internal fun StudySectionTitle(text: String, icon: ImageVector) {
    val accents = LocalAppAccents.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).background(Brush.linearGradient(listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = .16f), accents.mint.copy(alpha = .10f))), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun StudyCountBadge(text: String) {
    val accents = LocalAppAccents.current
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = .075f),
        border = BorderStroke(.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = .12f))) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CheckCircleOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Save the viewed question alongside scroll; returning from notes preserves the position. */
@Composable
internal fun rememberQuestionScroll(identity: String): androidx.compose.foundation.ScrollState {
    val scroll = rememberScrollState()
    var previous by rememberSaveable { mutableStateOf(identity) }
    LaunchedEffect(identity) {
        if (previous != identity) { scroll.scrollTo(0); previous = identity }
    }
    return scroll
}
