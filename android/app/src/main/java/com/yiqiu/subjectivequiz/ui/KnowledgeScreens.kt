@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun AiSettingsSheet(repo: QuizRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { AiCredentialStore(context) }
    var url by rememberSaveable { mutableStateOf(repo.aiPreferences.baseUrl) }
    var model by rememberSaveable { mutableStateOf(repo.aiPreferences.model) }
    // Key intentionally is not rememberSaveable and is never written into navigation state.
    var secret by remember { mutableStateOf(store.read()) }
    var enabled by rememberSaveable { mutableStateOf(repo.aiPreferences.enabled) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    fun preferences() = if (!enabled && url.isBlank() && model.isBlank()) AiPreferences() else AiPreferences(enabled, url, model).validated()
    KnowledgeSheet(onDismissRequest = { job?.cancel(); onDismiss() }) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AI 知识点查找", style = MaterialTheme.typography.headlineSmall)
            Text("主动查找或匹配只发送必要文字到你配置的服务。不发送图片，关键词搜索完全离线。", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) { Text("启用 AI 查找", Modifier.weight(1f)); Switch(enabled, { enabled = it }) }
            OutlinedTextField(url, { url = it }, label = { Text("HTTPS Base URL") }, placeholder = { Text("https://服务地址/v1/") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it }, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(model, { model = it }, label = { Text("模型名") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            Text("密钥仅加密保存在本机，不进入备份。连接测试会发送一条简短测试请求，可能产生服务费用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTonalButton(enabled = !busy, onClick = {
                    runCatching { preferences().also { require(secret.isNotBlank()) } }.onFailure { message = "请填写有效 URL、Key 和模型名" }.onSuccess { config ->
                        busy = true; message = "正在测试…"
                        job = scope.launch { var client: OpenAiTextModel? = null
                            try { client = OpenAiTextModel(config, secret); client.complete("连接测试，请简短回答。", "请回复 OK"); message = "连接成功" }
                            catch (e: Exception) { message = aiError(e) }
                            finally { client?.close(); busy = false }
                        }
                    }
                }, modifier = Modifier.weight(1f)) { Text("连接测试") }
                AppButton(enabled = !busy, onClick = {
                    runCatching {
                        val config = preferences(); require(secret.isNotBlank() || !config.enabled) { "请填写 API Key" }
                        store.save(secret); repo.updateAiPreferences(config)
                    }.onSuccess { onDismiss() }.onFailure { message = it.message ?: "配置保存失败" }
                }, modifier = Modifier.weight(1f)) { Text("保存配置") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                AppDestructiveTextButton(enabled = !busy, onClick = { store.clear(); repo.updateAiPreferences(AiPreferences()); onDismiss() }) {
                    Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("删除配置")
                }
                if (busy) AppTextButton(onClick = { job?.cancel() }) { Text("取消测试") }
            }
        }
    }
}

@Composable
internal fun KnowledgeBrowser(repo: QuizRepository, subjectId: String?, onDismiss: () -> Unit,
    selectedIds: Set<String> = emptySet(), onAdd: ((List<KnowledgeEntry>) -> Unit)? = null,
    initialLibraryId: String? = null, allLibraries: Boolean = false, initialDetailId: String? = null,
    embedded: Boolean = false, closeOnAdd: Boolean = true, showClose: Boolean = true,
    onDirtyChange: ((Boolean) -> Unit)? = null, onBackRequest: ((() -> Unit) -> Unit)? = null,
    detailOnly: Boolean = false, initialSectionId: String? = null, initialChapterId: String? = null, allowRecording: Boolean = true) {
    if (!detailOnly) {
        val shared: @Composable () -> Unit = {
            KnowledgeDirectory(repo, initialLibraryId, onDismiss = onDismiss, subjectId = if (allLibraries) null else subjectId,
                selectedIds = selectedIds, onAdd = onAdd, closeOnAdd = closeOnAdd, onBackRequest = onBackRequest, onDirtyChange = onDirtyChange,
                initialSectionId = initialSectionId, initialChapterId = initialChapterId, allowRecording = allowRecording)
        }
        if (embedded) shared() else FullScreenPageDialog(repo, onDismissRequest = onDismiss) { shared() }
        return
    }
    val context = LocalContext.current
    val parent = LocalLinkedPracticeParent.current
    var detailHistory by rememberSaveable(initialDetailId) { mutableStateOf(listOfNotNull(initialDetailId)) }
    var detailTransition by remember { mutableStateOf(PageTransition.FADE) }
    val entry = repo.knowledge.firstOrNull { it.id == detailHistory.lastOrNull() }
    val detailBack = remember { arrayOfNulls<() -> Unit>(1) }
    var deleting by remember { mutableStateOf(false) }
    var linked by remember { mutableStateOf<String?>(null) }
    var image by rememberSaveable { mutableStateOf<String?>(null) }
    fun back() { detailBack[0]?.invoke() ?: onDismiss() }
    SideEffect { onBackRequest?.invoke(::back) }
    LaunchedEffect(entry == null) { if (entry == null) onDismiss() }
    if (deleting && entry != null) KnowledgeDeleteDialog(repo, entry, { deleting = false }, { deleting = false; onDismiss() })
    linked?.let { id -> LinkedPracticeHost(repo, id) { linked = null } }
    image?.let { path -> FullImageDialog(path) { image = null } }
    if (entry != null) FullScreenPageDialog(repo, onDismissRequest = ::back) {
        PageEntrance(entry.id, Modifier.fillMaxSize(), transition = detailTransition) {
            KnowledgeDetail(
                repo = repo,
                entry = entry,
                canGoBack = detailHistory.size > 1,
                onBack = {
                    if (detailHistory.size > 1) {
                        detailTransition = PageTransition.POP
                        detailHistory = detailHistory.dropLast(1)
                    } else onDismiss()
                },
                onPrerequisite = { nextId ->
                    detailTransition = PageTransition.PUSH
                    detailHistory = detailHistory + nextId
                },
                onOpenNote = { ref ->
                    runCatching { repo.openLinkedPractice(ref.bankId, ref.question.id, parent) }
                        .onSuccess { linked = it }
                        .onFailure { android.widget.Toast.makeText(context, it.message ?: "无法打开题目", android.widget.Toast.LENGTH_LONG).show() }
                },
                onDirty = { onDirtyChange?.invoke(it) },
                onImage = { image = it },
                onDelete = { deleting = true },
                onBackRequest = { detailBack[0] = it }
            )
        }
    }
}

@Composable
private fun KnowledgeDetail(repo: QuizRepository, entry: KnowledgeEntry, canGoBack: Boolean = false, onBack: () -> Unit,
    onOpenNote: ((QuestionRef) -> Unit)?, onDirty: (Boolean) -> Unit, onImage: (String) -> Unit,
    onDelete: () -> Unit, onBackRequest: ((() -> Unit) -> Unit), onPrerequisite: (String)->Unit, onEditingChange: (Boolean) -> Unit = {}) {
    var contentRaw by rememberSaveable(entry.id) { mutableStateOf(KnowledgeContentCodec.encode(entry.content()).toString()) }
    var baseContentRaw by rememberSaveable(entry.id) { mutableStateOf(contentRaw) }
    val content = KnowledgeContentCodec.decode(org.json.JSONArray(contentRaw))
    var editing by rememberSaveable(entry.id) { mutableStateOf(false) }
    var title by rememberSaveable(entry.id) { mutableStateOf(entry.title) }
    var images by rememberSaveable(entry.id, stateSaver = ImagesSaver) { mutableStateOf(entry.images) }
    // Keep the version that the user actually edited, including across recreation.
    var baseTitle by rememberSaveable(entry.id) { mutableStateOf(entry.title) }
    var baseImages by rememberSaveable(entry.id, stateSaver = ImagesSaver) { mutableStateOf(entry.images) }
    var revision by rememberSaveable(entry.id) { mutableIntStateOf(entry.revision) }
    var error by rememberSaveable(entry.id) { mutableStateOf("") }
    var saved by rememberSaveable(entry.id) { mutableStateOf(false) }
    var exampleId by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    var exampleBeforeCount by rememberSaveable(entry.id) { mutableIntStateOf(0) }
    var exampleCandidate by remember { mutableStateOf<QuestionRef?>(null) }
    var managingExample by remember { mutableStateOf<QuestionRef?>(null) }
    var viewingExample by remember { mutableStateOf<QuestionRef?>(null) }
    var feedback by remember(entry.id) { mutableStateOf<FeedbackMessage?>(null) }
    val haptics = LocalAppHaptics.current
    val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val dirty = title != baseTitle || contentRaw != baseContentRaw
    fun load(value: KnowledgeEntry) {
        contentRaw = KnowledgeContentCodec.encode(value.content()).toString(); baseContentRaw = contentRaw
        title = value.title
        baseTitle = value.title; revision = value.revision
    }
    LaunchedEffect(entry) { if (!dirty) load(entry) }
    SideEffect { onDirty(dirty); onEditingChange(editing) }
    fun save(): Boolean {
        if (!dirty) { error = ""; saved = true; return true }
        return runCatching {
            repo.saveKnowledge(entry.withContent(content).copy(title = title, revision = revision,
                needsNaming = entry.needsNaming && title.trim() == entry.title))
            load(repo.knowledge.first { it.id == entry.id })
            focus.clearFocus(force = true); keyboard?.hide()
            editing = false; error = ""; saved = true; onDirty(false)
        }.fold(onSuccess = { true }, onFailure = {
            saved = false
            error = if (it is KnowledgeConflict) "知识点已在别处更新，当前修改已保留。请核对后重新载入最新内容。" else it.message ?: "保存失败，修改已保留，请重试"
            false
        })
    }
    fun back() {
        if (!dirty || save()) { focus.clearFocus(force = true); keyboard?.hide(); onBack() }
    }
    fun recordExample() {
        if (!dirty || save()) {
            exampleBeforeCount = repo.knowledgeReferences(entry.id).count { repo.isExampleBank(it.bankId) }
            exampleId = entry.id
        }
    }
    fun requestSetExample(ref: QuestionRef) {
        if (!dirty || save()) exampleCandidate = ref
    }
    SideEffect { onBackRequest(::back) }
    BackHandler { back() }
    exampleId?.let { id ->
        ExampleQuestionEditor(
            repo = repo,
            knowledgeId = id,
            onDismiss = {
                exampleId = null
                val afterCount = repo.knowledgeReferences(id).count { repo.isExampleBank(it.bankId) }
                val added = afterCount - exampleBeforeCount
                if (added > 0) {
                    haptics.confirm()
                    feedback = FeedbackMessage(
                        text = if (added == 1) "已录入 1 道例题" else "已录入 $added 道例题",
                        tone = FeedbackTone.SUCCESS,
                        detail = "当前共 $afterCount 道例题 · 已同步显示在关联题目首位"
                    )
                }
            }
        )
    }
    managingExample?.let { exRef ->
        ExampleManageSheet(
            repo = repo,
            knowledgeTitle = entry.title,
            exampleRef = exRef,
            onOpenExample = { liveRef -> managingExample = null; viewingExample = liveRef },
            onRemoveExample = { liveRef ->
                runCatching { repo.removeExampleQuestion(liveRef.bankId, liveRef.question.id) }
                    .onSuccess {
                        managingExample = null
                        haptics.confirm()
                        feedback = FeedbackMessage(text = "已移除例题副本", tone = FeedbackTone.INFO)
                    }
                    .onFailure {
                        haptics.reject()
                        android.widget.Toast.makeText(context, it.message ?: "移除例题副本失败", android.widget.Toast.LENGTH_LONG).show()
                    }
            },
            onDismiss = { managingExample = null },
            onImage = onImage
        )
    }
    viewingExample?.let { exRef ->
        ExampleQuestionViewerDialog(repo = repo, knowledgeId = entry.id, exampleRef = exRef, onDismiss = { viewingExample = null })
    }
    exampleCandidate?.let { ref ->
        ExampleSetDialog(
            questionLabel = "${ref.bankName} · 第 ${ref.question.number.ifBlank { "—" }} 题",
            knowledgeTitle = entry.title,
            onConfirm = {
                exampleCandidate = null
                runCatching { repo.setQuestionAsExample(entry.id, ref) }
                    .onSuccess { created ->
                        if (created != null) {
                            haptics.confirm()
                            feedback = FeedbackMessage(text = "已设为本知识点的例题", tone = FeedbackTone.SUCCESS)
                        } else {
                            feedback = FeedbackMessage(text = "本题已是本知识点的例题", tone = FeedbackTone.INFO)
                        }
                    }
                    .onFailure {
                        haptics.reject()
                        android.widget.Toast.makeText(context, it.message ?: "设为例题失败", android.widget.Toast.LENGTH_LONG).show()
                    }
            },
            onDismiss = { exampleCandidate = null }
        )
    }
    if(editing) {
        KnowledgeEditorHost(repo,entry.libraryId,entry.sectionId,origin="LIBRARY:${entry.libraryId}",existingKnowledgeId=entry.id,inline=true,
            onDismiss={editing=false;load(repo.knowledge.firstOrNull { it.id==entry.id } ?: entry)},onSaved={if(it.id==entry.id)load(it)},onBackRequestForDetail=onBackRequest)
        return
    }
    val section = repo.knowledgeSections.firstOrNull { it.id == entry.sectionId }
    val chapter = section?.let { value -> repo.subjectChapters.firstOrNull { it.id == value.chapterId } }
    val breadcrumb = listOfNotNull(repo.libraryName(entry.libraryId), chapter?.name, section?.name).joinToString(" / ")
    val isFav = repo.isKnowledgeFavorite(entry.id)
    val canEdit = com.yiqiu.subjectivequiz.state.KnowledgeDraftStore(androidx.compose.ui.platform.LocalContext.current).let {
        it.activeType() != "KNOWLEDGE" || entry.id !in it.stack() || entry.id == it.stack().lastOrNull()
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = "知识详情",
                onBack = ::back,
                backIcon = Icons.AutoMirrored.Filled.ArrowBack,
                backLabel = if (canGoBack) "返回上一知识点" else "关闭",
                actions = {
                    AppBarIconAction(
                        icon = if (isFav) KnowledgeFavoriteIcon else Icons.Default.StarOutline,
                        label = "收藏知识点",
                        onClick = { repo.toggleKnowledgeFavorite(entry.id) },
                        active = isFav,
                        activeTint = LocalAppAccents.current.amber
                    )
                    AppTonalButton(
                        enabled = canEdit,
                        onClick = { editing = !editing; saved = false; if (!editing) { focus.clearFocus(force = true); keyboard?.hide() } },
                        shape = AppButtonStyle.pillShape,
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp).testTag("knowledge-detail-edit")
                    ) { Text(if (editing) "预览" else "编辑") }
                    if (dirty) AppButton(
                        onClick = { save() },
                        shape = AppButtonStyle.pillShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp).testTag("knowledge-detail-save")
                    ) { Text("保存") }
                }
            )
        }
    ) { pad ->
        BoxWithConstraints(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
            CompositionLocalProvider(LocalEditorViewportHeight provides maxHeight) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
                        .padding(horizontal = AppLayout.page, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (error.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = .55f),
                            border = BorderStroke(.75.dp, MaterialTheme.colorScheme.error.copy(alpha = .35f))
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(error, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                                AppTextButton(onClick = { load(entry); error = ""; saved = false }) { Text("重新载入") }
                            }
                        }
                    } else if (saved && !dirty) {
                        Text("已保存", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                    if (breadcrumb.isNotBlank()) {
                        Surface(
                            shape = AppButtonStyle.pillShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = .86f),
                            border = BorderStroke(.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(KnowledgeIcon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(breadcrumb, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    FeedbackBanner(message = feedback, onDismiss = { feedback = null })
                    ReadingCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            MarkdownTitle(title, style = MaterialTheme.typography.headlineSmall, identity = entry.id)
                            KnowledgePrerequisiteLinks(repo, entry.id, onPrerequisite)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .36f))
                            KnowledgeBlocksContent(content, onImage)
                        }
                    }
                    KnowledgeQuestionSection(
                        repo = repo,
                        entry = entry,
                        onOpen = onOpenNote,
                        onImage = onImage,
                        onRecordExample = ::recordExample,
                        onSetExample = ::requestSetExample,
                        onManageExample = { managingExample = it },
                        onViewExample = { viewingExample = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .36f))
                    AppDestructiveTextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("删除知识点")
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
