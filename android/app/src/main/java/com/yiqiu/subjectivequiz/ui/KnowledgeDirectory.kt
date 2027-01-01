@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.lerp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import com.yiqiu.subjectivequiz.state.AiCredentialStore
import com.yiqiu.subjectivequiz.state.knowledgeAiCacheScope

@Composable
internal fun KnowledgeDirectory(repo: QuizRepository, initialLibraryId: String? = null,
    onDismiss: (() -> Unit)? = null, subjectId: String? = null, selectedIds: Set<String> = emptySet(),
    onAdd: ((List<KnowledgeEntry>) -> Unit)? = null, closeOnAdd: Boolean = true,
    onBackRequest: ((() -> Unit) -> Unit)? = null, onDirtyChange: ((Boolean) -> Unit)? = null,
    onManageSubjects: (() -> Unit)? = null, initialSectionId: String? = null, initialChapterId: String? = null, allowRecording: Boolean = true, onRecordSection: ((String,String)->Unit)? = null, excludedKnowledgeIds: Set<String> = emptySet()) {
    val initial = repo.knowledgeLibraries.firstOrNull { it.id == initialLibraryId }
    val initialSection = repo.knowledgeSections.firstOrNull { it.id == initialSectionId &&
        (initial == null || it.libraryId == initial.id) && (subjectId == null || it.basicSubjectId in repo.basicIdsForSubject(subjectId)) }
    val initialChapter = repo.subjectChapters.firstOrNull { it.id == (initialSection?.chapterId ?: initialChapterId) &&
        (initial == null || it.libraryId == initial.id) && (subjectId == null || it.basicSubjectId in repo.basicIdsForSubject(subjectId)) }
    var currentSubject by rememberSaveable { mutableStateOf(initial?.subjectId ?: subjectId ?: initialChapter?.basicSubjectId) }
    var currentLibrary by rememberSaveable { mutableStateOf(initial?.id ?: initialChapter?.libraryId ?: subjectId?.takeIf { !repo.isComposite(it) }?.let(::subjectKnowledgeLibraryId)) }
    var currentChapter by rememberSaveable { mutableStateOf(initialChapter?.id) }
    var currentSection by rememberSaveable { mutableStateOf(initialSection?.id) }
    val listStates = rememberSaveableStateHolder()
    var composite by rememberSaveable { mutableStateOf(repo.isComposite(subjectId)) }
    var query by rememberSaveable { mutableStateOf("") }
    var aiMode by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(emptySet<String>()) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<KnowledgeEntry?>(null) }
    var placing by remember { mutableStateOf<KnowledgeEntry?>(null) }
    var record by rememberSaveable { mutableStateOf(false) }
    var recordDraftId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftRevision by remember { mutableIntStateOf(0) }
    val draftContext=LocalContext.current
    val draftStore=remember { com.yiqiu.subjectivequiz.state.KnowledgeDraftStore(draftContext) }
    var recordChapter by rememberSaveable { mutableStateOf<String?>(null) }
    var recordParent by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingChapter by remember { mutableStateOf(false) }
    var creatingSection by remember { mutableStateOf(false) }
    var editSection by remember { mutableStateOf<SubjectSection?>(null) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var editChapter by remember { mutableStateOf<KnowledgeChapter?>(null) }
    var manageSubject by remember { mutableStateOf<Subject?>(null) }
    var editComposite by remember { mutableStateOf<CompositeSubject?>(null) }
    LaunchedEffect(currentSubject, currentLibrary, currentChapter, currentSection, repo.subjects.size, repo.subjectChapters.size, repo.knowledgeSections.size) {
        if (currentSubject != null && repo.subjects.none { it.id == currentSubject }) {
            currentSubject = null; currentLibrary = null; currentChapter = null; currentSection = null
        } else if (currentLibrary != null && repo.knowledgeLibraries.none { it.id == currentLibrary }) {
            currentLibrary = null; currentChapter = null; currentSection = null
        } else if (currentChapter != null && repo.subjectChapters.none { it.id == currentChapter && it.libraryId == currentLibrary }) {
            currentChapter = null; currentSection = null
        } else if (currentSection != null && repo.knowledgeSections.none { it.id == currentSection && it.chapterId == currentChapter }) {
            currentSection = null
        }
    }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var reviewImage by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var scopePicker by rememberSaveable { mutableStateOf(false) }
    var openingDetail by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    var associating by remember { mutableStateOf(false) }
    var associationError by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val search = remember { KnowledgeSearchState() }
    val coroutineScope = rememberCoroutineScope()
    val libraries = if (currentLibrary != null) repo.knowledgeLibraries.filter { it.id == currentLibrary }
        else repo.librariesForSubject(currentSubject ?: subjectId)
    val browseCorpus = repo.knowledge.filter { e -> libraries.any { it.id == e.libraryId } }
    val allowedBasics = subjectId?.let { repo.basicIdsForSubject(it) } ?: repo.basicSubjects.map { it.id }.toSet()
    val allowedSections = repo.knowledgeSections.filter { it.basicSubjectId in allowedBasics }
    val subjectSections = allowedSections.filter { c ->
        if (currentLibrary != null) c.libraryId == currentLibrary else currentSubject == null || c.basicSubjectId in repo.basicIdsForSubject(currentSubject)
    }.map { it.id }.toSet()
    fun defaultScope() = currentSection?.takeIf { id -> allowedSections.any { it.id == id } }?.let(::setOf)
        ?: currentChapter?.let { id -> allowedSections.filter { it.chapterId == id }.map { it.id }.toSet() } ?: subjectSections
    var searchChapters by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(defaultScope()) }
    val searchRoute = "$currentSubject:$currentLibrary:$currentChapter:$currentSection"
    var scopeRoute by rememberSaveable { mutableStateOf(searchRoute) }
    LaunchedEffect(searchRoute) { if (scopeRoute != searchRoute) { searchChapters = defaultScope(); scopeRoute = searchRoute } }
    val liveSearchChapters = searchChapters.intersect(allowedSections.map { it.id }.toSet())
    val corpus = repo.knowledge.filter { it.sectionId in liveSearchChapters && it.id !in excludedKnowledgeIds }.distinctBy { it.id }
    val searchLibraries = repo.knowledgeLibraries.filter { lib -> allowedSections.any { it.libraryId == lib.id && it.id in liveSearchChapters } }
    val snapshot = KnowledgeSearchSnapshot(query, corpus.toList(), liveSearchChapters.sorted().joinToString(), searchLibraries.toList(), knowledgeAiCacheScope(repo.aiPreferences, AiCredentialStore(context).read()))
    fun searchCanFocus() = (searching || onAdd != null || query.isNotBlank()) && detail == null && !record && !scopePicker && !openingDetail
    fun requestSearchFocus() {
        if (searchCanFocus()) runCatching { searchFocus.requestFocus() }
    }
    LaunchedEffect(searching) {
        if (searching) { withFrameNanos { }; if (searchCanFocus()) { requestSearchFocus(); keyboard?.show() } }
    }
    fun openDetail(id: String) {
        if (openingDetail) return
        openingDetail = true
        coroutineScope.launch {
            try { focus.clearFocus(force = true); keyboard?.hide(); withFrameNanos { }; detail = id }
            finally { openingDetail = false }
        }
    }
    LaunchedEffect(snapshot) { search.changed(snapshot); picked = picked.intersect(repo.knowledge.map { it.id }.toSet()) - selectedIds }
    DisposableEffect(Unit) { onDispose { search.cancel() } }
    var navTransition by remember { mutableStateOf(PageTransition.FADE) }
    fun back() {
        focus.clearFocus(force = true); keyboard?.hide()
        if (query.isNotBlank() || aiMode) { query = ""; aiMode = false; search.cancel(); return }
        if (searching && onAdd == null) { searching = false; return }
        query = ""; aiMode = false; searching = false; search.cancel()
        navTransition = PageTransition.POP
        if (currentSection != null) currentSection = null
        else if (currentChapter != null) currentChapter = null
        else if (currentLibrary != null && repo.isComposite(currentSubject)) currentLibrary = null
        else if (currentSubject != null && currentSubject != subjectId) { currentSubject = null; currentLibrary = null }
        else if (onDismiss != null) onDismiss()
        else { currentSubject = null; currentLibrary = null }
    }
    SideEffect { onBackRequest?.invoke(::back); onDirtyChange?.invoke(false) }
    BackHandler(enabled = currentSubject != null || onDismiss != null || searching) { back() }
    detail?.let { id -> KnowledgeBrowser(repo, null, { detail = null; draftRevision++ }, initialDetailId = id, detailOnly = true, allLibraries = true) }
    deleting?.let { entry -> KnowledgeDeleteDialog(repo, entry, { deleting = null }, { deleting = null }) }
    placing?.let { entry -> KnowledgePlacementPicker(repo, entry.libraryId, entry.sectionId,
        onSelect = { _, chapter -> repo.placeKnowledge(entry.id, chapter); placing = null }, onDismiss = { placing = null }, allowedSubjectIds = setOfNotNull(entry.subjectId)) }
    if (record && recordChapter != null && onRecordSection != null) {
        LaunchedEffect(recordChapter) { onRecordSection(currentLibrary!!,recordChapter!!);record=false }
        return
    }
    if (record) {
        KnowledgeEditorHost(repo, currentLibrary, recordChapter, origin = "LIBRARY:${currentLibrary.orEmpty()}", onDismiss = { record = false; recordDraftId=null;draftRevision++ }, parentChapterId = recordParent, inline = true,initialDraftId=recordDraftId)
        return
    }
    if (creatingChapter && currentLibrary != null) ChapterEditDialog(repo, currentLibrary!!, onDismiss = { creatingChapter = false })
    if (sorting && currentLibrary != null) {
        if (currentChapter == null) ChapterOrderSheet(repo, currentLibrary!!) { sorting = false }
        else if (currentSection == null) SectionOrderSheet(repo, currentChapter!!) { sorting = false }
        else BlockOrderSheet(browseCorpus.filter { it.sectionId == currentSection && it.id !in excludedKnowledgeIds }.sortedBy { it.order }.map {
            OrderItem(it.id, it.title, it.markdown.ifBlank { "${it.images.size} 张图片" }, "知识点")
        }, onApply = { repo.reorderKnowledge(currentSection!!, it) }, onDismiss = { sorting = false }, title = "调整知识点顺序")
    }
    if (creatingSection && currentChapter != null) SectionEditDialog(repo, currentChapter!!, onDismiss = { creatingSection = false })
    editSection?.let { SectionEditDialog(repo, it.chapterId, it) { editSection = null } }
    editChapter?.let { ChapterEditDialog(repo, it.libraryId, it) { editChapter = null } }
    editComposite?.let { CompositeSubjectDialog(repo, it, { editComposite = null }, { editComposite = null; manageSubject = null }) }
    manageSubject?.let { s -> SubjectManageDialog(repo, s, onEditComposite = { editComposite = it }, onDismiss = { manageSubject = null }) }
    if (settings) AiSettingsSheet(repo) { settings = false }
    if (reviewing) FullScreenPageDialog(repo, onDismissRequest = { reviewing = false }) {
        KnowledgeReviewScreen(repo, { reviewing = false }, { reviewImage = it }, initialLibrary = currentLibrary)
    }
    reviewImage?.let { path -> FullImageDialog(path) { reviewImage = null } }
    if (scopePicker) KnowledgeSearchScopePicker(repo, allowedSections, searchChapters,
        currentSection, subjectSections, onApply = { searchChapters = it; scopePicker = false }, onDismiss = { scopePicker = false }, currentChapter = currentChapter)
    val savedDrafts=remember(currentSection,draftRevision,detail) { draftStore.all().values.filter {it.sectionId==currentSection && it.parentKnowledgeId==null && it.returnToDraftId==null && !it.blank()}.sortedByDescending {it.updatedAt} }
    val accents = LocalAppAccents.current
    val title = currentSection?.let { id -> repo.knowledgeSections.firstOrNull { it.id == id }?.name } ?: currentChapter?.let { id -> repo.knowledgeChapters.firstOrNull { it.id == id }?.name }
        ?: currentLibrary?.let(repo::libraryName) ?: currentSubject?.let(repo::subjectPath) ?: "知识库"
    Scaffold(modifier = Modifier.imePadding(), containerColor = Color.Transparent, topBar = { Column { AppTopBar(title, if (currentSubject != null || onDismiss != null) ::back else null, actions = {
        if (currentSubject == null && query.isBlank()) {
            SubjectKindToggle(composite) { navTransition = PageTransition.FADE; composite = it }
        }
        if (currentSubject != null && onAdd == null) {
            AppBarIconAction(Icons.Default.Search, "搜索知识点", { searching = !searching; if (searching) searchChapters = defaultScope() else { focus.clearFocus(force = true); keyboard?.hide(); query = ""; aiMode = false; search.cancel() } }, active = searching)
            if (currentLibrary != null && currentSection == null) AppBarIconAction(Icons.Default.Add, if (currentChapter == null) "新建章节" else "新建小节", { if (currentChapter == null) creatingChapter = true else creatingSection = true })
        }
    })
            val animDur = LocalEffects.current.duration(AppMotion.state)
            AnimatedVisibility(
                visible = searching || onAdd != null || query.isNotBlank(),
                enter = expandVertically(tween(animDur, easing = AppMotion.arrival)) + fadeIn(tween(animDur)),
                exit = shrinkVertically(tween(LocalEffects.current.duration(AppMotion.exit))) + fadeOut(tween(LocalEffects.current.duration(AppMotion.exit)))
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(query, { query = it }, singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus(force = true); keyboard?.hide() }), label = { Text(if (aiMode) "描述你记得的知识" else "搜索知识点名称或正文") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = if (query.isNotEmpty()) ({ AppIconButton(Icons.Default.Close, "清空搜索", { query = "" }, iconSize = 18.dp) }) else null,
                        modifier = Modifier.fillMaxWidth().testTag("knowledge-directory-search")
                        .focusRequester(searchFocus).onFocusChanged { if (it.isFocused) keyboard?.show() }
                        .pointerInput(Unit) { awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (waitForUpOrCancellation(pass = PointerEventPass.Initial) != null) coroutineScope.launch {
                                requestSearchFocus(); withFrameNanos { }; if (searchCanFocus()) keyboard?.show()
                            }
                        } })
                    val scopeChip: @Composable (Modifier) -> Unit = { chipModifier ->
                        AssistChip(onClick = { focus.clearFocus(force = true); keyboard?.hide(); scopePicker = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = chipModifier.semantics { contentDescription = "选择搜索范围" }, label = {
                                Text("范围：${liveSearchChapters.size}节", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            })
                    }
                    val modeChips: @Composable RowScope.() -> Unit = {
                        FilterChip(!aiMode, { aiMode = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).fillMaxHeight(), label = {
                            Text("关键词搜索", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        })
                        FilterChip(aiMode, { aiMode = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).fillMaxHeight(), label = {
                            Text("描述查找", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        })
                    }
                    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            scopeChip(Modifier.fillMaxWidth())
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp), content = modeChips)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            scopeChip(Modifier.weight(1f).fillMaxHeight())
                            modeChips()
                        }
                    }
                    AnimatedVisibility(visible = aiMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppTonalButton(enabled = query.isNotBlank() && corpus.isNotEmpty() && !search.running, onClick = {
                                    val key = AiCredentialStore(context).read()
                                    if (!repo.aiPreferences.enabled || key.isBlank()) settings = true else search.start(coroutineScope, snapshot, repo.aiPreferences, key)
                                }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) {
                                    Icon(Icons.Default.AutoAwesome, null, Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)); Text("AI 查找")
                                }
                                if (search.running) AppTextButton(onClick = { search.cancel() }) { Text("取消查找") }
                            }
                            if (search.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (search.message.isNotBlank()) Text(search.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
    } }, bottomBar = {
        if (onAdd != null) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
            associationError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp)) }
            AppButton(enabled = !associating && picked.isNotEmpty() && (!aiMode || search.snapshot == snapshot && !search.running), onClick = {
                if (!associating) {
                    associating = true; associationError = null
                    coroutineScope.launch {
                        try {
                            // Release the search field's IME/focus before removing this dialog window.
                            focus.clearFocus(force = true); keyboard?.hide()
                            withFrameNanos { }
                            val entries = repo.knowledge.filter { it.id in picked }.distinctBy { it.id }
                            check(entries.isNotEmpty()) { "所选知识点已变更，请重新选择" }
                            onAdd(entries)
                            picked = emptySet()
                            if (closeOnAdd) onDismiss?.invoke()
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { associationError = "关联失败，所选内容已保留，请重试：${e.message ?: "保存失败"}" }
                        finally { associating = false }
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (associating) "正在关联…" else "关联所选（${picked.size}）") }
        }
    }) { p ->
        val extraBottom = if (onAdd == null && onDismiss == null) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomBarClearance.current
        } else 0.dp
        PageEntrance("$currentSubject:$currentLibrary:$currentChapter:$currentSection", Modifier.padding(p).consumeWindowInsets(p).fillMaxSize(), transition = navTransition) {
        listStates.SaveableStateProvider("$currentSubject:$currentLibrary:$currentChapter:$currentSection:${query.isNotBlank() || aiMode}") {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = AppLayout.page, end = AppLayout.page, top = AppLayout.page, bottom = AppLayout.page + extraBottom), verticalArrangement = Arrangement.spacedBy(AppLayout.gap)) {
            if (currentSubject == null && query.isBlank()) {
                val list = repo.subjects.filter { repo.isComposite(it.id) == composite && (subjectId == null || it.id == subjectId) }
                items(list, key = { "subject:" + it.id }) { s -> Box(Modifier.animateItemPlacement(tween(LocalEffects.current.duration(240)))) {
                    CatalogRow(s.name, if (repo.isComposite(s.id)) "${repo.basicIdsForSubject(s.id).size} 个基础科目" else "${repo.knowledge.count { it.subjectId == s.id }} 个知识点", {
                        navTransition = PageTransition.PUSH; currentSubject = s.id; if (!repo.isComposite(s.id)) currentLibrary = subjectKnowledgeLibraryId(s.id)
                    }, onManage = if (onAdd == null) ({ manageSubject = s }) else null,
                        leadingIcon = if (repo.isComposite(s.id)) Icons.Default.AccountTree else KnowledgeIcon,
                        accent = if (repo.isComposite(s.id)) accents.mint else MaterialTheme.colorScheme.primary)
                } }
                if (list.isEmpty()) item { EmptyMessage("暂无科目，请先从题库页创建。")
                    onManageSubjects?.let { AppTonalButton(onClick = it, modifier = Modifier.padding(top = 10.dp)) { Text("前往科目管理") } }
                }
            } else if (currentLibrary == null && currentSubject != null && query.isBlank()) {
                items(libraries, key = { it.id }) { lib -> Box(Modifier.animateItemPlacement(tween(LocalEffects.current.duration(240)))) {
                    CatalogRow(lib.name, "${repo.knowledge.count { it.libraryId == lib.id }} 个知识点", { navTransition = PageTransition.PUSH; currentLibrary = lib.id }, leadingIcon = KnowledgeIcon)
                } }
            }
            if (currentLibrary != null && onAdd == null && !searching && query.isBlank() && !aiMode) item {
                val count = if (currentChapter == null) repo.subjectChapters.count { it.libraryId == currentLibrary } else if (currentSection == null) repo.knowledgeSections.count { it.chapterId == currentChapter } else browseCorpus.count { it.sectionId == currentSection }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppButton(onClick = { reviewing = true }, shape = AppButtonStyle.pillShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("知识复习", maxLines = 1)
                    }
                    if (allowRecording && currentSection != null) AppTonalButton(onClick = { recordChapter = currentSection; recordParent = currentChapter; record = true }, shape = AppButtonStyle.pillShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("录入知识点", maxLines = 1)
                    }
                    AppOutlinedButton(enabled = count > 1, onClick = { sorting = true }, shape = AppButtonStyle.pillShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), modifier = Modifier.fillMaxHeight()) {
                        Icon(Icons.Default.SwapVert, "调整顺序", Modifier.size(18.dp))
                        if (currentSection == null) { Spacer(Modifier.width(4.dp)); Text("调整顺序", maxLines = 1) }
                    }
                }
            }
            if(allowRecording && onAdd==null && onRecordSection==null && currentSection!=null && !searching && query.isBlank() && !aiMode) {
                items(savedDrafts,key={"draft:"+it.id}) { draft -> Box(Modifier.animateItemPlacement(tween(LocalEffects.current.duration(240)))) {
                    CatalogRow("${draft.title.ifBlank { "未命名知识" }}（未完成录入）","继续编辑",{recordDraftId=draft.id;recordChapter=draft.sectionId;recordParent=currentChapter;record=true}, leadingIcon = Icons.Default.EditNote, accent = accents.amber)
                } }
            }
            val filtered = (if (aiMode) search.matches.orEmpty().mapNotNull { m -> corpus.firstOrNull { it.id == m.id } } else KnowledgeChanges.search(corpus, query)).filterNot { it.id in excludedKnowledgeIds }
            if (query.isNotBlank() || aiMode) {
                items(filtered, key = { "knowledge:" + it.id }) { e -> Box(Modifier.animateItemPlacement(tween(LocalEffects.current.duration(240)))) {
                    LibraryEntryPreview(repo, e, { openDetail(e.id) }, { deleting = e }, showPreview = false,
                        selected = if (onAdd != null) e.id in picked else null, alreadySelected = e.id in selectedIds,
                        onSelected = { selected -> picked = if (selected) picked + e.id else picked - e.id }, showChapterPath = true)
                } }
                if (filtered.isEmpty() && (query.isNotBlank() || currentLibrary != null)) item { EmptyMessage("暂无匹配的知识点") }
            } else if (currentLibrary != null) {
                if (currentChapter == null) {
                    val chapters = repo.knowledgeChapters.filter { it.libraryId == currentLibrary }.sortedBy { it.order }
                    items(chapters, key = { "chapter:" + it.id }) { chapter ->
                        Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(260)))) {
                        val sectionIds = repo.knowledgeSections.filter { it.chapterId == chapter.id }.map { it.id }.toSet()
                        val points = browseCorpus.filter { it.sectionId in sectionIds }
                        if (onAdd != null) CatalogRow(chapter.name, "${points.size} 个知识点 · 已选 ${points.count { it.id in picked }} 个", { navTransition = PageTransition.PUSH; currentChapter = chapter.id })
                        else LibraryNodeCard(
                            title = chapter.name,
                            subtitle = "${sectionIds.size} 个小节 · ${points.size} 个知识点",
                            icon = Icons.Default.MenuBook,
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = { navTransition = PageTransition.PUSH; currentChapter = chapter.id },
                            onManage = { editChapter = chapter }
                        )
                    } }
                    if (chapters.isEmpty()) item { EmptyMessage("本科目暂无章节，请先创建章节。") }
                } else if (currentSection == null) {
                    val sections = repo.knowledgeSections.filter { it.chapterId == currentChapter }.sortedBy { it.order }
                    items(sections, key = { "section:" + it.id }) { section ->
                        Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(260)))) {
                            val points = browseCorpus.filter { it.sectionId == section.id }
                            if (onAdd != null) CatalogRow(section.name, "${points.size} 个知识点 · 已选 ${points.count { it.id in picked }} 个", { navTransition = PageTransition.PUSH; currentSection = section.id })
                            else {
                                val exampleCount = repo.exampleQuestionCount(section.id)
                                LibraryNodeCard(
                                    title = section.name,
                                    subtitle = "${points.size} 个知识点 · ${exampleCount} 道例题",
                                    icon = Icons.Default.FolderOpen,
                                    accent = accents.mint,
                                    badge = if (exampleCount > 0) "$exampleCount 例题" else null,
                                    badgeTint = accents.amber,
                                    onClick = { navTransition = PageTransition.PUSH; currentSection = section.id },
                                    onManage = { editSection = section },
                                    footer = if (allowRecording) ({ AppTextButton(onClick = { recordChapter = section.id; recordParent = section.chapterId; record = true }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("继续录入知识点") } }) else null
                                )
                            }
                        }
                    }
                    if (sections.isEmpty()) item { EmptyMessage("本章暂无小节，请先创建小节。") }
                } else {
                    val points = browseCorpus.filter { it.sectionId == currentSection && it.id !in excludedKnowledgeIds }.sortedBy { it.order }
                    items(points, key = { "knowledge:" + it.id }) { e -> Box(Modifier.animateItemPlacement(androidx.compose.animation.core.tween(LocalEffects.current.duration(260)))) { LibraryEntryPreview(repo, e, { openDetail(e.id) }, { deleting = e }, showPreview = false,
                        selected = if (onAdd != null) e.id in picked else null, alreadySelected = e.id in selectedIds,
                        onSelected = { selected -> picked = if (selected) picked + e.id else picked - e.id },
                        onOrganize = if (onAdd == null) ({ placing = e }) else null) } }
                    if (points.isEmpty()) item { EmptyMessage("本小节暂无知识点") }
                }
            }
        } } }
    }
}

@Composable
internal fun LibraryEntryPreview(repo: QuizRepository, entry: KnowledgeEntry, onOpen: () -> Unit, onDelete: () -> Unit,
    showPreview: Boolean = true, onOrganize: (() -> Unit)? = null, selected: Boolean? = null,
    alreadySelected: Boolean = false, onSelected: ((Boolean) -> Unit)? = null, showChapterPath: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val picked = selected == true || alreadySelected
    var previewImage by remember { mutableStateOf<String?>(null) }
    val selectionColor by animateColorAsState(
        if (picked) lerp(scheme.surface, scheme.primaryContainer, .50f) else scheme.surface,
        tween(LocalEffects.current.duration(AppMotion.state)), label = "知识点选中")
    val favoriteColor by animateColorAsState(if (repo.isKnowledgeFavorite(entry.id)) scheme.primary else scheme.onSurfaceVariant,
        tween(LocalEffects.current.duration(AppMotion.state)), label = "知识点收藏")
    val haptics = LocalAppHaptics.current
    val refs by remember(repo, entry.id) { derivedStateOf { repo.knowledgeReferences(entry.id) } }
    val exampleRefs by remember(refs, repo) { derivedStateOf { refs.filter { repo.isExampleBank(it.bankId) } } }
    val examples = exampleRefs.size
    var examplesExpanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val amber = LocalAppAccents.current.amber
    val success = LocalAppAccents.current.success
    val isFav by remember(repo, entry.id) { derivedStateOf { repo.isKnowledgeFavorite(entry.id) } }
    KnowledgeSwipe(entry.id, onDelete) {
        AppCard(Modifier.fillMaxWidth().pressFeedback().testTag("knowledge-card:${entry.id}")
            .semantics { contentDescription = "知识点 ${entry.title}" }.combinedClickable(role = Role.Button, onClick = { haptics.tick(); onOpen() }, onLongClick = onOrganize?.let { org -> { haptics.heavy(); org() } }),
            colors = if (selected != null) CardDefaults.cardColors(containerColor = selectionColor) else null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selected != null) Checkbox(selected || alreadySelected, onCheckedChange = onSelected, enabled = !alreadySelected, modifier = Modifier.semantics { contentDescription = "选择知识点 ${entry.title}" })
                    MarkdownTitle(entry.title, Modifier.weight(1f), onClick = { haptics.tick(); onOpen() }, identity = entry.id)
                    AppIconButton(
                        icon = if (isFav) KnowledgeFavoriteIcon else Icons.Default.StarOutline,
                        contentDescription = "收藏知识点 ${entry.title}",
                        onClick = { repo.toggleKnowledgeFavorite(entry.id) },
                        active = isFav,
                        activeTint = LocalAppAccents.current.amber
                    )
                    if (onOrganize != null) AppIconButton(Icons.Default.MoreVert, "整理知识点 ${entry.title}", onOrganize)
                }
                val location = libraryPath(repo.knowledgeLibraries, entry.libraryId) + if (showChapterPath) repo.knowledgeSections.firstOrNull { it.id == entry.sectionId }?.let { section -> " / " + repo.subjectChapters.firstOrNull { it.id == section.chapterId }?.name.orEmpty() + " / ${section.name}" }.orEmpty() else ""
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (examples > 0) {
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) {
                                haptics.tick()
                                examplesExpanded = !examplesExpanded
                            },
                            shape = RoundedCornerShape(50),
                            color = amber.copy(alpha = .15f),
                            border = androidx.compose.foundation.BorderStroke(.8.dp, amber.copy(alpha = .32f))
                        ) {
                            Row(
                                Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Lightbulb, null, Modifier.size(13.dp), tint = amber)
                                Text(
                                    if (examplesExpanded) "收起 $examples 道例题" else "展开 $examples 道例题",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = amber
                                )
                                Icon(
                                    if (examplesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    null,
                                    Modifier.size(14.dp),
                                    tint = amber
                                )
                            }
                        }
                    }
                    Text(
                        "${refs.size} 道关联题 · ${examples} 道例题 · $location",
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (alreadySelected) Surface(shape = RoundedCornerShape(8.dp), color = scheme.primaryContainer) {
                    Text("已关联", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = scheme.onPrimaryContainer)
                }
                if (showPreview) {
                    Box(Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(rememberScrollState()).testTag("knowledge-preview-scroll:${entry.id}")) {
                        KnowledgeBlocksContent(entry.content()) { previewImage = it }
                    }
                }
                if (examplesExpanded && exampleRefs.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exampleRefs.forEachIndexed { idx, exRef ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = amber.copy(alpha = .065f),
                                border = androidx.compose.foundation.BorderStroke(.75.dp, amber.copy(alpha = .24f))
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "例题 ${exRef.question.number.ifBlank { "${idx + 1}" }}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = amber
                                    )
                                    Text("题面", style = MaterialTheme.typography.labelSmall, color = amber)
                                    QuestionContentView(exRef.question.prompt, onImageClick = { previewImage = it }, showCopy = false)
                                    HorizontalDivider(color = amber.copy(alpha = .20f))
                                    Text("参考答案", style = MaterialTheme.typography.labelSmall, color = success)
                                    QuestionContentView(exRef.question.answer, onImageClick = { previewImage = it }, showCopy = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    previewImage?.let { path -> FullImageDialog(path) { previewImage = null } }
}
