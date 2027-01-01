@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.launch

internal val LocalRecordingExit = staticCompositionLocalOf<((Any, (() -> Unit)?)->Unit)?> {null}
internal val LocalCancelRecordingExit = staticCompositionLocalOf<(() -> Unit)?> {null}

@Composable
internal fun KnowledgeWorkflow(repo:QuizRepository,libraryId:String?,sectionId:String?,origin:String,existingKnowledgeId:String?,
    onDismiss:()->Unit,onSaved:(KnowledgeEntry)->Unit,onBackRequest:((()->Unit)->Unit)?=null,initialDraftId:String?=null) {
    val context=LocalContext.current
    val store=remember { KnowledgeDraftStore(context) }
    val rootId=rememberSaveable {
        val existing=existingKnowledgeId?.let { id -> repo.knowledge.firstOrNull { it.id==id } }
        var selected = initialDraftId?.let(store::read) ?: if(existing!=null) store.read(existing.id) ?: KnowledgeEditorDraft.from(existing)
            else if(sectionId!=null) store.inSection(sectionId) ?: KnowledgeEditorDraft(libraryId=libraryId,sectionId=sectionId,origin=origin)
            else store.stack().firstOrNull()?.let(store::read) ?: store.read() ?: KnowledgeEditorDraft(libraryId=libraryId,origin=origin)
        val history=store.stack()
        if(existing!=null && (store.activeType()!="KNOWLEDGE" || history.isEmpty())) selected=selected.copy(parentKnowledgeId=null,returnToDraftId=null)
        if(existing!=null && history.isNotEmpty() && selected.id !in history && store.activeType()=="KNOWLEDGE")
            check(store.push(selected.copy(parentKnowledgeId=null,returnToDraftId=history.last()))) { "输入保存失败" }
        else if(history.firstOrNull()!=selected.id || store.activeType()!="KNOWLEDGE") check(store.openRoot(selected)) { "输入保存失败" }
        selected.id
    }
    var explicitEditConsumed by rememberSaveable {mutableStateOf(false)}
    var boundaryId by rememberSaveable { mutableStateOf(rootId) }
    var revision by remember { mutableIntStateOf(0) }
    val history = remember(revision) { store.stack() }
    val current = remember(revision) { history.lastOrNull()?.let(store::read) }
    val states=rememberSaveableStateHolder()
    var selectingExisting by rememberSaveable { mutableStateOf<String?>(null) }
    var merging by rememberSaveable {mutableStateOf(false)}
    var browsingLibrary by rememberSaveable { mutableStateOf(false) }
    var exampleKnowledgeId by rememberSaveable { mutableStateOf<String?>(null) }
    var exampleBeforeCount by rememberSaveable { mutableIntStateOf(0) }
    var managingExample by remember { mutableStateOf<Pair<String, QuestionRef>?>(null) }
    var viewingExample by remember { mutableStateOf<Pair<String, QuestionRef>?>(null) }
    var exampleImage by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf("") }
    var feedback by remember { mutableStateOf<FeedbackMessage?>(null) }
    var exitingToTab by rememberSaveable {mutableStateOf(false)}
    val haptics = LocalAppHaptics.current
    val exitAll=remember {arrayOfNulls<()->Unit>(1)}
    val registerExit=LocalRecordingExit.current;val cancelExit=LocalCancelRecordingExit.current
    val exitToken=remember {Any()}
    var discardConfirm by rememberSaveable { mutableStateOf(false) }
    var retryAction by rememberSaveable { mutableStateOf<KnowledgeSaveAction?>(null) }
    val checkpoint=remember { arrayOfNulls<()->Unit>(1) }
    val focus=LocalFocusManager.current; val keyboard=LocalSoftwareKeyboardController.current
    fun refresh() { revision++; error="";retryAction=null;feedback=null; focus.clearFocus(force=true); keyboard?.hide() }
    fun finish() { if(store.deactivate()) onDismiss() else error="输入保存失败，请重试" }
    fun update(value:KnowledgeEditorDraft) {
        val durable=store.write(value.copy(updatedAt=System.currentTimeMillis()))
        revision++; feedback=null
        if(!durable) error="输入保存失败，请勿退出"
    }
    fun save(action:KnowledgeSaveAction):Boolean = try {
        val id=store.stack().lastOrNull() ?: error("当前输入不存在")
        val boundaryWasCurrent = id==boundaryId
        val input=store.read(id) ?: error("当前输入不存在")
        val blocks=input.contentBlocks.ifEmpty {listOf(KnowledgeContentBlock("legacy",input.kind,input.text,input.images))}
        require(blocks.none {it.kind==NoteBlockKind.MARKDOWN && MathMarkdown.containsForbiddenImage(it.text)}) {"Markdown 不允许图片语法，请添加图片块"}
        require(blocks.flatMap {it.images}.all {java.io.File(it.localPath).isFile && (it.originalPath==null || java.io.File(it.originalPath).isFile)}) {"图片文件缺失，请重新选择"}
        val entry=repo.commitKnowledgeDraft(id,action)
        if(action==KnowledgeSaveAction.NEXT && boundaryWasCurrent) boundaryId=store.stack().last()
        onSaved(entry); refresh(); haptics.confirm()
        feedback = FeedbackMessage(
            text = "已保存「${entry.title}」",
            tone = FeedbackTone.SUCCESS,
            detail = if (action == KnowledgeSaveAction.NEXT) "已入库，现在可继续录下一条并引用为前置" else null
        )
        if(action==KnowledgeSaveAction.RETURN && store.stack().isEmpty()) finish()
        true
    } catch(failure:Exception) { haptics.reject(); error=failure.message ?: "保存失败，输入已保留";retryAction=action; false }
    fun back() {
        checkpoint[0]?.invoke()
        val draft=store.stack().lastOrNull()?.let(store::read) ?: return onDismiss()
        if(draft.blank() && draft.baseRevision==null && store.children(draft.id).isEmpty()) {
            if(store.discardBranch(draft.id)){if(store.stack().isEmpty())finish() else refresh()}else error="退出失败，请重试"
            return
        }
        if(store.children(draft.id).any {it.id !in draft.prerequisiteIds}) {error="还有未完成的前置知识点，请先完善或移除";discardConfirm=true;return}
        if(!save(KnowledgeSaveAction.RETURN))discardConfirm=true
    }
    fun exitRecording() {
        exitingToTab=true
        while(store.stack().isNotEmpty()) {
            val before=store.stack().size;back()
            if(discardConfirm || store.stack().size>=before)return
        }
    }
    SideEffect {exitAll[0]=::exitRecording;registerExit?.invoke(exitToken,::exitRecording)}
    DisposableEffect(exitToken){onDispose {registerExit?.invoke(exitToken,null)}}
    SideEffect { onBackRequest?.invoke { back() } }
    BackHandler { if(selectingExisting!=null) selectingExisting=null else back() }
    if(current==null || boundaryId !in history) { LaunchedEffect(Unit) { onDismiss() }; return }
    val draft=current
    LaunchedEffect(draft.id,repo.knowledge.toList()) {if(draft.baseRevision!=null && repo.knowledge.firstOrNull {it.id==draft.id}?.revision!=draft.baseRevision)error="此知识已在其他位置修改或合并，输入已保留，请处理冲突"}
    fun liveExamplesFor(id: String?): List<QuestionRef> =
        id?.let { repo.resolveKnowledgeId(it) }
            ?.let { resolved -> repo.knowledgeReferences(resolved).filter { repo.isExampleBank(it.bankId) } }
            .orEmpty()
    fun recordExample() {
        checkpoint[0]?.invoke()
        if (!save(KnowledgeSaveAction.STAY)) return
        val savedId = repo.resolveKnowledgeId(draft.id) ?: return
        if (repo.knowledge.none { it.id == savedId }) { error = "知识点保存后方可录入例题"; return }
        exampleBeforeCount = liveExamplesFor(savedId).size
        exampleKnowledgeId = savedId
    }
    val latestCheckpoint by rememberUpdatedState { checkpoint[0]?.invoke() }
    val lifecycle=LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP) latestCheckpoint() }
        lifecycle.lifecycle.addObserver(observer); onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    if(discardConfirm) ComfortAlertDialog(onDismissRequest={discardConfirm=false;exitingToTab=false;cancelExit?.invoke()},title={Text("当前知识尚未保存") },
        text={Text(error.ifBlank {"当前内容不符合保存要求。"}+"\n继续完善后可保存；放弃退出将丢弃本次未保存内容，已保存的知识和前置知识继续保留。") },
        confirmButton={AppDestructiveButton(onClick={
            if(store.discardBranch(draft.id)) { discardConfirm=false;if(store.stack().isEmpty()) finish() else {refresh();if(exitingToTab)exitAll[0]?.invoke()} }
            else error="放弃失败，请重试"
        }){Text("放弃并退出")}},dismissButton={AppTextButton(onClick={discardConfirm=false;exitingToTab=false;cancelExit?.invoke()}){Text("继续完善")}})
    val mergeTarget=ActiveKnowledgeMerge(draft.id,draft.title,draft.libraryId,{sources,versions->repo.mergeIntoKnowledgeDraft(draft.id,sources,versions);refresh()})
    if(merging) MergeKnowledgeChooser(repo,mergeTarget,{merging=false})
    if(browsingLibrary) CompositionLocalProvider(LocalKnowledgeMergeTarget provides mergeTarget) { KnowledgeBrowser(repo,null,{browsingLibrary=false;refresh()},initialLibraryId=draft.libraryId,initialSectionId=draft.sectionId,allLibraries=true,allowRecording=false) }
    exampleImage?.let { path -> FullImageDialog(path) { exampleImage = null } }
    exampleKnowledgeId?.let { id ->
        ExampleQuestionEditor(
            repo = repo,
            knowledgeId = id,
            onDismiss = {
                exampleKnowledgeId = null
                val afterCount = liveExamplesFor(id).size
                val added = afterCount - exampleBeforeCount
                if (added > 0) {
                    haptics.confirm()
                    feedback = FeedbackMessage(
                        text = if (added == 1) "已录入 1 道例题" else "已录入 $added 道例题",
                        tone = FeedbackTone.SUCCESS,
                        detail = "当前共 $afterCount 道例题 · 已同步更新到本知识点"
                    )
                }
            }
        )
    }
    managingExample?.let { (kid, exRef) ->
        val title = repo.knowledge.firstOrNull { it.id == kid }?.title ?: draft.title
        ExampleManageSheet(
            repo = repo,
            knowledgeTitle = title,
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
                        val remaining = liveExamplesFor(kid).size
                        feedback = FeedbackMessage(
                            text = "已移除例题副本",
                            tone = FeedbackTone.INFO,
                            detail = if (remaining > 0) "当前还剩 $remaining 道例题" else "本知识点暂未录入例题"
                        )
                    }
                    .onFailure {
                        haptics.reject()
                        error = it.message ?: "移除例题副本失败"
                    }
            },
            onDismiss = { managingExample = null },
            onImage = { exampleImage = it }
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
    val selecting=selectingExisting
    if(selecting!=null) {
        val parent=store.read(selecting) ?: return
        val ancestors=history.toSet()
        val excluded=repo.knowledge.filter { e -> e.id in ancestors || !KnowledgePrerequisites.canLink(repo.knowledge,parent.id,parent.libraryId,parent.prerequisiteIds,e.id) }.map { it.id }.toSet()
        states.SaveableStateProvider("existing:$selecting") {
            KnowledgeDirectory(repo, initialLibraryId=parent.libraryId, subjectId=repo.knowledgeLibraries.firstOrNull { it.id==parent.libraryId }?.subjectId,
                onDismiss={selectingExisting=null},onAdd={ entries ->
                    val ids=(parent.prerequisiteIds+entries.map { it.id }).distinct()
                    if (ids.all { KnowledgePrerequisites.canLink(repo.knowledge,parent.id,parent.libraryId,ids,it) }) {
                        val addedCount = ids.size - parent.prerequisiteIds.size
                        update(parent.copy(prerequisiteIds=ids)); selectingExisting=null
                        if (addedCount > 0) {
                            haptics.confirm()
                            feedback = FeedbackMessage(
                                text = if (addedCount == 1) "已关联「${entries.last().title}」" else "已关联 $addedCount 条前置",
                                tone = FeedbackTone.INFO
                            )
                        }
                    } else {
                        haptics.reject()
                        error = "所选知识点会形成循环依赖，无法关联"
                        selectingExisting = null
                    }
                },selectedIds=parent.prerequisiteIds.toSet(),excludedKnowledgeIds=excluded,allowRecording=false)
        }
        return
    }
    if(draft.sectionId==null || repo.knowledgeSections.none { it.id==draft.sectionId && it.libraryId==draft.libraryId }) {
        val subject=repo.knowledgeLibraries.firstOrNull { it.id==draft.libraryId }?.subjectId
        states.SaveableStateProvider("position:${draft.id}") {
            KnowledgeDirectory(repo,initialLibraryId=draft.libraryId,subjectId=subject,onDismiss={back()},
                onRecordSection={ lib,section -> update(draft.copy(libraryId=lib,sectionId=section)) })
        }
        return
    }
    states.SaveableStateProvider("editor:${draft.id}") {
        var editing by rememberSaveable(draft.id) {mutableStateOf(draft.editorMode || existingKnowledgeId==draft.id && !explicitEditConsumed)}
        SideEffect {if(editing)explicitEditConsumed=true;if(draft.editorMode!=editing){store.read(draft.id)?.let {store.write(it.copy(editorMode=editing))}}}
        val scroll=rememberScrollState(draft.scrollOffset)
        val scope=rememberCoroutineScope()
        var image by rememberSaveable { mutableStateOf<String?>(null) }
        image?.let { FullImageDialog(it) { image=null } }
        fun checkpointView() {
            val live=store.read(draft.id) ?: return
            // Only the active frame may checkpoint; disposed mothers never overwrite their children.
            if(store.activeType()=="KNOWLEDGE" && store.stack().lastOrNull()==draft.id && live.scrollOffset!=scroll.value) store.write(live.copy(scrollOffset=scroll.value),activate=true)
        }
        SideEffect { checkpoint[0]=::checkpointView }
        DisposableEffect(draft.id) { onDispose { checkpointView() } }
        fun openChild(child:KnowledgeEditorDraft) {
            editing=false;store.read(draft.id)?.let {store.write(it.copy(editorMode=false))};checkpointView()
            try { check(store.push(child)) { "输入保存失败" };refresh() } catch(f:Exception) {error=f.message.orEmpty()}
        }
        fun openEntry(id:String) {
            val entry=repo.knowledge.firstOrNull { it.id==id } ?: return
            openChild((store.read(id) ?: KnowledgeEditorDraft.from(entry)).copy(parentKnowledgeId=draft.id))
        }
        Scaffold(containerColor=androidx.compose.ui.graphics.Color.Transparent,topBar={
            AppTopBar(if(draft.parentKnowledgeId!=null) "录入前置知识" else if(draft.baseRevision!=null) (if(editing) "编辑知识" else "查看知识") else "录入知识",onBack={checkpointView();back();if(store.stack().lastOrNull()!=draft.id)editing=false},actions={
                AppBarIconAction(if(editing)Icons.Default.Visibility else Icons.Default.Edit,if(editing)"预览知识点" else "编辑知识点",{editing=!editing;focus.clearFocus();keyboard?.hide()},active=editing)
                AppBarIconAction(KnowledgeIcon,"查看和编辑知识库",{checkpointView();browsingLibrary=true})
                if(existingKnowledgeId==null || draft.id!=boundaryId || draft.baseRevision==null) EditorNextAction("下一个知识点","保存并连续录入",{checkpointView();if(save(KnowledgeSaveAction.NEXT)) scope.launch { scroll.scrollTo(0) }})
                AppBarTextAction("保存",{checkpointView();if(save(KnowledgeSaveAction.STAY)) scope.launch { scroll.scrollTo(0) }},primary=true,icon=Icons.Default.Save)
            })
        }) { padding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                CompositionLocalProvider(LocalEditorViewportHeight provides maxHeight) {
                    PageEntrance(draft.id,transition=PageTransition.FADE) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(AppLayout.page),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Surface(shape=AppButtonStyle.pillShape,color=MaterialTheme.colorScheme.secondaryContainer.copy(alpha=.75f)) {
                                Row(Modifier.padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                                    Icon(KnowledgeIcon,null,Modifier.size(14.dp),tint=MaterialTheme.colorScheme.onSecondaryContainer)
                                    Text(repo.libraryName(draft.libraryId!!),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                            Surface(shape=AppButtonStyle.pillShape,color=MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Text(repo.knowledgeSections.first {it.id==draft.sectionId}.name,Modifier.padding(horizontal=12.dp,vertical=6.dp),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        FeedbackBanner(message = feedback, onDismiss = { feedback = null })
                        val pendingChildren = store.children(draft.id).filter { it.id !in draft.prerequisiteIds }
                        PrerequisiteSectionCard(
                            repo = repo,
                            prerequisiteIds = draft.prerequisiteIds,
                            onOpen = { id -> openEntry(id) },
                            onPickExisting = {
                                if (!editing) editing = true
                                checkpointView()
                                selectingExisting = draft.id
                            },
                            onCreateNew = {
                                if (!editing) editing = true
                                openChild(KnowledgeEditorDraft(libraryId = draft.libraryId, origin = draft.origin, parentKnowledgeId = draft.id))
                            },
                            onRemove = { id ->
                                if (!editing) editing = true
                                update(draft.copy(prerequisiteIds = draft.prerequisiteIds - id))
                            },
                            pendingCount = pendingChildren.size,
                            pendingContent = {
                                pendingChildren.forEach { child ->
                                    PendingPrerequisiteRow(
                                        title = child.title,
                                        onOpen = { openChild(child) },
                                        onRemove = if (editing) ({ if (store.discard(child.id)) refresh() }) else null
                                    )
                                }
                            }
                        )
                        if(editing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            AppTextButton(onClick={checkpointView();merging=true}, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Icon(Icons.Default.MergeType, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("合并旧知识到本条")
                            }
                        }
                        if(editing)KnowledgeTitleEditor(draft.title,{update(draft.copy(title=it))},isError=error.isNotBlank() && draft.title.isBlank())
                        val editorScope=if(draft.baseRevision!=null) "knowledge:${draft.id}" else "knowledge-draft:${draft.id}"
                        if(editing)KnowledgeBlocksEditor(draft.contentBlocks.ifEmpty { listOf(KnowledgeContentBlock("legacy",draft.kind,draft.text,draft.images)) },{ blocks ->
                            update(draft.copy(contentBlocks=blocks,kind=blocks.primaryKind(),text=blocks.markdownText(),images=blocks.allImages()))
                        },{image=it},editorScope,previewIds=draft.previewBlockIds,onPreviewChange={id,value-> update(draft.copy(previewBlockIds=if(value) draft.previewBlockIds+id else draft.previewBlockIds-id))})
                        if(!editing){
                            MarkdownTitle(draft.title.ifBlank {"未命名知识"},style=MaterialTheme.typography.headlineSmall,identity=draft.id)
                            val blocks=draft.contentBlocks.ifEmpty {listOf(KnowledgeContentBlock("legacy",draft.kind,draft.text,draft.images))}
                            if(blocks.all {it.entirelyEmpty()})Text("暂无内容，点击右上角编辑填写",color=MaterialTheme.colorScheme.onSurfaceVariant)
                            else KnowledgeBlocksContent(blocks,{image=it})
                        }
                        val resolvedKnowledgeId = repo.resolveKnowledgeId(draft.id)
                        val recordedExamples = liveExamplesFor(draft.id)
                        KnowledgeExamplesCard(
                            examples = recordedExamples,
                            onRecordExample = ::recordExample,
                            onInspectExample = { ref ->
                                managingExample = (resolvedKnowledgeId ?: draft.id) to ref
                            },
                            onViewExample = { ref ->
                                viewingExample = (resolvedKnowledgeId ?: draft.id) to ref
                            },
                            onImage = { image = it }
                        )
                        if(error.isNotBlank()) {
                            Text(error,color=MaterialTheme.colorScheme.error)
                            if(draft.baseRevision!=null) {
                                AppTextButton(onClick={val target=repo.resolveKnowledgeId(draft.id)?.let {id->repo.knowledge.firstOrNull{it.id==id}};if(target!=null){val replacement=KnowledgeEditorDraft.from(target,draft.parentKnowledgeId);if(store.replaceCurrent(replacement)){if(boundaryId==draft.id)boundaryId=replacement.id;refresh()}}}){Text("重新载入最新知识")}
                                AppTextButton(onClick={val replacement=draft.copy(id=java.util.UUID.randomUUID().toString(),baseRevision=null);if(store.replaceCurrent(replacement)){if(boundaryId==draft.id)boundaryId=replacement.id;refresh()}}){Text("另存为独立知识")}
                            }
                            retryAction?.let { action -> AppOutlinedButton(onClick={checkpointView();save(action)}){Text("重试保存")} }
                            AppTextButton(onClick={checkpointView();back()}){Text("退出录入")}
                        }
                        if(existingKnowledgeId==null || draft.id!=boundaryId || draft.baseRevision==null) AppButton(onClick={checkpointView();save(KnowledgeSaveAction.NEXT)},modifier=Modifier.fillMaxWidth()){Text("录入下一知识点")}
                        
                        Spacer(Modifier.height(16.dp))
                    }
                    }
                }
            }
        }
    }
}
