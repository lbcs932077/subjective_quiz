@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class,androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Job
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONObject

@Composable fun NoteScreen(repo:QuizRepository,ref:QuestionRef,onBack:()->Unit,onImage:(String)->Unit,
    draftNote:QuestionNote?=null,onDraftChange:((QuestionNote)->Unit)?=null,onNewImage:((String)->Unit)?=null,
    initialEditing:Boolean=false,onBackRequest:((()->Unit)->Unit)?=null,lockedKnowledgeIds:Set<String> = emptySet(),
    onSetExample:((String)->Boolean)?=null,
    pendingExampleBlockIds:Set<String> = emptySet(),
    onTogglePendingExample:((String)->Boolean)?=null,
    findCommittedExample:((String)->QuestionRef?)?=null,
    onManageExample:((String,String,QuestionRef)->Unit)?=null,
    exampleReadinessHint:String = "保存题目时自动生成例题") {
    val context=LocalContext.current;val store=remember {NoteDraftStore(context)}
    val prefs=remember {context.getSharedPreferences(StorageNames.PREFS,0)}
    val uiKey="question_knowledge_ui:${ref.question.id}"
    val restored=remember {runCatching {JSONObject(prefs.getString(uiKey,"{}").orEmpty())}.getOrDefault(JSONObject())}
    var note by rememberSaveable(ref.question.id,stateSaver=NoteSaver){mutableStateOf(draftNote ?: store.read(ref.question.id) ?: repo.noteFor(ref.question.id))}
    var selected by rememberSaveable {mutableStateOf(restored.optString("page").ifBlank {note.blocks.firstOrNull()?.id.orEmpty()})}
    var editingIds by rememberSaveable(stateSaver=BankSelectionSaver) {mutableStateOf(restored.optJSONArray("editing")?.let {a->(0 until a.length()).map {a.getString(it)}.toSet()} ?: emptySet<String>())}
    var error by rememberSaveable {mutableStateOf("")}
    var feedback by remember {mutableStateOf<FeedbackMessage?>(null)}
    var choosing by rememberSaveable {mutableStateOf(false)};var merging by rememberSaveable {mutableStateOf(false)}
    var placing by rememberSaveable {mutableStateOf<String?>(null)};var pendingPlaceAction by rememberSaveable {mutableStateOf<String?>(null)}
    var pickingPrereqBlockId by rememberSaveable {mutableStateOf<String?>(null)}
    var creatingPrereqBlockId by rememberSaveable {mutableStateOf<String?>(null)}
    var sorting by rememberSaveable {mutableStateOf(false)}
    var detail by rememberSaveable {mutableStateOf<String?>(null)};var conflict by rememberSaveable {mutableStateOf(false)}
    var exampleBlockId by rememberSaveable {mutableStateOf<String?>(null)}
    var pendingExampleId by rememberSaveable {mutableStateOf<String?>(null)}
    var recordingExampleForKid by rememberSaveable {mutableStateOf<String?>(null)}
    var recordingExampleBeforeCount by rememberSaveable {mutableIntStateOf(0)}
    var localManageExample by remember {mutableStateOf<Triple<String,String,QuestionRef>?>(null)}
    var localViewExample by remember {mutableStateOf<Pair<String,QuestionRef>?>(null)}
    val haptics = LocalAppHaptics.current
    val bank = repo.banks.firstOrNull { it.id == ref.bankId }
    fun resolveLibraryId(b: NoteBlock): String? =
        b.knowledgeId?.let { id -> repo.knowledge.firstOrNull { it.id == id }?.libraryId }
            ?: b.destinationLibraryId
            ?: repo.defaultLibraryForBank(ref.bankId)
    fun resolveSectionId(b: NoteBlock): String? =
        b.knowledgeId?.let { id -> repo.knowledge.firstOrNull { it.id == id }?.sectionId }
            ?: b.destinationSectionId
            ?: bank?.sectionId
    fun hasValidPlacement(b: NoteBlock): Boolean {
        val lib = resolveLibraryId(b) ?: return false
        val sec = resolveSectionId(b) ?: return false
        return repo.knowledgeSections.any { it.id == sec && it.libraryId == lib }
    }
    val pages=rememberPagerState(initialPage=note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0),pageCount={note.blocks.size+1})
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    val motionDisabled=LocalEffects.current.duration(200)==0
    val scope=rememberCoroutineScope();val states=rememberSaveableStateHolder();val view=LocalView.current
    val appendId="append-page"
    val current=note.blocks.firstOrNull {it.id==selected}
    fun checkpoint(value:QuestionNote=note){if(onDraftChange!=null){onDraftChange(value);check(EditorDraftStore(context).flush()){"输入保存失败"}}else store.write(value)
        prefs.edit().putString(uiKey,JSONObject(prefs.getString(uiKey,"{}").orEmpty()).put("page",selected).put("editing",org.json.JSONArray(editingIds.toList())).toString()).apply()}
    fun update(value:QuestionNote){note=value;feedback=null;error="";runCatching{checkpoint(value)}.onFailure {error=it.message.orEmpty()}}
    fun discardIncomplete(value:QuestionNote=note)=value.copy(blocks=value.blocks.filter {it.knowledgeId!=null || repo.isCompleteKnowledgePage(ref,it)})
    var exitConfirm by rememberSaveable {mutableStateOf(false)}
    fun finishNote(){editingIds=emptySet();prefs.edit().putString(uiKey,JSONObject(prefs.getString(uiKey,"{}").orEmpty()).put("editing",org.json.JSONArray()).toString()).apply();store.clear(ref.question.id);onBack()}
    fun back(){runCatching {
        checkpoint();note=repo.saveKnowledgePages(ref,note,strictNewPages=true);checkpoint();finishNote()
    }.onFailure {error=it.message.orEmpty();exitConfirm=true}}
    if(exitConfirm)ComfortAlertDialog(onDismissRequest={exitConfirm=false},title={Text("本题知识尚未保存")},text={Text(error+"\n继续完善后可保存；放弃退出将丢弃本次未保存的知识内容，已保存知识继续保留。")},confirmButton={AppDestructiveButton(onClick={
        val savedQuestion = repo.banks.any { b -> b.questions.any { it.id == ref.question.id } }
        val fallback = if (savedQuestion) repo.noteFor(ref.question.id)
        else note.blocks.mapNotNull { b -> b.knowledgeId?.let(repo::resolveKnowledgeId)?.let { id -> repo.knowledge.firstOrNull { it.id == id }?.toBlock(b.id) } }
            .distinctBy { it.knowledgeId }
            .let { QuestionNote(ref.question.id, it) }
        note = fallback; onDraftChange?.invoke(fallback); finishNote()
    }){Text("放弃并退出")}},dismissButton={AppTextButton(onClick={exitConfirm=false}){Text("继续完善")}})
    SideEffect {onBackRequest?.invoke(::back)};BackHandler {back()}
    LaunchedEffect(repo.knowledge.toList()){val value=repo.reconcileKnowledge(note).note;if(value!=note){note=value;checkpoint(value)}}
    var navigating by remember {mutableStateOf(false)}
    var navigationJob by remember {mutableStateOf<Job?>(null)}
    var navigationVersion by remember {mutableStateOf(0)}
    fun showPage(id:String,animate:Boolean=false,preserveSession:Boolean=false,startEditing:Boolean=false) {
        val target=if(id==appendId || note.blocks.isEmpty())appendId else id.takeIf {key->note.blocks.any {it.id==key}} ?: note.blocks.first().id
        val previous=selected;val version=++navigationVersion
        if(!preserveSession)editingIds=if(startEditing && target!=appendId) setOf(target) else emptySet()
        if(previous!=target){feedback=null;error=""}
        navigationJob?.cancel();navigating=true
        selected=target;if(!preserveSession && !startEditing){focus.clearFocus();keyboard?.hide()}
        navigationJob=scope.launch {
            navigating=true
            try {val index=if(target==appendId)note.blocks.size else note.blocks.indexOfFirst {it.id==target}.coerceAtLeast(0)
                if(animate && !motionDisabled)pages.animateScrollToPage(index) else pages.scrollToPage(index)
                checkpoint()
                if(animate && previous!=target)view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }finally {if(version==navigationVersion)navigating=false}
        }
    }
    fun leaveIncomplete(id:String) { /* Keep input while changing pages; validate when saving or leaving the editor. */ }
    fun add(){
        navigating=true
        val b=NoteBlock(kind=NoteBlockKind.MARKDOWN,destinationLibraryId=repo.defaultLibraryForBank(ref.bankId),destinationSectionId=repo.banks.firstOrNull {it.id==ref.bankId}?.sectionId)
        leaveIncomplete(selected);update(note.copy(blocks=note.blocks+b));showPage(b.id,startEditing=true)
    }
    fun go(index:Int){
        if(index==note.blocks.size){leaveIncomplete(selected);showPage(appendId,true);return}
        val target=note.blocks.getOrNull(index)?.id ?: return
        runCatching{checkpoint();navigating=true;leaveIncomplete(selected);showPage(target,true)}.onFailure {error=it.message.orEmpty()}
    }
    val onSettled by rememberUpdatedState<(Int)->Unit> {index->
        if(!navigating) {
            if(index==note.blocks.size && selected!=appendId){val previous=selected;selected=appendId;leaveIncomplete(previous);view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);showPage(appendId)}
            else note.blocks.getOrNull(index)?.let {b->
                if(b.id!=selected){val previous=selected;selected=b.id;editingIds=emptySet();leaveIncomplete(previous);feedback=null;error="";view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    if(note.blocks.indexOfFirst {it.id==b.id}!=index)showPage(b.id) else {focus.clearFocus();keyboard?.hide();checkpoint()}}
            }
        }
    }
    LaunchedEffect(pages){snapshotFlow {pages.isScrollInProgress to pages.settledPage}.distinctUntilChanged().collect {(moving,index)->if(!moving)onSettled(index)}}
    // PagerState saves fractional offsets. Never resume an interrupted drag/animation at half a page.
    val lifecycle=LocalLifecycleOwner.current
    val restorePage by rememberUpdatedState {navigationJob?.cancel();showPage(selected,preserveSession=true)}
    DisposableEffect(lifecycle){
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE){navigationJob?.cancel();runCatching {checkpoint()}}
            if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)restorePage()
        };lifecycle.lifecycle.addObserver(observer)
        onDispose {lifecycle.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(Unit){showPage(selected,preserveSession=true)}
    fun saveBlock(blockId:String,sources:Set<String> = emptySet(),versions:Map<String,Int> = emptyMap()) {
        val b=note.blocks.firstOrNull {it.id==blockId} ?: return
        if(b.knowledgeId==null && !hasValidPlacement(b)){pendingPlaceAction="SAVE";placing=b.id;return}
        val blocks=b.content()
        require(blocks.none {it.kind==NoteBlockKind.MARKDOWN && MathMarkdown.containsForbiddenImage(it.text)}) {"Markdown 不允许图片语法，请添加图片块"}
        require(blocks.flatMap {it.images}.all {java.io.File(it.localPath).isFile && (it.originalPath==null || java.io.File(it.originalPath).isFile)}) {"图片文件缺失，请重新选择"}
        checkpoint();val entry=repo.saveKnowledgePage(ref,note,b.id,sources,versions)
        val updated=repo.reconcileKnowledge(note.copy(blocks=note.blocks.map {if(it.id==b.id)entry.toBlock(it.id) else it})).note
        note=updated;selected=b.id;editingIds=editingIds-b.id
        focus.clearFocus(force=true);keyboard?.hide()
        checkpoint(updated);error="";haptics.confirm()
        feedback=FeedbackMessage(
            text="已保存「${entry.title}」",
            tone=FeedbackTone.SUCCESS,
            detail="已入库，可在下一条直接选为前置知识"
        )
        scope.launch {pages.scrollToPage(note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0))}
    }
    fun save(sources:Set<String> = emptySet(),versions:Map<String,Int> = emptyMap()) {
        val b=current ?: return
        saveBlock(b.id,sources,versions)
    }
    fun requestPickPrerequisite(blockId:String) {
        val b=note.blocks.firstOrNull {it.id==blockId} ?: return
        val lib=resolveLibraryId(b)?.takeIf {id->repo.knowledgeLibraries.any {it.id==id}}
        if(lib==null){pendingPlaceAction="PICK_PREREQ";placing=blockId;return}
        focus.clearFocus(force=true);keyboard?.hide()
        pickingPrereqBlockId=blockId
    }
    fun requestCreatePrerequisite(blockId:String) {
        val b=note.blocks.firstOrNull {it.id==blockId} ?: return
        val lib=resolveLibraryId(b)?.takeIf {id->repo.knowledgeLibraries.any {it.id==id}}
        if(lib==null){pendingPlaceAction="CREATE_PREREQ";placing=blockId;return}
        focus.clearFocus(force=true);keyboard?.hide()
        creatingPrereqBlockId=blockId
    }
    fun updateBlockPrerequisites(blockId:String,nextIds:List<String>,banner:FeedbackMessage?=null) {
        val deduped=nextIds.distinct()
        val updated=note.copy(blocks=note.blocks.map {if(it.id==blockId)it.copy(prerequisiteIds=deduped) else it})
        editingIds=editingIds+blockId
        update(updated)
        if(banner!=null)feedback=banner
    }
    fun setAsExample(blockId:String) {
        val action=onSetExample ?: return
        runCatching {
            val block=note.blocks.firstOrNull {it.id==blockId} ?: return
            if(block.knowledgeId==null || repo.knowledge.firstOrNull {it.id==block.knowledgeId}?.baseline()?.matches(block)!=true) saveBlock(blockId)
            if(placing!=null){pendingExampleId=blockId;return}
            val savedBlock=note.blocks.firstOrNull {it.id==blockId} ?: return
            val knowledgeId=savedBlock.knowledgeId
            if(knowledgeId==null){error="请先补全并保存本条知识";return}
            if(action(knowledgeId)){
                haptics.confirm()
                feedback=FeedbackMessage(text="已设为例题「${savedBlock.title}」",tone=FeedbackTone.SUCCESS)
                error=""
            } else {
                feedback=FeedbackMessage(text="已是例题「${savedBlock.title}」",tone=FeedbackTone.INFO)
            }
        }.onFailure {haptics.reject();error=it.message ?: "设为例题失败，请重试"}
    }
    localManageExample?.let { (kid, ktitle, exRef) ->
        ExampleManageSheet(
            repo = repo,
            knowledgeTitle = ktitle,
            exampleRef = exRef,
            onOpenExample = { liveRef -> localManageExample = null; localViewExample = kid to liveRef },
            onRemoveExample = { liveRef ->
                runCatching { repo.removeExampleQuestion(liveRef.bankId, liveRef.question.id) }
                    .onSuccess {
                        localManageExample = null
                        haptics.confirm()
                        feedback = FeedbackMessage(text = "已移除「$ktitle」的例题副本", tone = FeedbackTone.INFO, detail = "原题和知识点关联均已保留")
                    }
                    .onFailure {
                        haptics.reject()
                        error = it.message ?: "移除例题副本失败"
                    }
            },
            onDismiss = { localManageExample = null },
            onImage = onImage
        )
    }
    localViewExample?.let { (kid, exRef) ->
        ExampleQuestionViewerDialog(repo = repo, knowledgeId = kid, exampleRef = exRef, onDismiss = { localViewExample = null })
    }
    recordingExampleForKid?.let { kid ->
        ExampleQuestionEditor(
            repo = repo,
            knowledgeId = kid,
            onDismiss = {
                recordingExampleForKid = null
                val afterCount = repo.knowledgeReferences(kid).count { repo.isExampleBank(it.bankId) }
                val added = afterCount - recordingExampleBeforeCount
                if (added > 0) {
                    haptics.confirm()
                    feedback = FeedbackMessage(
                        text = if (added == 1) "已录入 1 道例题" else "已录入 $added 道例题",
                        tone = FeedbackTone.SUCCESS,
                        detail = "当前该知识点共 $afterCount 道例题"
                    )
                }
            }
        )
    }
    exampleBlockId?.let { id ->
        val title=note.blocks.firstOrNull {it.id==id}?.title?.ifBlank {null}
        ExampleSetDialog(questionLabel="当前题目",knowledgeTitle=title ?: "当前知识点",
            onConfirm={exampleBlockId=null;setAsExample(id)},onDismiss={exampleBlockId=null})
    }
    val target=ActiveKnowledgeMerge(current?.knowledgeId ?: current?.let {draftKnowledgeId(note.questionId,it.id)}.orEmpty(),current?.title.orEmpty(),current?.knowledgeId?.let {id->repo.knowledge.firstOrNull {it.id==id}?.libraryId} ?: current?.destinationLibraryId ?: repo.defaultLibraryForBank(ref.bankId),::save)
    if(merging)MergeKnowledgeChooser(repo,target,{merging=false})
    if(conflict)KnowledgeSyncDialog(repo,note,onChange={update(it);if(it.blocks.none {b->b.syncConflict})conflict=false},onDismiss={conflict=false})
    detail?.let {KnowledgeBrowser(repo,null,{detail=null},initialDetailId=it,detailOnly=true,allLibraries=true)}
    if(choosing)CompositionLocalProvider(LocalKnowledgeMergeTarget provides if(current==null)null else target){KnowledgeBrowser(repo,repo.knowledgeScope(ref.bankId),{choosing=false},initialLibraryId=repo.defaultLibraryForBank(ref.bankId),initialSectionId=repo.banks.firstOrNull {it.id==ref.bankId}?.sectionId,selectedIds=note.blocks.mapNotNull {it.knowledgeId}.toSet(),onAdd={entries->val added=entries.filterNot {e->note.blocks.any {it.knowledgeId==e.id}}.map {it.toBlock()};update(note.copy(blocks=note.blocks+added));added.firstOrNull()?.let {showPage(it.id)}})}
    pickingPrereqBlockId?.let { blockId ->
        val b = note.blocks.firstOrNull { it.id == blockId }
        val lib = b?.let(::resolveLibraryId)
        if (b == null || lib == null) {
            pickingPrereqBlockId = null
        } else {
            val targetId = b.knowledgeId ?: draftKnowledgeId(note.questionId, b.id)
            PrerequisitePickerDialog(
                repo = repo,
                libraryId = lib,
                targetKnowledgeId = targetId,
                currentPrerequisiteIds = b.prerequisiteIds,
                initialSectionId = resolveSectionId(b),
                onDismiss = { pickingPrereqBlockId = null },
                onPicked = { picked ->
                    val nextIds = (b.prerequisiteIds + picked.map { it.id }).distinct()
                    if (nextIds.all { KnowledgePrerequisites.canLink(repo.knowledge, targetId, lib, nextIds, it) }) {
                        val addedCount = nextIds.size - b.prerequisiteIds.size
                        pickingPrereqBlockId = null
                        if (addedCount > 0) {
                            haptics.confirm()
                            updateBlockPrerequisites(
                                blockId = blockId,
                                nextIds = nextIds,
                                banner = FeedbackMessage(
                                    text = if (addedCount == 1) "已关联「${picked.last().title}」" else "已关联 $addedCount 条前置",
                                    tone = FeedbackTone.INFO,
                                    detail = "点右上角「保存」写入知识库"
                                )
                            )
                        }
                    } else {
                        haptics.reject()
                        pickingPrereqBlockId = null
                        error = "所选知识点会形成循环依赖，无法关联"
                    }
                }
            )
        }
    }
    creatingPrereqBlockId?.let { blockId ->
        val b = note.blocks.firstOrNull { it.id == blockId }
        val lib = b?.let(::resolveLibraryId)
        if (b == null || lib == null) {
            creatingPrereqBlockId = null
        } else {
            val targetId = b.knowledgeId ?: draftKnowledgeId(note.questionId, b.id)
            ScopedPrerequisiteEditorDialog(
                repo = repo,
                libraryId = lib,
                defaultSectionId = resolveSectionId(b),
                rootKnowledgeId = targetId,
                onDismiss = { creatingPrereqBlockId = null },
                onCreated = { entry ->
                    creatingPrereqBlockId = null
                    updateBlockPrerequisites(
                        blockId = blockId,
                        nextIds = b.prerequisiteIds + entry.id,
                        banner = FeedbackMessage(
                            text = "已保存并关联「${entry.title}」",
                            tone = FeedbackTone.SUCCESS,
                            detail = "已写入知识库，点右上角「保存」提交关联"
                        )
                    )
                },
                onNewImage = onNewImage
            )
        }
    }
    placing?.let { id ->
        val b=note.blocks.firstOrNull {it.id==id}
        KnowledgePlacementPicker(repo,b?.destinationLibraryId ?: repo.defaultLibraryForBank(ref.bankId),b?.destinationSectionId,
            {lib,section->
                var droppedPrereqs = 0
                update(note.copy(blocks=note.blocks.map { item ->
                    if(item.id!=id) item else {
                        val kept = item.prerequisiteIds.filter { pid -> repo.knowledge.any { e -> e.id == pid && e.libraryId == lib } }
                        droppedPrereqs = item.prerequisiteIds.size - kept.size
                        item.copy(destinationLibraryId=lib,destinationSectionId=section,prerequisiteIds=kept)
                    }
                }))
                val action = pendingPlaceAction
                placing=null; pendingPlaceAction=null
                if(droppedPrereqs > 0) feedback = FeedbackMessage(text = "已切换科目，移除了 $droppedPrereqs 条跨科目待关联前置", tone = FeedbackTone.INFO)
                when {
                    pendingExampleId==id -> { pendingExampleId=null; setAsExample(id) }
                    action=="SAVE" -> runCatching { saveBlock(id) }.onFailure { haptics.reject(); error=it.message.orEmpty(); if(note.blocks.any {it.syncConflict})conflict=true }
                    action=="PICK_PREREQ" -> pickingPrereqBlockId=id
                    action=="CREATE_PREREQ" -> creatingPrereqBlockId=id
                }
            },
            {placing=null;pendingPlaceAction=null;pendingExampleId=null},
            allowedSubjectIds=repo.basicIdsForSubject(repo.banks.first {it.id==ref.bankId}.subjectId),
            allowedChapterId=bank?.chapterId)
    }
    if(sorting)BlockOrderSheet(note.blocks.mapIndexed {i,b->OrderItem(b.id,b.title.ifBlank {"知识点 ${i+1}"},b.text,"知识点")},onApply={ids->update(note.copy(blocks=ids.map {id->note.blocks.first {it.id==id}}));scope.launch{pages.scrollToPage(note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0))}},onDismiss={sorting=false},title="调整知识点顺序")
    Scaffold(containerColor=androidx.compose.ui.graphics.Color.Transparent,topBar={AppTopBar("知识 · 第 ${ref.question.number} 题",::back,actions={
        val editingCurrent = current?.id in editingIds
        if(current!=null)AppBarIconAction(if(editingCurrent) Icons.Default.Visibility else Icons.Default.Edit,if(editingCurrent)"预览本知识点" else "编辑本知识点",{current?.let {editingIds=if(it.id in editingIds)editingIds-it.id else editingIds+it.id;checkpoint()}},enabled=current!=null && !pages.isScrollInProgress && current?.knowledgeId?.let { it in lockedKnowledgeIds } != true,active=editingCurrent)
        AppBarTextAction("保存",{runCatching{save()}.onFailure {haptics.reject();error=it.message.orEmpty();if(current?.syncConflict==true)conflict=true}},primary=true,icon=Icons.Default.Save,enabled=current!=null && !pages.isScrollInProgress)
    })},bottomBar={
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=16.dp,vertical=8.dp)
            .liquidGlass(AppButtonStyle.pillShape,MaterialTheme.colorScheme.surface.copy(alpha=.94f),4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                AppTextButton(enabled=pages.currentPage>0,shape=AppButtonStyle.pillShape,onClick={go(pages.currentPage-1)}){Icon(Icons.Default.ChevronLeft,null,Modifier.size(18.dp));Text("上一条")}
                Surface(shape=AppButtonStyle.pillShape,color=MaterialTheme.colorScheme.primaryContainer.copy(alpha=.66f)) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = if(selected==appendId || note.blocks.isEmpty()) "新增页" else "${pages.currentPage+1} / ${note.blocks.size}",
                        label = "知识页码"
                    ) { label ->
                        Text(label,Modifier.padding(horizontal=14.dp,vertical=6.dp),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                AppTextButton(enabled=selected!=appendId && note.blocks.isNotEmpty(),shape=AppButtonStyle.pillShape,onClick={go(pages.currentPage+1)}){Text("下一页");Icon(Icons.Default.ChevronRight,null,Modifier.size(18.dp))}
            }
        }
    }) {pad->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(horizontal=16.dp,vertical=2.dp))
            current?.let { activeBlock ->
                val isNewBlock = activeBlock.knowledgeId == null
                val isDirtyBlock = isNewBlock || repo.knowledge.firstOrNull { it.id == activeBlock.knowledgeId }?.baseline()?.matches(activeBlock) != true
                val otherUnsaved = note.blocks.count { b -> b.id != activeBlock.id && repo.knowledge.firstOrNull { it.id == b.knowledgeId }?.baseline()?.matches(b) != true }
                val chipColor = when {
                    isNewBlock -> MaterialTheme.colorScheme.primary
                    isDirtyBlock -> LocalAppAccents.current.amber
                    else -> LocalAppAccents.current.success
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Surface(shape=AppButtonStyle.pillShape,color=chipColor.copy(alpha=.12f)) {
                        Row(Modifier.padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            Icon(if(isDirtyBlock) Icons.Default.Schedule else Icons.Default.CheckCircle,null,Modifier.size(13.dp),tint=chipColor)
                            Text(
                                when {
                                    isNewBlock -> "未入库 · 点保存直存知识库"
                                    isDirtyBlock -> "本条有未保存修改"
                                    else -> "已保存到知识库"
                                },
                                style=MaterialTheme.typography.labelSmall,
                                color=chipColor
                            )
                        }
                    }
                    if(otherUnsaved > 0) Text("另有 $otherUnsaved 条待保存",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FeedbackBanner(message = feedback, onDismiss = { feedback = null }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if(current?.syncConflict==true)AppDestructiveTextButton(onClick={conflict=true}){Text("共享知识已变化 · 处理冲突")}
            HorizontalPager(state=pages,userScrollEnabled=true,key={note.blocks.getOrNull(it)?.id ?: "new-knowledge"},modifier=Modifier.weight(1f)){index->
                if(index==note.blocks.size){Box(Modifier.fillMaxSize().padding(24.dp),contentAlignment=Alignment.Center){
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.primaryContainer.copy(alpha=.75f)) {
                                Icon(KnowledgeIcon,null,Modifier.padding(14.dp).size(28.dp),tint=MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Text("添加本题知识",style=MaterialTheme.typography.headlineSmall)
                            AppButton(onClick=::add,shape=AppButtonStyle.pillShape,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("创建新知识点")}
                            AppTonalButton(onClick={choosing=true},shape=AppButtonStyle.pillShape,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.LibraryBooks,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("从知识库引用")}
                        }
                    }
                };return@HorizontalPager}
                val b=note.blocks[index]
                states.SaveableStateProvider(b.id){val scroll=rememberScrollState(restored.optJSONObject("scroll")?.optInt(b.id) ?: 0)
                    val lifecycle=LocalLifecycleOwner.current
                    DisposableEffect(scroll,lifecycle){
                        fun flush(){val j=JSONObject(prefs.getString(uiKey,"{}").orEmpty());val offsets=j.optJSONObject("scroll") ?: JSONObject();offsets.put(b.id,scroll.value);prefs.edit().putString(uiKey,j.put("scroll",offsets).toString()).commit()}
                        val observer=androidx.lifecycle.LifecycleEventObserver {_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)flush()};lifecycle.lifecycle.addObserver(observer)
                        onDispose {lifecycle.lifecycle.removeObserver(observer);flush()}
                    }
                    BoxWithConstraints(Modifier.fillMaxSize()){CompositionLocalProvider(LocalEditorViewportHeight provides maxHeight){Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(AppLayout.page),verticalArrangement=Arrangement.spacedBy(12.dp)){
                        var questionVisible by rememberSaveable {mutableStateOf(false)}
                        AppTonalButton(onClick={questionVisible=!questionVisible},shape=AppButtonStyle.compactShape,contentPadding=AppButtonStyle.compactPadding){
                            Icon(if(questionVisible) Icons.Default.ExpandLess else Icons.Default.ExpandMore,null,Modifier.size(18.dp));Spacer(Modifier.width(4.dp));Text(if(questionVisible)"收起题目" else "查看题目 · ${ref.bankName}")
                        }
                        androidx.compose.animation.AnimatedVisibility(visible=questionVisible) {
                            ReadingCard(Modifier.fillMaxWidth()) { Box(Modifier.padding(14.dp)) { QuestionContentView(ref.question.prompt,onImageClick=onImage) } }
                        }
                        val locked = b.knowledgeId?.let { it in lockedKnowledgeIds } == true
                        if(b.id in editingIds){
                            KnowledgeTitleEditor(b.title,{t->update(note.copy(blocks=note.blocks.map {if(it.id==b.id)it.copy(title=t,needsNaming=false)else it}))})
                            if(b.knowledgeId==null)AppTonalButton(onClick={pendingPlaceAction=null;placing=b.id},shape=AppButtonStyle.compactShape,contentPadding=AppButtonStyle.compactPadding){Text(repo.knowledgeSections.firstOrNull {it.id==resolveSectionId(b)}?.name ?: "选择小节")}
                            PrerequisiteSectionCard(
                                repo = repo,
                                prerequisiteIds = b.prerequisiteIds,
                                onOpen = { detail = it },
                                onPickExisting = { requestPickPrerequisite(b.id) },
                                onCreateNew = { requestCreatePrerequisite(b.id) },
                                onRemove = { pid -> updateBlockPrerequisites(b.id, b.prerequisiteIds - pid) }
                            )
                            var previewIds by rememberSaveable(stateSaver=BankSelectionSaver){mutableStateOf(restored.optJSONObject("previews")?.optJSONArray(b.id)?.let {a->(0 until a.length()).map {a.getString(it)}.toSet()} ?: emptySet<String>())}
                            KnowledgeBlocksEditor(b.content(),{value->val new=b.withContent(value);new.images.forEach {onNewImage?.invoke(it.localPath);it.originalPath?.let {p->onNewImage?.invoke(p)}};update(note.copy(blocks=note.blocks.map {if(it.id==b.id)new else it}))},onImage,"note:${b.id}",previewIds=previewIds,onPreviewChange={id,preview->previewIds=if(preview)previewIds+id else previewIds-id;val j=JSONObject(prefs.getString(uiKey,"{}").orEmpty());val modes=j.optJSONObject("previews") ?: JSONObject();modes.put(b.id,org.json.JSONArray(previewIds.toList()));prefs.edit().putString(uiKey,j.put("previews",modes).toString()).commit()})
                            if(b.syncConflict){Text("共享知识已变化，当前输入已保留",color=MaterialTheme.colorScheme.error);AppTextButton(onClick={conflict=true}){Text("处理冲突")};AppTextButton(onClick={val copy=KnowledgeChanges.independent(b);selected=copy.id;editingIds=editingIds-b.id+copy.id;update(note.copy(blocks=note.blocks.map {if(it.id==b.id)copy else it}))}){Text("另存为独立知识")}}
                            AppOutlinedButton(onClick={merging=true}){Text("合并旧知识到本条")}
                        }else {
                            if(locked) ExampleBadge()
                            MarkdownTitle(b.title.ifBlank {"未命名知识"},style=MaterialTheme.typography.headlineSmall,identity=b.id)
                            if(locked) KnowledgePrerequisiteLinks(repo,b.knowledgeId,{detail=it},prerequisiteIdsOverride=b.prerequisiteIds)
                            else PrerequisiteSectionCard(
                                repo = repo,
                                prerequisiteIds = b.prerequisiteIds,
                                onOpen = { detail = it },
                                onPickExisting = { requestPickPrerequisite(b.id) },
                                onCreateNew = { requestCreatePrerequisite(b.id) },
                                onRemove = { pid -> updateBlockPrerequisites(b.id, b.prerequisiteIds - pid) },
                                compactHeader = b.prerequisiteIds.isNotEmpty()
                            )
                            KnowledgeBlocksContent(b.content(),onImage)
                        }
                        val resolvedKid = b.knowledgeId?.let(repo::resolveKnowledgeId)
                        if (resolvedKid != null && repo.knowledge.any { it.id == resolvedKid }) {
                            val displayTitle = b.title.ifBlank { repo.knowledge.firstOrNull { it.id == resolvedKid }?.title ?: "当前知识点" }
                            val knowledgeExamples = repo.knowledgeReferences(resolvedKid).filter { repo.isExampleBank(it.bankId) }
                            BoundKnowledgeExamplesSection(
                                repo = repo,
                                examples = knowledgeExamples,
                                currentQuestionId = ref.question.id,
                                onViewExample = { exRef -> localViewExample = resolvedKid to exRef },
                                onManageExample = { exRef ->
                                    if (onManageExample != null) onManageExample(resolvedKid, displayTitle, exRef)
                                    else localManageExample = Triple(resolvedKid, displayTitle, exRef)
                                },
                                onRecordExample = if (!locked) ({
                                    recordingExampleBeforeCount = knowledgeExamples.size
                                    recordingExampleForKid = resolvedKid
                                }) else null,
                                onImage = onImage
                            )
                        }
                        if(onTogglePendingExample!=null || onSetExample!=null) {
                            val committedRef = b.knowledgeId?.let { kid -> findCommittedExample?.invoke(kid) }
                            val bindingState = when {
                                committedRef != null -> ExampleBindingState.Committed(committedRef)
                                onTogglePendingExample != null && b.id in pendingExampleBlockIds -> ExampleBindingState.Staged
                                else -> ExampleBindingState.None
                            }
                            val displayTitle = b.title.ifBlank { "知识点 ${index + 1}" }
                            val item = ExampleTargetItem(b.id, b.knowledgeId, displayTitle, bindingState)
                            ExampleStatusCard(
                                repo = repo,
                                targets = listOf(item),
                                stagedMode = onTogglePendingExample != null,
                                readinessHint = exampleReadinessHint,
                                singleTargetMode = true,
                                enabled = !pages.isScrollInProgress,
                                onPrimaryClick = {
                                    when (bindingState) {
                                        is ExampleBindingState.Committed -> {
                                            val kid = b.knowledgeId ?: return@ExampleStatusCard
                                            if (onManageExample != null) onManageExample(kid, displayTitle, bindingState.ref)
                                            else localManageExample = Triple(kid, displayTitle, bindingState.ref)
                                        }
                                        ExampleBindingState.Staged, ExampleBindingState.None -> {
                                            if (onTogglePendingExample != null) {
                                                val nowStaged = onTogglePendingExample(b.id)
                                                feedback = if (nowStaged) {
                                                    FeedbackMessage(
                                                        text = "已标记例题「$displayTitle」",
                                                        tone = FeedbackTone.STAGED,
                                                        detail = exampleReadinessHint
                                                    )
                                                } else {
                                                    FeedbackMessage(
                                                        text = "已取消标记「$displayTitle」",
                                                        tone = FeedbackTone.INFO
                                                    )
                                                }
                                            } else {
                                                exampleBlockId = b.id
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            AppTonalButton(onClick={sorting=true},shape=AppButtonStyle.compactShape,contentPadding=AppButtonStyle.compactPadding){Icon(Icons.Default.SwapVert,null,Modifier.size(17.dp));Spacer(Modifier.width(4.dp));Text("调整顺序")}
                            Spacer(Modifier.weight(1f))
                            if(b.knowledgeId?.let { it in lockedKnowledgeIds } == true) Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(50),color=LocalAppAccents.current.amber.copy(alpha=.14f)){
                                Text("例题绑定知识点 · 已锁定",Modifier.padding(horizontal=10.dp,vertical=6.dp),style=MaterialTheme.typography.labelSmall,color=LocalAppAccents.current.amber)
                            } else AppDestructiveTextButton(onClick={update(note.copy(blocks=note.blocks.filterNot {it.id==b.id}));selected=note.blocks.firstOrNull()?.id.orEmpty();if(note.blocks.isNotEmpty())scope.launch{pages.scrollToPage(0)}}){Text(if(b.knowledgeId==null)"移除本条知识" else "解除本题关联")}
                        }
                    }}}
                }
            }
        }
    }
}
