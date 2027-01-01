@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** The only write is the caller's explicit association into its current editor draft. */
@Composable
internal fun QuestionKnowledgeMatchSheet(repo: QuizRepository, bankId: String, question: Question,
    selectedIds: Set<String>, onAssociate: (List<KnowledgeEntry>) -> Boolean, onDismiss: () -> Unit,
    modelFactory: (() -> AiTextModel)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by rememberSaveable(question.id) { mutableStateOf("") }
    val subjectId = repo.banks.firstOrNull { it.id == bankId }?.subjectId
    val request = QuestionKnowledgeMatching.request(question, subjectId, repo.knowledgeLibraries.toList(), repo.knowledge.toList(), description, repo.basicIdsForSubject(subjectId))
    val currentRequest by rememberUpdatedState(request)
    val currentSelected by rememberUpdatedState(selectedIds)
    var lastRequest by remember { mutableStateOf(request) }
    var resultRequest by remember { mutableStateOf<QuestionMatchRequest?>(null) }
    var matches by remember { mutableStateOf<List<KnowledgeMatch>?>(null) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var message by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var settings by remember { mutableStateOf(false) }
    var detailId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val configuration = knowledgeAiCacheScope(repo.aiPreferences, if (modelFactory == null) AiCredentialStore(context).read() else "fake")
    var lastConfiguration by remember { mutableStateOf(configuration) }
    var resultConfiguration by remember { mutableStateOf<String?>(null) }

    fun cancel() { generation++; job?.cancel(); job = null; running = false }
    fun dismiss() { cancel(); onDismiss() }
    fun startMatching() {
        cancel(); matches = null; resultRequest = null; picked = emptySet()
        val input = currentRequest
        if (input.subjectId == null) { message = "请先从题库页选择科目和题库"; return }
        if (input.promptText.isBlank()) { message = "请先填写题面或本题文字说明"; return }
        if (input.candidates.isEmpty()) { message = "该科目没有可匹配的已命名知识点，请先在知识库添加知识"; return }
        val key = if (modelFactory == null) AiCredentialStore(context).read() else ""
        if (modelFactory == null && (!repo.aiPreferences.enabled || key.isBlank() || runCatching { repo.aiPreferences.validated() }.isFailure)) {
            message = "请配置并启用 AI，保存后重新点击开始匹配"; settings = true; return
        }
        attempted = true; running = true; message = "正在分析本题…"
        val token = generation
        job = scope.launch {
            var client: AiTextModel? = null
            try {
                val model = modelFactory?.invoke() ?: OpenAiTextModel(repo.aiPreferences, key)
                client = model
                val result = KnowledgeAi(model, if (modelFactory == null) configuration + input.subjectId + KnowledgeLibraryCodec.encode(input.libraries) else null).matchQuestion(input.promptText, input.answerText, input.candidates) {
                    if (token == generation && input == currentRequest) message = it
                }
                ensureActive()
                if (token == generation && input == currentRequest) {
                    matches = result; resultRequest = input; resultConfiguration = configuration
                    message = if (result.isEmpty()) "没有找到匹配的已有知识点，可通过知识库手动关联" else "推荐 ${result.size} 个知识点，请选择后关联"
                }
            } catch (error: CancellationException) {
                if (error is TimeoutCancellationException && token == generation && input == currentRequest) message = aiError(error)
                else throw error
            }
            catch (error: Exception) { if (token == generation && input == currentRequest) message = aiError(error) }
            finally { (client as? AutoCloseable)?.close(); if (token == generation) running = false }
        }
    }
    DisposableEffect(Unit) { onDispose { generation++; job?.cancel() } }
    LaunchedEffect(request, configuration) {
        if (request != lastRequest || configuration != lastConfiguration) {
            val deletionOnly = !running && matches != null && configuration == lastConfiguration &&
                request.copy(candidates = lastRequest.candidates) == lastRequest &&
                request.candidates.size < lastRequest.candidates.size && request.candidates.all { it in lastRequest.candidates }
            cancel()
            if (deletionOnly) {
                val liveIds = request.candidates.map { it.id }.toSet()
                matches = matches?.filter { it.id in liveIds }; picked = picked.intersect(liveIds); resultRequest = request
                message = "已移除删除项，可重新匹配补充推荐"
            } else { matches = null; resultRequest = null; picked = emptySet(); message = if (attempted) "题目或知识库已变化，请重新匹配" else "" }
            lastRequest = request; lastConfiguration = configuration
        }
    }
    LaunchedEffect(selectedIds) { picked = picked - selectedIds }
    LaunchedEffect(Unit) { if (question.prompt.markdownText().isNotBlank()) startMatching() }

    // M3 settings uses the activity window; hide our native dialog while it is open.
    if (!settings) FullScreenPageDialog(repo, onDismissRequest = ::dismiss) {
        Scaffold(
            modifier = Modifier.fillMaxSize().imePadding().testTag("question-ai-match-sheet"),
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                AppTopBar(title = "AI 匹配知识点", onBack = ::dismiss, backLabel = "关闭 AI 匹配")
            },
            bottomBar = {
                Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .40f))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (running) AppOutlinedButton(onClick = { cancel(); message = "匹配已取消，可重新开始" }, modifier = Modifier.fillMaxWidth()) { Text("取消匹配") }
                        else {
                            val hasResults = !matches.isNullOrEmpty()
                            AppTonalButton(onClick = ::startMatching, modifier = Modifier.weight(1f),
                                enabled = request.promptText.isNotBlank() && request.subjectId != null && request.candidates.isNotEmpty()) {
                                Text(if (attempted) "重新匹配" else "开始匹配")
                            }
                            if (hasResults) AppButton(enabled = picked.isNotEmpty(), modifier = Modifier.weight(1f), onClick = {
                                val fresh = QuestionKnowledgeMatching.request(currentRequest.question, repo.banks.firstOrNull { it.id == bankId }?.subjectId,
                                    repo.knowledgeLibraries.toList(), repo.knowledge.toList(), currentRequest.imageDescription, repo.basicIdsForSubject(repo.banks.firstOrNull { it.id == bankId }?.subjectId))
                                if (resultRequest != fresh || resultConfiguration != knowledgeAiCacheScope(repo.aiPreferences, if (modelFactory == null) AiCredentialStore(context).read() else "fake")) { cancel(); matches = null; picked = emptySet(); message = "题目或知识库已变化，请重新匹配" }
                                else {
                                    val entries = matches.orEmpty().mapNotNull { match -> fresh.candidates.firstOrNull { it.id == match.id && it.id in picked && it.id !in currentSelected } }
                                    if (entries.isNotEmpty() && onAssociate(entries)) dismiss()
                                    else message = "草稿保存失败，请重试关联"
                                }
                            }) { Text("关联所选（${picked.size}）") }
                        }
                    }
                }
            }
        ) { pad ->
            Column(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize().padding(horizontal = 16.dp)) {
                Row(Modifier.padding(vertical = 6.dp)) {
                    Text("科目：" + (repo.subjects.firstOrNull { it.id == subjectId }?.name ?: "未绑定"))
                }
                Text("候选 ${request.candidates.size} 个 · 当前科目知识范围", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                    item {
                        if (question.prompt.markdownText().isBlank()) {
                            OutlinedTextField(description, { description = it }, label = { Text("本题文字说明") },
                                placeholder = { Text("描述图片题面的条件和要求…") }, modifier = Modifier.fillMaxWidth().testTag("question-ai-description"), minLines = 3)
                        }
                        Text(if (request.answerText.isBlank()) "依据题面文字匹配；图片内容不发送。" else "依据题面及文字参考答案匹配；图片内容不发送。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (running) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                        if (message.isNotBlank()) Text(message, Modifier.testTag("question-ai-status"), style = MaterialTheme.typography.bodyMedium)
                        if (!running && request.candidates.isEmpty() && message.isBlank()) Text("该科目没有可匹配的已命名知识点，请先在知识库添加知识")
                    }
                    items(matches.orEmpty(), key = { it.id }) { match ->
                        request.candidates.firstOrNull { it.id == match.id }?.let { entry ->
                            val exampleCount = repo.knowledgeReferences(entry.id).count { repo.isExampleBank(it.bankId) }
                            AppCard(Modifier.fillMaxWidth().testTag("question-ai-result:${entry.id}")) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Checkbox(entry.id in picked || entry.id in selectedIds, enabled = entry.id !in selectedIds,
                                            modifier = Modifier.semantics { contentDescription = "选择匹配知识点 ${entry.title}" },
                                            onCheckedChange = { checked -> picked = if (checked) picked + entry.id else picked - entry.id })
                                        MarkdownTitle(entry.title, Modifier.weight(1f), onClick = { detailId = entry.id }, identity = entry.id)
                                        if (exampleCount > 0) ExampleBadge(label = "$exampleCount 道例题")
                                    }
                                    Text("来自 ${repo.libraryName(entry.libraryId)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (entry.id in selectedIds) Text("已关联", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    if (entry.kind == NoteBlockKind.IMAGES) Text("图片知识，仅依据名称匹配", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(match.reason, style = MaterialTheme.typography.bodySmall)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        AppTonalButton(onClick = { detailId = entry.id }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text("进入知识点") }
                                        Spacer(Modifier.weight(1f))
                                        AppIconButton(Icons.Default.Delete, "从知识库删除 ${entry.title}", { deleteId = entry.id }, destructive = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (settings) AiSettingsSheet(repo) { settings = false }
    deleteId?.let { id -> repo.knowledge.firstOrNull { it.id == id }?.let { entry ->
        KnowledgeDeleteDialog(repo, entry, { deleteId = null }, { deleteId = null; if (detailId == id) detailId = null })
    } }
    detailId?.let { id -> KnowledgeBrowser(repo, null, { detailId = null }, initialDetailId = id, allLibraries = true, detailOnly = true) }
}
