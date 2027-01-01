@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yiqiu.subjectivequiz.state.EditorDraft
import com.yiqiu.subjectivequiz.state.EditorDraftStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.state.AiTextModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

internal enum class ContentMode { MARKDOWN, IMAGES }
internal enum class Side { PROMPT, ANSWER }

@Composable
internal fun QuestionEditor(repo: QuizRepository, bankId: String?, existing: Question?, onBack: () -> Unit, onDone: () -> Unit, onImage: (String) -> Unit, origin: String = "BANK", aiModelFactory: (() -> AiTextModel)? = null,
    exampleKnowledgeId: String? = null, protectedKnowledgeIds: Set<String> = emptySet(), draftOrigin: String? = null) {
    if (bankId == null) { LaunchedEffect(Unit) { onDone() }; return }
    val exampleMode = exampleKnowledgeId != null || repo.isExampleBank(bankId)
    val studyOrigin = origin == "SESSION" || origin == "KNOWLEDGE_SESSION" || origin.startsWith("LINKED:")
    val context = LocalContext.current
    val draftStore = remember { EditorDraftStore(context) }
    val recovered = remember(bankId, existing?.id, draftOrigin) {
        draftStore.read(bankId, existing?.id, draftOrigin)?.takeIf { it.bankId == bankId && (existing == null || it.question.id == existing.id) }
    }
    val initial = recovered?.question ?: existing
    val seedNote: (String) -> QuestionNote = { id ->
        val seeded = exampleKnowledgeId?.let { kid -> repo.knowledge.firstOrNull { it.id == kid }?.toBlock() }
        repo.noteFor(id).let { note -> if (note.blocks.isEmpty() && seeded != null) note.copy(blocks = listOf(seeded)) else note }
    }
    val viewingOrigin = origin == "BANK" || origin.startsWith("EXAMPLE_VIEW:")
    var viewing by rememberSaveable(existing?.id) {mutableStateOf(existing!=null && viewingOrigin)}
    val scroll = rememberScrollState()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    var closed by remember { mutableStateOf(false) }
    var number by rememberSaveable(existing?.id) { mutableStateOf(initial?.number ?: repo.nextNumber(bankId)) }
    var promptBlocks by rememberSaveable(existing?.id,stateSaver=QuestionBlocksSaver){mutableStateOf(initial?.prompt?.editBlocks()?.ifEmpty {listOf(KnowledgeContentBlock())} ?: listOf(KnowledgeContentBlock()))}
    var answerBlocks by rememberSaveable(existing?.id,stateSaver=QuestionBlocksSaver){mutableStateOf(initial?.answer?.editBlocks()?.ifEmpty {listOf(KnowledgeContentBlock())} ?: listOf(KnowledgeContentBlock()))}
    var imageBlockId by rememberSaveable {mutableStateOf("")}
    var imageQuestionId by rememberSaveable {mutableStateOf("")}
    var side by rememberSaveable { mutableStateOf(Side.PROMPT) }
    var queue by rememberSaveable(stateSaver = UriListSaver) { mutableStateOf<List<Uri>>(emptyList()) }
    var scanning by rememberSaveable { mutableStateOf<Uri?>(null) }
    var replaceIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var dirty by rememberSaveable { mutableStateOf(recovered?.dirty ?: false) }
    var leave by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resetToken by rememberSaveable { mutableStateOf(0) }
    var draftId by rememberSaveable(existing?.id) { mutableStateOf(initial?.id ?: UUID.randomUUID().toString()) }
    var draftNote by rememberSaveable(existing?.id, stateSaver = NoteSaver) { mutableStateOf(recovered?.note ?: seedNote(draftId)) }
    var showingNote by rememberSaveable { mutableStateOf(recovered?.showingNote==true && !(existing!=null && viewingOrigin)) }
    var choosingKnowledge by rememberSaveable { mutableStateOf(false) }
    var choosingKnowledgeForExample by rememberSaveable { mutableStateOf(false) }
    var showingExampleTargets by rememberSaveable { mutableStateOf(false) }
    var pendingExampleBlockIds by rememberSaveable(existing?.id, stateSaver = BankSelectionSaver) {
        mutableStateOf(recovered?.pendingExampleBlockIds ?: emptySet())
    }
    var managingExample by remember { mutableStateOf<Triple<String, String, QuestionRef>?>(null) }
    var viewingExample by remember { mutableStateOf<Pair<String, QuestionRef>?>(null) }
    var feedback by remember { mutableStateOf<FeedbackMessage?>(null) }
    val haptics = LocalAppHaptics.current
    var openNoteAfterAssociation by remember { mutableStateOf(false) }
    LaunchedEffect(choosingKnowledge, openNoteAfterAssociation) {
        if (!choosingKnowledge && openNoteAfterAssociation) {
            // Dispose the selector window before composing the note/editor focus tree.
            withFrameNanos { }
            showingNote = true; openNoteAfterAssociation = false
        }
    }
    // Restoring an editor must never resume a potentially billable AI request.
    var matchingKnowledge by remember { mutableStateOf(false) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var createdPaths by rememberSaveable { mutableStateOf(recovered?.createdPaths ?: emptySet<String>()) }

    var selectedLibrary by rememberSaveable(bankId) { mutableStateOf(repo.defaultLibraryForBank(bankId)) }
    var editingCurrent by rememberSaveable(existing?.id) { mutableStateOf(existing != null) }

    fun persistDraft(note: QuestionNote = draftNote, pendingExamples: Set<String> = pendingExampleBlockIds, flush: Boolean = false): Boolean {
        if (closed || viewing) return true
        val reconciled = repo.reconcileKnowledge(note).note
        if (note == draftNote && reconciled != draftNote) draftNote = reconciled
        val liveBlockIds = reconciled.blocks.map { it.id }.toSet()
        val prunedExamples = pendingExamples.filter { it in liveBlockIds }.toSet()
        if (pendingExamples == pendingExampleBlockIds && prunedExamples != pendingExampleBlockIds) {
            pendingExampleBlockIds = prunedExamples
        }
        val base = repo.banks.firstOrNull { it.id == bankId }?.questions?.firstOrNull { it.id == draftId }
            ?: Question(id = draftId, number = number, prompt = QuestionContent.Markdown(""), answer = QuestionContent.Markdown(""))
        val question = base.copy(number = number,
            prompt = QuestionContent.Blocks(promptBlocks),
            answer = QuestionContent.Blocks(answerBlocks))
        return draftStore.write(EditorDraft(bankId, question, reconciled, createdPaths, showingNote, dirty, origin, !editingCurrent, prunedExamples), flush)
    }
    // apply() updates the in-memory snapshot immediately and queues a disk write on every edit.
    // A synchronous checkpoint at backgrounding completes those writes before process reclamation.
    SideEffect { persistDraft() }
    val checkpoint by rememberUpdatedState { persistDraft(flush = true) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) checkpoint()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun enqueue(uris: List<Uri>) {
        val current = (if (side == Side.PROMPT) promptBlocks else answerBlocks).sumOf {it.images.size}
        queue = uris.take((20 - current).coerceAtLeast(0))
        scanning = queue.firstOrNull()
    }

    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { enqueue(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { enqueue(it) }
    val camera = rememberCameraCapture { uri, path -> cameraPath = path; enqueue(listOf(uri)) }

    fun discard() {
        closed = true
        draftStore.clear(bankId, draftId)
        val assetDir = File(context.filesDir, com.yiqiu.subjectivequiz.state.StorageNames.ASSETS).canonicalFile
        createdPaths.forEach { path ->
            runCatching { File(path).canonicalFile }.getOrNull()?.takeIf { it.path.startsWith(assetDir.path + File.separator) }?.takeUnless {repo.imageIsReferenced(it.path)}?.delete()
        }
        createdPaths = emptySet()
        onBack()
    }
    val exitSave=remember {arrayOfNulls<()->EditorSaveResult>(1)}
    fun back() {
        if(showingNote){showingNote=false;return}
        val onlyLinkedKnowledge = exampleMode && draftNote.blocks.isNotEmpty() && draftNote.blocks.all { it.knowledgeId != null }
        val blank=promptBlocks.all {it.entirelyEmpty()} && answerBlocks.all {it.entirelyEmpty()} && (draftNote.blocks.isEmpty() || onlyLinkedKnowledge)
        if(viewing || (blank && !editingCurrent) || (!dirty && editingCurrent)){discard();return}
        if(exitSave[0]?.invoke()!=EditorSaveResult.SAVED)leave=true
    }
    BackHandler(enabled = !showingNote && scanning == null) { back() }

    if (leave) ComfortAlertDialog(
        onDismissRequest = { leave = false },
        title = { Text("当前题目尚未保存") },
        text = { Text((error ?: "当前内容不符合保存要求。")+"\n继续完善后可保存；放弃退出将丢弃本次未保存内容，已保存的知识点继续保留。") },
        confirmButton = { AppDestructiveButton(onClick = { discard() }) { Text("放弃并退出") } },
        dismissButton = { AppTextButton(onClick = { leave = false }) { Text("继续完善") } }
    )

    scanning?.let { uri ->
        val previousImage=replaceIndex?.let {index->(if(side==Side.PROMPT)promptBlocks else answerBlocks).firstOrNull {it.id==imageBlockId}?.images?.getOrNull(index)}
        ScanScreen(
            uri,originalPath=previousImage?.originalPath,recipe=previousImage?.editRecipe,retainOriginal=replaceIndex==null || previousImage?.originalPath!=null,
            onCancel = { cameraPath?.let { File(it).delete() }; cameraPath = null; replaceIndex = null; queue = queue.drop(1); scanning = queue.firstOrNull() },
            onComplete = { img ->
                createdPaths = createdPaths + listOfNotNull(img.localPath,img.originalPath)
                if(imageQuestionId==draftId) {
                    fun attach(blocks:List<KnowledgeContentBlock>)=blocks.map {b->if(b.id!=imageBlockId)b else b.copy(images=(replaceIndex?.let {i->b.images.toMutableList().apply {if(i in indices)set(i,img)}} ?: (b.images+img)).mapIndexed {i,image->image.copy(order=i)})}
                    if(side==Side.PROMPT)promptBlocks=attach(promptBlocks) else answerBlocks=attach(answerBlocks)
                }
                cameraPath?.let { File(it).delete() }; cameraPath = null
                replaceIndex = null; dirty = true; queue = queue.drop(1); scanning = queue.firstOrNull()
            }
        )
        return
    }

    if (matchingKnowledge) QuestionKnowledgeMatchSheet(repo, bankId,
        Question(id = draftId, number = number, prompt = QuestionContent.Blocks(promptBlocks), answer = QuestionContent.Blocks(answerBlocks)),
        draftNote.blocks.mapNotNull { it.knowledgeId }.toSet(), onDismiss = { matchingKnowledge = false }, modelFactory = aiModelFactory,
        onAssociate = { entries ->
            val appended = appendKnowledge(draftNote, entries)
            val wasDirty = dirty; dirty = true
            if (persistDraft(appended, flush = true)) {
                val count = appended.blocks.size - draftNote.blocks.size; draftNote = appended
                Toast.makeText(context, "已关联 $count 个知识点到本题草稿", Toast.LENGTH_SHORT).show(); true
            } else { dirty = wasDirty; error = "知识输入保存失败，请重试"; false }
        })

    fun currentPromptContent() = QuestionContent.Blocks(promptBlocks.filterNot { it.entirelyEmpty() })
    fun currentAnswerContent() = QuestionContent.Blocks(answerBlocks.filterNot { it.entirelyEmpty() })
    fun findCommittedExample(knowledgeId: String): QuestionRef? =
        repo.findExampleQuestion(knowledgeId, currentPromptContent(), currentAnswerContent())
    val readinessHint = exampleReadinessHint(promptBlocks, answerBlocks)
    fun buildExampleTargets(): List<ExampleTargetItem> = draftNote.blocks.mapIndexedNotNull { index, block ->
        val include = block.knowledgeId != null || block.hasContent() || block.title.isNotBlank() || block.id in pendingExampleBlockIds
        if (!include) return@mapIndexedNotNull null
        val committed = block.knowledgeId?.let(::findCommittedExample)
        val state = when {
            committed != null -> ExampleBindingState.Committed(committed)
            !viewing && block.id in pendingExampleBlockIds -> ExampleBindingState.Staged
            else -> ExampleBindingState.None
        }
        ExampleTargetItem(block.id, block.knowledgeId, block.title.ifBlank { "知识点 ${index + 1}" }, state)
    }
    fun togglePendingExample(blockId: String, showFeedback: Boolean = false): Boolean {
        val next = if (blockId in pendingExampleBlockIds) pendingExampleBlockIds - blockId else pendingExampleBlockIds + blockId
        val added = blockId in next
        pendingExampleBlockIds = next
        dirty = true
        persistDraft(pendingExamples = next, flush = true)
        if (showFeedback) {
            val idx = draftNote.blocks.indexOfFirst { it.id == blockId }
            val title = draftNote.blocks.getOrNull(idx)?.title?.ifBlank { "知识点 ${idx + 1}" } ?: "当前知识点"
            feedback = if (added) {
                FeedbackMessage(text = "已标记例题「$title」", tone = FeedbackTone.STAGED, detail = readinessHint)
            } else {
                FeedbackMessage(text = "已取消标记「$title」", tone = FeedbackTone.INFO)
            }
        }
        return added
    }
    fun setAsExample(knowledgeId: String): Boolean {
        val prompt = currentPromptContent()
        val answer = currentAnswerContent()
        val created = repo.setQuestionAsExample(knowledgeId, prompt, answer)
        val title = repo.knowledge.firstOrNull { it.id == knowledgeId }?.title ?: "该知识点"
        if (created != null) {
            haptics.confirm()
            feedback = FeedbackMessage(
                text = "已把本题设为「$title」的例题",
                tone = FeedbackTone.SUCCESS,
                detail = "收录于「${repo.bankListName(created.bankId)} / 例题」· 第 ${created.question.number} 题"
            )
        } else {
            feedback = FeedbackMessage(text = "本题已是「$title」的例题", tone = FeedbackTone.INFO)
        }
        return created != null
    }
    fun setAsExampleForBlock(blockId: String) {
        runCatching {
            val prompt = currentPromptContent()
            val answer = currentAnswerContent()
            val target = draftNote.blocks.firstOrNull { it.id == blockId } ?: error("知识点不存在")
            val knowledgeId = target.knowledgeId ?: error("请先补全并保存这条知识")
            setAsExample(knowledgeId)
        }.onFailure {
            haptics.reject()
            Toast.makeText(context, it.message ?: "设为例题失败，请重试", Toast.LENGTH_LONG).show()
        }
    }
    fun collectBoundKnowledgeExamples(): List<BoundKnowledgeExampleEntry> {
        val seen = HashSet<String>()
        val result = ArrayList<BoundKnowledgeExampleEntry>()
        draftNote.blocks.forEach { blk ->
            val kid = blk.knowledgeId?.let(repo::resolveKnowledgeId) ?: return@forEach
            val kTitle = repo.knowledge.firstOrNull { it.id == kid }?.title ?: blk.title
            repo.knowledgeReferences(kid)
                .filter { repo.isExampleBank(it.bankId) }
                .forEach { exRef ->
                    if (seen.add("$kid:${exRef.question.id}")) {
                        result += BoundKnowledgeExampleEntry(kid, kTitle, exRef)
                    }
                }
        }
        return result
    }

    if (choosingKnowledge || choosingKnowledgeForExample) KnowledgeBrowser(repo, repo.knowledgeScope(bankId), onDismiss = { choosingKnowledge = false; choosingKnowledgeForExample = false },
        initialLibraryId = repo.libraryForBank(bankId), selectedIds = draftNote.blocks.mapNotNull { it.knowledgeId }.toSet(),
        initialSectionId = repo.banks.firstOrNull { it.id == bankId }?.sectionId,
        initialChapterId = repo.banks.firstOrNull { it.id == bankId }?.chapterId,
        onAdd = { entries ->
            val before = draftNote.blocks.size
            val appended = appendKnowledge(draftNote, entries)
            val added = appended.blocks.drop(before)
            val nextPending = if (choosingKnowledgeForExample && !viewing && added.size == 1 &&
                added.first().knowledgeId?.let(::findCommittedExample) == null) {
                pendingExampleBlockIds + added.first().id
            } else pendingExampleBlockIds
            check(persistDraft(appended, nextPending, flush = true)) { "知识输入保存失败，请重试" }
            draftNote = appended
            pendingExampleBlockIds = nextPending
            dirty = true
            if (choosingKnowledgeForExample) {
                choosingKnowledgeForExample = false
                if (viewing) {
                    when {
                        added.size == 1 -> setAsExampleForBlock(added.first().id)
                        added.size > 1 -> showingExampleTargets = true
                    }
                } else {
                    when {
                        added.size == 1 -> {
                            val title = added.first().title.ifBlank { "所选知识点" }
                            if (added.first().id in nextPending) {
                                haptics.toggle(true)
                                feedback = FeedbackMessage(text = "已关联并标记「$title」", tone = FeedbackTone.STAGED, detail = readinessHint)
                            } else {
                                feedback = FeedbackMessage(text = "已是例题「$title」", tone = FeedbackTone.INFO)
                            }
                        }
                        added.size > 1 -> showingExampleTargets = true
                    }
                }
            } else openNoteAfterAssociation = true
        })

    if (showingExampleTargets && !exampleMode) {
        val targets = buildExampleTargets()
        ExampleTargetsSheet(
            repo = repo,
            targets = targets,
            stagedMode = !viewing,
            readinessHint = readinessHint,
            onToggleTarget = { item ->
                if (!viewing) togglePendingExample(item.blockId, showFeedback = true)
                else setAsExampleForBlock(item.blockId)
            },
            onManageCommitted = { item, ref ->
                val kid = item.knowledgeId ?: return@ExampleTargetsSheet
                showingExampleTargets = false
                managingExample = Triple(kid, item.title, ref)
            },
            onDismiss = { showingExampleTargets = false },
            onPickFromLibrary = if (!viewing) ({
                showingExampleTargets = false
                choosingKnowledgeForExample = true
            }) else null
        )
    }

    managingExample?.let { (kid, ktitle, exRef) ->
        ExampleManageSheet(
            repo = repo,
            knowledgeTitle = ktitle,
            exampleRef = exRef,
            onOpenExample = { liveRef ->
                managingExample = null
                viewingExample = kid to liveRef
            },
            onRemoveExample = { liveRef ->
                runCatching { repo.removeExampleQuestion(liveRef.bankId, liveRef.question.id) }
                    .onSuccess {
                        managingExample = null
                        haptics.confirm()
                        feedback = FeedbackMessage(
                            text = "已移除「$ktitle」的例题副本",
                            tone = FeedbackTone.INFO,
                            detail = "原题和知识点关联均已保留"
                        )
                    }
                    .onFailure {
                        haptics.reject()
                        Toast.makeText(context, it.message ?: "移除例题副本失败", Toast.LENGTH_LONG).show()
                    }
            },
            onDismiss = { managingExample = null },
            onImage = onImage
        )
    }

    viewingExample?.let { (kid, exRef) ->
        ExampleQuestionViewerDialog(
            repo = repo,
            knowledgeId = kid,
            exampleRef = exRef,
            onDismiss = { viewingExample = null }
        )
    }

    if (showingNote) {
        val draftQuestion = Question(id = draftId, number = number, prompt = QuestionContent.Blocks(promptBlocks), answer = QuestionContent.Blocks(answerBlocks))
        NoteScreen(repo, QuestionRef(bankId, repo.banks.firstOrNull { it.id == bankId }?.name.orEmpty(), draftQuestion), onBack = { showingNote = false; if(viewing)draftNote=com.yiqiu.subjectivequiz.state.NoteDraftStore(context).read(draftId) ?: repo.noteFor(draftId) }, onImage = onImage,
            draftNote = if(viewing) null else draftNote, onDraftChange = if(viewing) null else ({
                val liveIds = it.blocks.map { b -> b.id }.toSet()
                val pruned = pendingExampleBlockIds.filter { id -> id in liveIds }.toSet()
                if (it != draftNote) { draftNote = it; dirty = true }
                if (pruned != pendingExampleBlockIds) pendingExampleBlockIds = pruned
                persistDraft(it, pruned, flush = true); Unit
            }),
            onNewImage = { createdPaths = createdPaths + it }, initialEditing = draftNote.blocks.any { it.knowledgeId == null || it.hasContent() && (it.title.isBlank() || it.kind == NoteBlockKind.IMAGES && it.needsNaming) },
            lockedKnowledgeIds = protectedKnowledgeIds,
            onSetExample = if (!exampleMode && viewing) ({ knowledgeId -> setAsExample(knowledgeId) }) else null,
            pendingExampleBlockIds = if (!exampleMode && !viewing) pendingExampleBlockIds else emptySet(),
            onTogglePendingExample = if (!exampleMode && !viewing) ({ blockId -> togglePendingExample(blockId) }) else null,
            findCommittedExample = if (!exampleMode) (::findCommittedExample) else null,
            exampleReadinessHint = readinessHint)
        return
    }

    fun save(next: Boolean, stay: Boolean = false): EditorSaveResult {
        val reconciled = repo.reconcileKnowledge(draftNote).note
        var savingNote = reconciled
        protectedKnowledgeIds.mapNotNull { id -> repo.knowledge.firstOrNull { it.id == id } }.forEach { entry ->
            if (savingNote.blocks.none { it.knowledgeId == entry.id }) savingNote = savingNote.copy(blocks = savingNote.blocks + entry.toBlock())
        }
        draftNote = savingNote
        val p = QuestionContent.Blocks(promptBlocks.filterNot {it.entirelyEmpty()})
        val a = QuestionContent.Blocks(answerBlocks.filterNot {it.entirelyEmpty()})
        error = when {
            !p.isValid() -> "请完整填写题面"
            !a.isValid() -> "请完整填写参考答案"
            (p.blocks+a.blocks).any {it.kind==NoteBlockKind.MARKDOWN && MathMarkdown.containsForbiddenImage(it.text)} -> "Markdown 不允许图片语法，请添加图片块"
            (p.blocks+a.blocks).flatMap {it.images}.any {!File(it.localPath).isFile || it.originalPath?.let {path->!File(path).isFile}==true} -> "图片文件缺失，请重新选择图片"
            else -> null
        }
        if (error == null) {
            val missingPosition = draftNote.blocks.any { b -> b.hasContent() && b.knowledgeId == null &&
                repo.knowledgeSections.none { it.id == (b.destinationSectionId ?: repo.banks.firstOrNull { bank -> bank.id == bankId }?.sectionId) &&
                    it.libraryId == (b.destinationLibraryId ?: repo.defaultLibraryForBank(bankId)) } }
            if (missingPosition) { error = "请为每个新知识点选择章节"; persistDraft(flush = true); return EditorSaveResult.FAILED }
            val base = repo.banks.firstOrNull { it.id == bankId }?.questions?.firstOrNull { it.id == draftId }
            val question = base?.copy(number = number, prompt = p, answer = a, status = QuestionStatus.READY)
                ?: Question(id = draftId, number = number, prompt = p, answer = a)
            val invalidKnowledge=draftNote.blocks.indexOfFirst {b->b.knowledgeId==null && !(b.title.isBlank() && b.content().all {it.entirelyEmpty()}) && !repo.isCompleteKnowledgePage(QuestionRef(bankId,"",question),b)}
            if(invalidKnowledge>=0){error="第 ${invalidKnowledge+1} 条知识的名称、位置或笔记内容未填写完整";return EditorSaveResult.FAILED}
            val saveResult = try {
                val activeExamples = if (exampleMode) emptySet() else pendingExampleBlockIds.filter { id -> draftNote.blocks.any { it.id == id } }.toSet()
                repo.saveQuestionWithNoteAndExamples(bankId, question, draftNote, activeExamples, requireTitles = true, libraryId = selectedLibrary)
            } catch (failure: Exception) {
                error = failure.message ?: "保存失败"; Toast.makeText(context, error, Toast.LENGTH_LONG).show(); persistDraft(flush = true)
                return EditorSaveResult.FAILED
            }
            promptBlocks=p.blocks;answerBlocks=a.blocks
            draftNote = repo.noteFor(question.id)
            pendingExampleBlockIds = emptySet()
            createdPaths = emptySet()
            dirty = false
            val savedSummary = when {
                saveResult.createdExamples > 0 && saveResult.alreadyExampleCount > 0 ->
                    "题目已保存，并生成 ${saveResult.createdExamples} 道例题（另有 ${saveResult.alreadyExampleCount} 条已收录）"
                saveResult.createdExamples > 0 ->
                    "题目已保存，并生成 ${saveResult.createdExamples} 道例题"
                saveResult.alreadyExampleCount > 0 ->
                    "题目已保存，本题已是对应知识点的例题"
                else -> "题目和知识已保存"
            }
            if (next) {
                editingCurrent = false
                draftId = UUID.randomUUID().toString()
                draftNote = seedNote(draftId)
                number = repo.nextNumber(bankId)
                promptBlocks=listOf(KnowledgeContentBlock());answerBlocks=listOf(KnowledgeContentBlock())
                side=Side.PROMPT;imageBlockId="";imageQuestionId=""
                resetToken++
                focus.clearFocus(); keyboard?.hide()
                scope.launch { scroll.scrollTo(0) }
                persistDraft(flush = true)
                haptics.confirm()
                if (saveResult.createdExamples > 0 || saveResult.alreadyExampleCount > 0) {
                    feedback = FeedbackMessage(text = savedSummary, tone = FeedbackTone.SUCCESS)
                }
            } else if (stay) {
                editingCurrent=true;persistDraft(flush=true)
                haptics.confirm()
                feedback = FeedbackMessage(text = savedSummary, tone = FeedbackTone.SUCCESS)
            } else {
                closed=true;draftStore.clear(bankId,draftId)
                if (saveResult.createdExamples > 0) Toast.makeText(context, savedSummary, Toast.LENGTH_SHORT).show()
                onDone()
            }
        } else {
            persistDraft(flush=true)
            if(stay || next)Toast.makeText(context,error ?: "请完善题目后保存",Toast.LENGTH_LONG).show()
        }
        return if(error==null)EditorSaveResult.SAVED else EditorSaveResult.FAILED
    }

    SideEffect {exitSave[0]={save(false)}}

    if(viewing) {
        BackHandler {onBack()}
        Scaffold(containerColor=androidx.compose.ui.graphics.Color.Transparent,topBar={AppTopBar(if(exampleMode) "查看例题" else "查看题目",onBack,actions={
            AppBarTextAction(if(exampleMode) "编辑例题" else "编辑题目",{viewing=false},icon=Icons.Default.Edit, primary = true,
                accent = if (exampleMode) LocalAppAccents.current.amber else null)
        })}) {padding->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(AppLayout.page),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                if (exampleMode) exampleKnowledgeId?.let { id -> repo.knowledge.firstOrNull { it.id == id } }?.let { ExampleBoundKnowledge(it) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if(exampleMode) "例题 $number" else "第 $number 题", Modifier.weight(1f), style=MaterialTheme.typography.titleLarge)
                    AppTonalButton(onClick={showingNote=true}, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding){
                        Icon(Icons.Default.EditNote, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(if(exampleMode) "查看关联知识点" else "查看本题知识")
                    }
                }
                ReadingCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){StudySectionTitle("题面", Icons.Default.Description);QuestionContentView(QuestionContent.Blocks(promptBlocks),onImageClick=onImage)}}
                QuestionKnowledgeTags(repo, draftId, noteOverride = draftNote, initiallyExpanded = true)
                if (!exampleMode) {
                    val targets = buildExampleTargets()
                    FeedbackBanner(message = feedback, onDismiss = { feedback = null })
                    if (targets.isNotEmpty()) ExampleStatusCard(
                        repo = repo,
                        targets = targets,
                        stagedMode = false,
                        onPrimaryClick = {
                            if (targets.size == 1) {
                                val only = targets.first()
                                when (val s = only.state) {
                                    is ExampleBindingState.Committed -> only.knowledgeId?.let { managingExample = Triple(it, only.title, s.ref) }
                                    else -> setAsExampleForBlock(only.blockId)
                                }
                            } else showingExampleTargets = true
                        },
                        onChipClick = { item ->
                            val s = item.state
                            if (s is ExampleBindingState.Committed && item.knowledgeId != null) {
                                managingExample = Triple(item.knowledgeId, item.title, s.ref)
                            } else showingExampleTargets = true
                        }
                    )
                    QuestionBoundExamplesSection(
                        repo = repo,
                        entries = collectBoundKnowledgeExamples(),
                        currentQuestionId = draftId,
                        onViewExample = { kid, exRef -> viewingExample = kid to exRef },
                        onManageExample = { kid, kTitle, exRef -> managingExample = Triple(kid, kTitle, exRef) },
                        onImage = onImage,
                        initiallyExpanded = true
                    )
                }
                ReadingCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){StudySectionTitle("参考答案", Icons.Default.CheckCircleOutline);QuestionContentView(QuestionContent.Blocks(answerBlocks),onImageClick=onImage)}}
            }
        }
        return
    }

    Scaffold(containerColor = androidx.compose.ui.graphics.Color.Transparent, topBar = {
        EditorTopBar(if (!editingCurrent) (if(exampleMode) "录入例题" else "录入题目") else (if(exampleMode) "编辑例题" else "编辑题目"), onBack = { back() }, onSave = { save(false, stay = true) },
            onNext = if (studyOrigin) null else ({ save(true); Unit }))
    }) { p ->
        BoxWithConstraints(Modifier.padding(p).consumeWindowInsets(p).fillMaxSize().imePadding()) {
        CompositionLocalProvider(LocalEditorViewportHeight provides maxHeight) {
        PageEntrance(draftId, translate = false) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(AppLayout.page),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (exampleMode) exampleKnowledgeId?.let { id -> repo.knowledge.firstOrNull { it.id == id } }?.let { ExampleBoundKnowledge(it) }
            SectionTitle(if(exampleMode) (if (editingCurrent) "完善这道例题" else "记录一道例题") else (if (editingCurrent) "完善这道题" else "记录刚做完的题"),
                if(exampleMode) "例题会排在绑定知识点的题目首位；可继续关联其他知识点" else "题面、答案和知识会在保存时一起提交")
            OutlinedTextField(number, { number = it; dirty = true }, label = { Text(if(exampleMode) "例题号" else "题号") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTonalButton(onClick = { choosingKnowledge = true }, shape = AppButtonStyle.pillShape, contentPadding = AppButtonStyle.compactPadding) {
                    Icon(KnowledgeIcon, null, Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)); Text("知识库")
                }
                AppTonalButton(onClick = { matchingKnowledge = true }, shape = AppButtonStyle.pillShape, contentPadding = AppButtonStyle.compactPadding) {
                    Icon(Icons.Default.AutoAwesome, null, Modifier.size(17.dp)); Spacer(Modifier.width(6.dp)); Text("AI 匹配知识点")
                }
                AppOutlinedButton(colors = appOutlinedButtonColors(), onClick = { showingNote = true }, shape = AppButtonStyle.pillShape, contentPadding = AppButtonStyle.compactPadding) {
                    Icon(Icons.Default.EditNote, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (draftNote.isBlank()) "添加本题知识" else "查看／编辑本题知识")
                }
            }
            if (!exampleMode) {
                val targets = buildExampleTargets()
                ExampleStatusCard(
                    repo = repo,
                    targets = targets,
                    stagedMode = true,
                    readinessHint = readinessHint,
                    onPrimaryClick = {
                        when {
                            targets.isEmpty() -> choosingKnowledgeForExample = true
                            targets.size == 1 -> {
                                val only = targets.first()
                                when (val s = only.state) {
                                    is ExampleBindingState.Committed -> only.knowledgeId?.let { managingExample = Triple(it, only.title, s.ref) }
                                    ExampleBindingState.Staged, ExampleBindingState.None -> togglePendingExample(only.blockId, showFeedback = true)
                                }
                            }
                            else -> showingExampleTargets = true
                        }
                    },
                    onChipClick = { item ->
                        val s = item.state
                        if (s is ExampleBindingState.Committed && item.knowledgeId != null) {
                            managingExample = Triple(item.knowledgeId, item.title, s.ref)
                        } else showingExampleTargets = true
                    }
                )
                FeedbackBanner(message = feedback, onDismiss = { feedback = null })
            }
            QuestionKnowledgeTags(repo, draftId, noteOverride = draftNote, initiallyExpanded = true)
            if (!exampleMode) {
                QuestionBoundExamplesSection(
                    repo = repo,
                    entries = collectBoundKnowledgeExamples(),
                    currentQuestionId = draftId,
                    onViewExample = { kid, exRef -> viewingExample = kid to exRef },
                    onManageExample = { kid, kTitle, exRef -> managingExample = Triple(kid, kTitle, exRef) },
                    onImage = onImage,
                    initiallyExpanded = true
                )
            }
            fun launchImages(targetSide:Side,b:KnowledgeContentBlock,action:String,index:Int?=null) {
                side=targetSide;imageBlockId=b.id;imageQuestionId=draftId;replaceIndex=index
                when(action){"photos"->photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly));"files"->files.launch(arrayOf("image/*"));"camera"->camera();else->{val img=b.images[index!!];queue=listOf(Uri.fromFile(File(img.originalPath ?: img.localPath)));scanning=queue.first()}}
            }
            QuestionBlockEditor("题面",promptBlocks,{promptBlocks=it;dirty=true},"$draftId:prompt",onImage,{b,action,index->launchImages(Side.PROMPT,b,action,index)})
            QuestionBlockEditor("参考答案",answerBlocks,{answerBlocks=it;dirty=true},"$draftId:answer",onImage,{b,action,index->launchImages(Side.ANSWER,b,action,index)})
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!studyOrigin) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppOutlinedButton(
                        colors = appOutlinedButtonColors(),
                        onClick = { save(false) },
                        shape = AppButtonStyle.pillShape,
                        modifier = Modifier.weight(1f)
                    ) { Text(if (exampleMode) "保存并返回" else "保存并返回题库", maxLines = 1) }
                    AppButton(
                        onClick = { save(true) },
                        shape = AppButtonStyle.pillShape,
                        modifier = Modifier.weight(1.15f)
                    ) { Text(if (exampleMode) "保存并录下一例题" else "保存并录入下一题", maxLines = 1) }
                }
            } else {
                AppButton(
                    onClick = { save(false) },
                    shape = AppButtonStyle.pillShape,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("保存并返回练习") }
            }
            Spacer(Modifier.height(24.dp))
        }
        }
        }
        }
    }
}

@Composable
internal fun ContentEditor(
    label: String,
    mode: ContentMode,
    onMode: (ContentMode) -> Unit,
    text: String,
    onText: (String) -> Unit,
    images: List<QuestionImage>,
    onImages: (List<QuestionImage>) -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onCamera: () -> Unit,
    onReprocess: (Int) -> Unit,
    onImage: (String) -> Unit,
    resetToken: Int = 0,
    sections: List<MarkdownSection>? = null,
    onSections: ((List<MarkdownSection>) -> Unit)? = null,
    editorScope: String = label,
    retainOnSwitch:Boolean=false,
    embedded: Boolean = false
) {
    var preview by rememberSaveable(editorScope,resetToken) { mutableStateOf(false) }
    var requested by remember { mutableStateOf<ContentMode?>(null) }
    LaunchedEffect(resetToken) { if (resetToken > 0) preview = false }
    requested?.let { new ->
        ComfortAlertDialog(
            onDismissRequest = { requested = null },
            title = { Text("切换内容形式？") },
            text = { Text("切换会清除当前${label}内容。") },
            confirmButton = {
                AppDestructiveButton(onClick = {
                    if (new == ContentMode.MARKDOWN) onImages(emptyList()) else onText("")
                    onMode(new); requested = null
                }) { Text("清除并切换") }
            },
            dismissButton = { AppTextButton(onClick = { requested = null }) { Text("取消") } }
        )
    }
    val inner: @Composable ColumnScope.() -> Unit = {
        if (!embedded) SectionTitle(label, if (mode == ContentMode.IMAGES) "${images.size}/20 张图片，可拍照或导入" else "支持 Markdown 和公式")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ContentMode.entries.forEachIndexed { i, m ->
                SegmentedButton(selected = mode == m, onClick = {
                    val has = if (mode == ContentMode.MARKDOWN) text.isNotBlank() else images.isNotEmpty()
                    if (m != mode) { if (has && !retainOnSwitch) requested = m else onMode(m) }
                }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(if (m == ContentMode.MARKDOWN) "Markdown" else "图片") }
            }
        }
        if (mode == ContentMode.MARKDOWN) {
            if (sections != null && onSections != null) MarkdownSectionsEditor(sections, onSections, editorScope, resetToken)
            else {
            MarkdownEditorActions(preview, { preview = it }, text, onText, editorScope)
            if (preview) Surface(
                Modifier.fillMaxWidth().heightIn(min = 140.dp),
                shape = RoundedCornerShape(16.dp), tonalElevation = 1.dp
            ) { MarkdownContent(text, Modifier.padding(14.dp)) }
            else {
                MarkdownEditor(
                    text = text, onText = onText,
                    placeholder = "输入或粘贴 Markdown；公式支持 \$...\$、\$\$...\$\$、\\(...\\)、\\[...\\]",
                    minHeight = 160.dp, spacing = 10.dp, editorKey = editorScope, resetToken = resetToken
                )
            }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTonalButton(onClick = onPhotos, enabled = images.size < 20, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text("从相册选择") }
                AppOutlinedButton(colors = appOutlinedButtonColors(), onClick = onFiles, enabled = images.size < 20, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text("从文件选择") }
                AppOutlinedButton(colors = appOutlinedButtonColors(), onClick = onCamera, enabled = images.size < 20, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text("拍照") }
            }
            EditableImageList(images, onMove = { a, b -> onImages(images.toMutableList().apply { add(b, removeAt(a)) }) }, onRemove = { i -> onImages(images.toMutableList().apply { removeAt(i) }) }, onReprocess = onReprocess, onView = onImage)
        }
    }
    if (embedded) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = inner)
    else AppCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(UiSpacing.cardRadius)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = inner)
    }
}


@Composable internal fun QuestionBlockEditor(label:String,blocks:List<KnowledgeContentBlock>,onChange:(List<KnowledgeContentBlock>)->Unit,scope:String,onImage:(String)->Unit,onImport:(KnowledgeContentBlock,String,Int?)->Unit) {
    var deleting by remember {mutableStateOf<String?>(null)}
    fun remove(id:String){onChange(blocks.filterNot {it.id==id}.ifEmpty {listOf(KnowledgeContentBlock())});deleting=null}
    if(deleting!=null)ComfortAlertDialog(onDismissRequest={deleting=null},title={Text("删除内容块？")},text={Text("此块中的 Markdown 和图片将从当前题目移除。")},confirmButton={AppDestructiveButton(onClick={remove(deleting!!)}){Text("删除")}},dismissButton={AppTextButton(onClick={deleting=null}){Text("取消")}})
    AppCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        SectionTitle(label,"支持 Markdown 与图片混排")
        blocks.forEachIndexed {index,b->key(scope,b.id){
            fun update(value:KnowledgeContentBlock)=onChange(blocks.map {if(it.id==b.id)value.copy(images=value.images.mapIndexed {i,image->image.copy(order=i)}) else it})
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .72f),
                border = BorderStroke(.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("内容块 ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        if (blocks.size > 1) {
                            AppIconButton(Icons.Default.KeyboardArrowUp, "上移", { onChange(blocks.toMutableList().apply { add(index - 1, removeAt(index)) }) }, enabled = index > 0, iconSize = 20.dp)
                            AppIconButton(Icons.Default.KeyboardArrowDown, "下移", { onChange(blocks.toMutableList().apply { add(index + 1, removeAt(index)) }) }, enabled = index < blocks.lastIndex, iconSize = 20.dp)
                        }
                        AppIconButton(Icons.Default.DeleteOutline, "删除块 ${index + 1}", { if (b.entirelyEmpty()) remove(b.id) else deleting = b.id }, destructive = true, iconSize = 19.dp)
                    }
                    ContentEditor("内容块 ${index+1}",if(b.kind==NoteBlockKind.MARKDOWN)ContentMode.MARKDOWN else ContentMode.IMAGES,{update(b.copy(kind=if(it==ContentMode.MARKDOWN)NoteBlockKind.MARKDOWN else NoteBlockKind.IMAGES))},b.text,{update(b.copy(text=it))},b.images,{update(b.copy(images=it))},{onImport(b,"photos",null)},{onImport(b,"files",null)},{onImport(b,"camera",null)},{onImport(b,"reprocess",it)},onImage,editorScope="$scope:${b.id}",retainOnSwitch=true,embedded=true)
                }
            }
        }}
        AppTonalButton(onClick={onChange(blocks+KnowledgeContentBlock())},modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("添加内容块")}
    }}
}
