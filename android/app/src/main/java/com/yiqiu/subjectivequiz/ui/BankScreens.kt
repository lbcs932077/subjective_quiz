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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun BankManager(repo: QuizRepository, onBack: () -> Unit, onRecord: (String) -> Unit, onBank: (String) -> Unit) {
    var composite by rememberSaveable { mutableStateOf(false) }
    var subjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var chapterId by rememberSaveable { mutableStateOf<String?>(null) }
    var sectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var comprehensiveSubjects by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(emptySet<String>()) }
    var exerciseChapters by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(emptySet<String>()) }
    var createBasic by remember { mutableStateOf(false) }
    var createComposite by remember { mutableStateOf(false) }
    var manageSubject by remember { mutableStateOf<Subject?>(null) }
    var editComposite by remember { mutableStateOf<CompositeSubject?>(null) }
    var manageChapter by remember { mutableStateOf<SubjectChapter?>(null) }
    var manageSection by remember { mutableStateOf<SubjectSection?>(null) }
    var createChapter by remember { mutableStateOf(false) }
    var createSection by remember { mutableStateOf(false) }
    var sortingChapters by rememberSaveable { mutableStateOf(false) }
    var sortingSections by rememberSaveable { mutableStateOf(false) }
    var createBank by remember { mutableStateOf(false) }
    var manageBank by remember { mutableStateOf<QuizBank?>(null) }
    var deleteBankImpact by remember { mutableStateOf<Pair<QuizBank, DeleteImpact>?>(null) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val listStates = rememberSaveableStateHolder()
    val subject = repo.subjects.firstOrNull { it.id == subjectId }
    val library = subjectId?.let(::subjectKnowledgeLibraryId)
    val chapter = repo.subjectChapters.firstOrNull { it.id == chapterId && it.basicSubjectId == subjectId }
    val section = repo.knowledgeSections.firstOrNull { it.id == sectionId && it.chapterId == chapterId }
    // Reset stale navigation IDs if deleted from another tab (e.g., KnowledgeDirectory).
    LaunchedEffect(subjectId, chapterId, sectionId, repo.subjects.size, repo.subjectChapters.size, repo.knowledgeSections.size) {
        if (subjectId != null && repo.subjects.none { it.id == subjectId }) { subjectId = null; chapterId = null; sectionId = null }
        else if (chapterId != null && repo.subjectChapters.none { it.id == chapterId && it.basicSubjectId == subjectId }) { chapterId = null; sectionId = null }
        else if (sectionId != null && repo.knowledgeSections.none { it.id == sectionId && it.chapterId == chapterId }) { sectionId = null }
    }
    val comprehensive = subjectId in comprehensiveSubjects
    val chapterExercises = chapterId in exerciseChapters
    var navTransition by remember { mutableStateOf(PageTransition.FADE) }
    val route = "$subjectId:$chapterId:$sectionId:$composite:$comprehensive:$chapterExercises"
    fun back() {
        navTransition = PageTransition.POP
        when {
            sectionId != null -> sectionId = null
            chapterId != null -> chapterId = null
            subjectId != null -> subjectId = null
            else -> onBack()
        }
    }
    BackHandler { back() }
    if (createBasic) NameDialog("创建基础科目", name, { name = it }, "创建", { repo.createBasicSubject(name); createBasic = false; composite = false }, { createBasic = false })
    if (createComposite) CompositeSubjectDialog(repo, onDismiss = { createComposite = false }, onSaved = { createComposite = false; composite = true })
    editComposite?.let { CompositeSubjectDialog(repo, it, { editComposite = null }, { editComposite = null; manageSubject = null }) }
    if (createChapter && library != null) ChapterEditDialog(repo, library, onDismiss = { createChapter = false })
    if (sortingChapters && library != null) ChapterOrderSheet(repo, library) { sortingChapters = false }
    if (createSection && chapter != null) SectionEditDialog(repo, chapter.id, onDismiss = { createSection = false })
    if (sortingSections && chapter != null) SectionOrderSheet(repo, chapter.id) { sortingSections = false }
    manageChapter?.let { ChapterEditDialog(repo, it.libraryId, it) { manageChapter = null } }
    manageSection?.let { SectionEditDialog(repo, it.chapterId, it) { manageSection = null } }
    manageSubject?.let { s ->
        SubjectManageDialog(
            repo = repo,
            subject = s,
            onEditComposite = { editComposite = it },
            onDismiss = { manageSubject = null }
        )
    }
    deleteBankImpact?.let { (b, impact) ->
        CascadeDeleteDialog(
            impact = impact,
            error = error,
            onConfirm = {
                runCatching { repo.deleteBank(b.id) }
                    .onSuccess { deleteBankImpact = null; manageBank = null }
                    .onFailure { error = it.message.orEmpty() }
            },
            onDismiss = { deleteBankImpact = null; error = "" }
        )
    }
    if (createBank && subject != null) ComfortAlertDialog(onDismissRequest = { createBank = false }, title = { Text("新建题库") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("题库名称") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            Text(section?.name ?: chapter?.let { "${it.name} · 本章习题" } ?: "综合部分", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { AppButton(enabled = name.isNotBlank(), onClick = {
        runCatching {
            repo.createBank(name, subject.id, if (repo.isComposite(subject.id) || comprehensive) null else chapterId,
                if (repo.isComposite(subject.id) || comprehensive) null else sectionId)
        }.onSuccess { createBank = false; onBank(it.id) }.onFailure { error = it.message.orEmpty() }
    }) { Text("创建") } }, dismissButton = { AppTextButton(onClick = { createBank = false }) { Text("取消") } })
    manageBank?.let { b ->
        if (deleteBankImpact == null) ComfortAlertDialog(onDismissRequest = { manageBank = null }, title = { Text("管理题库") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it; error = "" }, label = { Text("题库名称") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                if (!repo.isComposite(b.subjectId)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                    Text("移动到其他位置", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AppTonalButton(onClick = { runCatching { repo.moveBank(b.id, b.subjectId!!, null, null) }
                        .onSuccess { manageBank = null }.onFailure { error = it.message.orEmpty() } },
                        shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, modifier = Modifier.fillMaxWidth()) { Text("综合部分") }
                    repo.subjectChapters.filter { it.basicSubjectId == b.subjectId }.sortedBy { it.order }.forEach { c ->
                        Text(c.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                        AppOutlinedButton(onClick = { runCatching { repo.moveBank(b.id, b.subjectId!!, c.id, null) }
                            .onSuccess { manageBank = null }.onFailure { error = it.message.orEmpty() } },
                            shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, modifier = Modifier.fillMaxWidth()) { Text("本章习题") }
                        repo.knowledgeSections.filter { it.chapterId == c.id }.sortedBy { it.order }.forEach { s ->
                            AppTextButton(onClick = { runCatching { repo.moveBank(b.id, b.subjectId!!, c.id, s.id) }
                                .onSuccess { manageBank = null }.onFailure { error = it.message.orEmpty() } },
                                modifier = Modifier.fillMaxWidth()) { Text(s.name) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                AppDestructiveTextButton(
                    onClick = {
                        error = ""
                        repo.previewDelete(DeleteTarget.Bank(b.id))?.let { deleteBankImpact = b to it }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("删除题库")
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { AppButton(enabled = name.isNotBlank(), onClick = { runCatching { repo.renameBank(b.id, name) }
            .onSuccess { manageBank = null }.onFailure { error = it.message.orEmpty() } }) { Text("保存名称") } }, dismissButton = { AppTextButton(onClick = { manageBank = null }) { Text("关闭") } })
    }
    val accents = LocalAppAccents.current
    Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar(
        title = if (subject == null) "科目管理" else section?.name ?: chapter?.name ?: subject.name,
        onBack = if (subject != null) ::back else null,
        actions = {
            if (subject == null) SubjectKindToggle(composite) { navTransition = PageTransition.FADE; composite = it }
            else if (!repo.isComposite(subject.id) && chapterId == null) AppTonalButton(
                onClick = { navTransition = PageTransition.FADE; comprehensiveSubjects = if (comprehensive) comprehensiveSubjects - subject.id else comprehensiveSubjects + subject.id },
                shape = AppButtonStyle.pillShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(if (comprehensive) "综合部分" else "分章部分", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(5.dp))
                Icon(Icons.Default.SwapHoriz, "切换分章和综合部分", Modifier.size(17.dp))
            }
            else if (chapter != null && sectionId == null) AppTonalButton(
                onClick = { navTransition = PageTransition.FADE; exerciseChapters = if (chapter.id in exerciseChapters) exerciseChapters - chapter.id else exerciseChapters + chapter.id },
                shape = AppButtonStyle.pillShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(if (chapterExercises) "本章习题" else "小节", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(5.dp))
                Icon(Icons.Default.SwapHoriz, null, Modifier.size(17.dp))
            }
        }
    ) }) { padding ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomBarClearance.current
        PageEntrance(route, Modifier.padding(padding).consumeWindowInsets(padding), transition = navTransition) {
        listStates.SaveableStateProvider(route) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = AppLayout.page, end = AppLayout.page, top = AppLayout.page, bottom = AppLayout.page + bottomInset), verticalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
            if (subject == null) {
                item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton(onClick = { name = ""; createBasic = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("创建基础科目", maxLines = 1)
                    }
                    AppOutlinedButton(onClick = { createComposite = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.AccountTree, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("创建综合科目", maxLines = 1)
                    }
                } }
                val list = repo.subjects.filter { repo.isComposite(it.id) == composite }
                items(list, key = { it.id }) { s -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(240)))) {
                    CatalogRow(s.name, buildString {
                        append("${repo.subjectBankCount(s.id)} 个题库")
                        if (!repo.isComposite(s.id)) append(" · ${repo.subjectExampleQuestionCount(s.id)} 道例题")
                        append(" · ${repo.subjectQuestionCount(s.id)} 题")
                    }, { navTransition = PageTransition.PUSH; subjectId = s.id; chapterId = null; sectionId = null }, { name = s.name; error = ""; manageSubject = s },
                        leadingIcon = if (repo.isComposite(s.id)) Icons.Default.AccountTree else Icons.Default.School,
                        accent = if (repo.isComposite(s.id)) accents.mint else MaterialTheme.colorScheme.primary)
                } }
                if (list.isEmpty()) item { EmptyMessage(if (composite) "还没有综合科目，可以选择基础科目创建。" else "创建一个基础科目，同时生成它的知识库。") }
            } else {
                if (!repo.isComposite(subject.id) && !comprehensive && chapterId == null) {
                    val chapters = repo.subjectChapters.filter { it.libraryId == library }.sortedBy { it.order }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppTonalButton(onClick = { createChapter = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("新建章节") }
                        AppOutlinedButton(enabled = chapters.size > 1, onClick = { sortingChapters = true }, shape = AppButtonStyle.pillShape) { Icon(Icons.Default.SwapVert, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("调整顺序") }
                    } }
                    items(chapters, key = { it.id }) { c -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(260)))) {
                        CatalogRow(c.name, "${repo.knowledgeSections.count { it.chapterId == c.id }} 个小节 · ${repo.banks.count { it.chapterId == c.id && it.kind == BankKind.REGULAR }} 个题库 · ${repo.banks.filter { it.chapterId == c.id && it.kind == BankKind.EXAMPLE }.sumOf { it.questions.size }} 道例题", { navTransition = PageTransition.PUSH; chapterId = c.id; sectionId = null }, { manageChapter = c }, leadingIcon = Icons.Default.Bookmarks)
                    } }
                    if (chapters.isEmpty()) item { EmptyMessage("新建章节后，可添加小节或本章习题。") }
                } else if (chapter != null && sectionId == null && !chapterExercises) {
                    val sections = repo.knowledgeSections.filter { it.chapterId == chapter.id }.sortedBy { it.order }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppTonalButton(onClick = { createSection = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("新建小节") }
                        AppOutlinedButton(enabled = sections.size > 1, onClick = { sortingSections = true }, shape = AppButtonStyle.pillShape) { Icon(Icons.Default.SwapVert, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("调整顺序") }
                    } }
                    items(sections, key = { it.id }) { s -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(260)))) {
                        CatalogRow(s.name, "${repo.banks.count { it.sectionId == s.id && it.kind == BankKind.REGULAR }} 个题库 · ${repo.exampleQuestionCount(s.id)} 道例题 · ${repo.knowledge.count { it.sectionId == s.id }} 个知识点", { navTransition = PageTransition.PUSH; sectionId = s.id }, { manageSection = s }, leadingIcon = Icons.Default.FolderOpen, accent = accents.mint)
                    } }
                    if (sections.isEmpty()) item { EmptyMessage("新建小节后，可在小节中创建题库；章级题库请切换到“本章习题”。") }
                } else {
                    val targetChapter = if (comprehensive || repo.isComposite(subject.id)) null else chapterId
                    val targetSection = if (comprehensive || repo.isComposite(subject.id)) null else sectionId
                    val sectionBanks = repo.banks.filter { it.subjectId == subject.id && it.chapterId == targetChapter && it.sectionId == targetSection }
                    val example = sectionBanks.firstOrNull { it.kind == BankKind.EXAMPLE }
                    val regularBanks = sectionBanks.filter { it.kind == BankKind.REGULAR }
                    if (example != null) item(key = "example-bank:${example.id}") {
                        ExampleBankCard(example, onClick = { onBank(example.id) })
                    }
                    item { AppButton(onClick = { name = ""; error = ""; createBank = true }, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (targetSection == null) "新建题库" else "新建普通题库") } }
                    if (regularBanks.isNotEmpty()) item {
                        Text(if (targetSection == null) "题库列表" else "本小节题库", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    items(regularBanks, key = { it.id }) { b -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(240)))) {
                        CatalogRow(b.name, "${b.questions.size} 题 · ${b.questions.count { it.isReady() }} 题可练习", { onBank(b.id) }, { name = b.name; error = ""; manageBank = b }, leadingIcon = Icons.Default.Book)
                    } }
                    if (regularBanks.isEmpty()) item { EmptyMessage(if (targetSection == null) "还没有题库。创建题库后即可开始录题。" else "还没有普通题库。上方例题库已自动创建。") }
                }
            }
        } } }
    }
}

@Composable
internal fun BankScreen(repo: QuizRepository, bankId: String?, onBack: () -> Unit, onRecord: () -> Unit, onEdit: (Question) -> Unit, onImage: (String) -> Unit, onNote: (QuestionRef) -> Unit) {
    val bank = repo.banks.firstOrNull { it.id == bankId }
    val exampleMode = bank?.kind == BankKind.EXAMPLE
    val sectionTitle = bank?.sectionId?.let { id -> repo.knowledgeSections.firstOrNull { it.id == id }?.title }
    var search by rememberSaveable { mutableStateOf("") }
    var showKnowledge by remember { mutableStateOf(false) }
    if (showKnowledge) KnowledgeBrowser(repo, bankId?.let { repo.knowledgeScope(it) }, onDismiss = { showKnowledge = false },
        initialLibraryId = bankId?.let { repo.libraryForBank(it) })
    var delete by remember { mutableStateOf<Question?>(null) }
    var deleteBank by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf("") }
    delete?.let { q ->
        val impact = remember(bankId, q.id) { bankId?.let { repo.previewDelete(DeleteTarget.Question(it, q.id)) } }
        if (impact != null) {
            CascadeDeleteDialog(
                impact = impact,
                error = deleteError,
                onConfirm = {
                    runCatching { repo.deleteQuestion(bankId!!, q.id) }
                        .onSuccess { delete = null; deleteError = "" }
                        .onFailure { deleteError = it.message.orEmpty() }
                },
                onDismiss = { delete = null; deleteError = "" }
            )
        }
    }
    if (deleteBank && bank != null && !exampleMode) {
        val impact = remember(bank.id, bank.questions.size) { repo.previewDelete(DeleteTarget.Bank(bank.id)) }
        if (impact != null) {
            CascadeDeleteDialog(
                impact = impact,
                error = deleteError,
                onConfirm = {
                    runCatching { repo.deleteBank(bank.id) }
                        .onSuccess { deleteBank = false; deleteError = ""; onBack() }
                        .onFailure { deleteError = it.message.orEmpty() }
                },
                onDismiss = { deleteBank = false; deleteError = "" }
            )
        }
    }
    val accents = LocalAppAccents.current
    var bankMenu by remember { mutableStateOf(false) }
    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        AppTopBar(
            title = if (exampleMode) "例题${sectionTitle?.let { " · $it" } ?: ""}" else bank?.name ?: "题库",
            onBack = onBack,
            actions = {
                if (!exampleMode) Box {
                    AppBarIconAction(Icons.Default.MoreVert, "题库操作", { bankMenu = true }, enabled = bank != null)
                    DropdownMenu(expanded = bankMenu, onDismissRequest = { bankMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("删除题库", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { bankMenu = false; deleteBank = true }
                        )
                    }
                }
                AppBarIconAction(KnowledgeIcon, "知识库", { showKnowledge = true }, enabled = bank != null)
                AppBarTextAction(if (exampleMode) "继续录例题" else "继续录题", onRecord, enabled = bank != null, primary = true,
                    accent = if (exampleMode) accents.amber else null)
            }
        )
    }) { p ->
        if (bank == null) Box(Modifier.padding(p).padding(AppLayout.page)) { EmptyMessage("题库不存在") }
        else Column(Modifier.padding(p).fillMaxSize().padding(horizontal = AppLayout.page)) {
            if (exampleMode) AppCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), role = CardRole.READING,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = accents.amber.copy(alpha = .065f))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExampleBadge()
                    Text("自动排到知识点题目首位", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = .94f),
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                label = { Text("搜索题号或内容") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (search.isNotEmpty()) ({ AppIconButton(Icons.Default.Close, "清空搜索", { search = "" }, iconSize = 18.dp) }) else null,
                modifier = Modifier.fillMaxWidth()
            )
            val qs = bank.questions.filter { search.isBlank() || it.number.contains(search, true) || it.prompt.searchText().contains(search, true) || it.answer.searchText().contains(search, true) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(qs, key = { it.id }) { q ->
                    val isFav = repo.favorites.any { it.bankId == bank.id && it.question.id == q.id }
                    Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(240)))) {
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (exampleMode) ExampleBadge()
                                    Text("第 ${q.number.ifBlank { "—" }} 题", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    if (!q.isReady()) Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.errorContainer.copy(alpha = .65f)) {
                                        Text("待补全", Modifier.padding(horizontal = 8.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                if (exampleMode) {
                                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("题面", style = MaterialTheme.typography.labelMedium, color = accents.amber)
                                        if (q.prompt.isValid()) QuestionContentView(q.prompt, onImageClick = onImage, showCopy = false)
                                        else Text("暂无题面内容", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .85f),
                                            border = androidx.compose.foundation.BorderStroke(.8.dp, accents.amber.copy(alpha = .24f))
                                        ) {
                                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text("参考答案", style = MaterialTheme.typography.labelMedium, color = accents.success)
                                                if (q.answer.isValid()) QuestionContentView(q.answer, onImageClick = onImage, showCopy = false)
                                                else Text("暂无参考答案", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                } else {
                                    QuestionPreviewView(q.prompt, onImage)
                                }
                                QuestionKnowledgeTags(repo, q.id)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .40f))
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AppTonalButton(onClick = { onEdit(q) }, shape = AppButtonStyle.pillShape, contentPadding = AppButtonStyle.compactPadding) {
                                        Icon(Icons.Default.Visibility, "查看", Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(if (exampleMode) "查看例题" else "查看题目", style = MaterialTheme.typography.labelLarge)
                                    }
                                    AppOutlinedButton(onClick = { onNote(QuestionRef(bank.id, bank.name, q)) }, shape = AppButtonStyle.pillShape, contentPadding = AppButtonStyle.compactPadding) {
                                        Icon(if (repo.hasNote(q.id)) Icons.Default.EditNote else Icons.Default.NoteAdd, "知识", Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(if (repo.hasNote(q.id)) "本题知识" else "添加知识", style = MaterialTheme.typography.labelLarge)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    AppIconButton(
                                        icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "收藏夹",
                                        onClick = { repo.toggleFavorite(QuestionRef(bank.id, bank.name, q)) },
                                        active = isFav,
                                        activeTint = accents.rose
                                    )
                                    AppIconButton(
                                        icon = Icons.Default.DeleteOutline,
                                        contentDescription = "删除",
                                        onClick = { delete = q },
                                        destructive = true
                                    )
                                }
                            }
                        }
                    }
                }
                if (qs.isEmpty()) item {
                    EmptyMessage(
                        if (search.isBlank()) {
                            if (exampleMode) "还没有例题，可在知识点页或录题时将题目设为例题。"
                            else "还没有题目，点击右上角开始录题。"
                        } else "没有匹配的题目。可以换个关键词试试。"
                    )
                }
            }
        }
    }
}

