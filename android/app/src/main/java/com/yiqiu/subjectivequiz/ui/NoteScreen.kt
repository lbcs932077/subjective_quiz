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
    onSetExample:((String)->Boolean)?=null) {
    val context=LocalContext.current;val store=remember {NoteDraftStore(context)}
    val prefs=remember {context.getSharedPreferences(StorageNames.PREFS,0)}
    val uiKey="question_knowledge_ui:${ref.question.id}"
    val restored=remember {runCatching {JSONObject(prefs.getString(uiKey,"{}").orEmpty())}.getOrDefault(JSONObject())}
    var note by rememberSaveable(ref.question.id,stateSaver=NoteSaver){mutableStateOf(draftNote ?: store.read(ref.question.id) ?: repo.noteFor(ref.question.id))}
    var selected by rememberSaveable {mutableStateOf(restored.optString("page").ifBlank {note.blocks.firstOrNull()?.id.orEmpty()})}
    var editingIds by rememberSaveable(stateSaver=BankSelectionSaver) {mutableStateOf(restored.optJSONArray("editing")?.let {a->(0 until a.length()).map {a.getString(it)}.toSet()} ?: emptySet<String>())}
    var error by rememberSaveable {mutableStateOf("")};var status by rememberSaveable {mutableStateOf("")}
    var choosing by rememberSaveable {mutableStateOf(false)};var merging by rememberSaveable {mutableStateOf(false)}
    var placing by rememberSaveable {mutableStateOf<String?>(null)};var sorting by rememberSaveable {mutableStateOf(false)}
    var detail by rememberSaveable {mutableStateOf<String?>(null)};var conflict by rememberSaveable {mutableStateOf(false)}
    var exampleBlockId by rememberSaveable {mutableStateOf<String?>(null)}
    var pendingExampleId by rememberSaveable {mutableStateOf<String?>(null)}
    val pages=rememberPagerState(initialPage=note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0),pageCount={note.blocks.size+1})
    val focus=LocalFocusManager.current;val keyboard=LocalSoftwareKeyboardController.current
    val motionDisabled=LocalEffects.current.duration(200)==0
    val scope=rememberCoroutineScope();val states=rememberSaveableStateHolder();val view=LocalView.current
    val appendId="append-page"
    val current=note.blocks.firstOrNull {it.id==selected}
    fun checkpoint(value:QuestionNote=note){if(onDraftChange!=null){onDraftChange(value);check(EditorDraftStore(context).flush()){"输入保存失败"}}else store.write(value)
        prefs.edit().putString(uiKey,JSONObject(prefs.getString(uiKey,"{}").orEmpty()).put("page",selected).put("editing",org.json.JSONArray(editingIds.toList())).toString()).apply()}
    fun update(value:QuestionNote){note=value;status="";runCatching{checkpoint(value)}.onFailure {error=it.message.orEmpty()}}
    fun discardIncomplete(value:QuestionNote=note)=value.copy(blocks=value.blocks.filter {it.knowledgeId!=null || repo.isCompleteKnowledgePage(ref,it)})
    var exitConfirm by rememberSaveable {mutableStateOf(false)}
    fun finishNote(){editingIds=emptySet();prefs.edit().putString(uiKey,JSONObject(prefs.getString(uiKey,"{}").orEmpty()).put("editing",org.json.JSONArray()).toString()).apply();store.clear(ref.question.id);onBack()}
    fun back(){runCatching {
        checkpoint();note=repo.saveKnowledgePages(ref,note,strictNewPages=true);checkpoint();finishNote()
    }.onFailure {error=it.message.orEmpty();exitConfirm=true}}
    if(exitConfirm)ComfortAlertDialog(onDismissRequest={exitConfirm=false},title={Text("本题知识尚未保存")},text={Text(error+"\n继续完善后可保存；放弃退出将丢弃本次未保存的知识内容，已保存知识继续保留。")},confirmButton={AppDestructiveButton(onClick={val original=repo.noteFor(ref.question.id);note=original;onDraftChange?.invoke(original);finishNote()}){Text("放弃并退出")}},dismissButton={AppTextButton(onClick={exitConfirm=false}){Text("继续完善")}})
    SideEffect {onBackRequest?.invoke(::back)};BackHandler {back()}
    LaunchedEffect(repo.knowledge.toList()){val value=repo.reconcileKnowledge(note).note;if(value!=note){note=value;checkpoint(value)}}
    var navigating by remember {mutableStateOf(false)}
    var navigationJob by remember {mutableStateOf<Job?>(null)}
    var navigationVersion by remember {mutableStateOf(0)}
    fun showPage(id:String,animate:Boolean=false,preserveSession:Boolean=false) {
        val target=if(id==appendId || note.blocks.isEmpty())appendId else id.takeIf {key->note.blocks.any {it.id==key}} ?: note.blocks.first().id
        val previous=selected;val version=++navigationVersion
        if(!preserveSession)editingIds=emptySet()
        navigationJob?.cancel();navigating=true
        selected=target;if(!preserveSession){focus.clearFocus();keyboard?.hide()}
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
        leaveIncomplete(selected);update(note.copy(blocks=note.blocks+b));showPage(b.id)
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
                if(b.id!=selected){val previous=selected;selected=b.id;editingIds=emptySet();leaveIncomplete(previous);status="";view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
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
    fun saveAll() {
        checkpoint();val previous=selected
        val saved=repo.saveKnowledgePages(ref,note,strictNewPages=true)
        note=saved;editingIds=emptySet();selected=if(previous==appendId)appendId else previous.takeIf {id->note.blocks.any {it.id==id}} ?: appendId
        checkpoint();status="已保存本题全部知识";error="";showPage(selected)
    }
    fun saveBlock(blockId:String,sources:Set<String> = emptySet(),versions:Map<String,Int> = emptyMap()) {
        val b=note.blocks.firstOrNull {it.id==blockId} ?: return
        if(b.knowledgeId==null && b.destinationSectionId==null && repo.banks.first {it.id==ref.bankId}.sectionId==null){placing=b.id;return}
        checkpoint();val entry=repo.saveKnowledgePage(ref,note,b.id,sources,versions)
        note=repo.reconcileKnowledge(note.copy(blocks=note.blocks.map {if(it.id==b.id)entry.toBlock(it.id) else it})).note
        selected=b.id;checkpoint();status="已保存";error="";editingIds=editingIds-b.id;checkpoint();scope.launch {pages.scrollToPage(note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0))}
    }
    fun save(sources:Set<String> = emptySet(),versions:Map<String,Int> = emptyMap()) {
        val b=current ?: return
        saveBlock(b.id,sources,versions)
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
            if(action(knowledgeId)){status="已把本题设为例题";error=""} else status=""
        }.onFailure {error=it.message ?: "设为例题失败，请重试"}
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
    placing?.let { id ->
        val b=note.blocks.firstOrNull {it.id==id}
        KnowledgePlacementPicker(repo,b?.destinationLibraryId ?: repo.defaultLibraryForBank(ref.bankId),b?.destinationSectionId,
            {lib,section->
                update(note.copy(blocks=note.blocks.map {if(it.id==id)it.copy(destinationLibraryId=lib,destinationSectionId=section)else it}))
                placing=null
                if(pendingExampleId==id){pendingExampleId=null;setAsExample(id)}
            },
            {placing=null;pendingExampleId=null},
            allowedSubjectIds=repo.basicIdsForSubject(repo.banks.first {it.id==ref.bankId}.subjectId))
    }
    if(sorting)BlockOrderSheet(note.blocks.mapIndexed {i,b->OrderItem(b.id,b.title.ifBlank {"知识点 ${i+1}"},b.text,"知识点")},onApply={ids->update(note.copy(blocks=ids.map {id->note.blocks.first {it.id==id}}));scope.launch{pages.scrollToPage(note.blocks.indexOfFirst {it.id==selected}.coerceAtLeast(0))}},onDismiss={sorting=false},title="调整知识点顺序")
    Scaffold(containerColor=androidx.compose.ui.graphics.Color.Transparent,topBar={AppTopBar("知识 · 第 ${ref.question.number} 题",::back,actions={
        val editingCurrent = current?.id in editingIds
        if(current!=null)AppBarIconAction(if(editingCurrent) Icons.Default.Visibility else Icons.Default.Edit,if(editingCurrent)"预览本知识点" else "编辑本知识点",{current?.let {editingIds=if(it.id in editingIds)editingIds-it.id else editingIds+it.id;checkpoint()}},enabled=current!=null && !pages.isScrollInProgress && current?.knowledgeId?.let { it in lockedKnowledgeIds } != true,active=editingCurrent)
        AppBarTextAction("保存",{runCatching{saveAll()}.onFailure {error=it.message.orEmpty();if(note.blocks.any {it.syncConflict})conflict=true}},primary=true,enabled=note.blocks.isNotEmpty() && !pages.isScrollInProgress)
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
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=16.dp))
            val pendingCurrent=note.blocks.any {b->repo.knowledge.firstOrNull {it.id==b.knowledgeId}?.baseline()?.matches(b)!=true}
            if(pendingCurrent)Text("本题知识尚未保存",modifier=Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
            else if(status.isNotBlank())Text(status,modifier=Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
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
                        if(b.id in editingIds){
                            KnowledgeTitleEditor(b.title,{t->update(note.copy(blocks=note.blocks.map {if(it.id==b.id)it.copy(title=t,needsNaming=false)else it}))})
                            if(b.knowledgeId==null)AppTonalButton(onClick={placing=b.id},shape=AppButtonStyle.compactShape,contentPadding=AppButtonStyle.compactPadding){Text(repo.knowledgeSections.firstOrNull {it.id==b.destinationSectionId}?.name ?: "选择小节")}
                            var previewIds by rememberSaveable(stateSaver=BankSelectionSaver){mutableStateOf(restored.optJSONObject("previews")?.optJSONArray(b.id)?.let {a->(0 until a.length()).map {a.getString(it)}.toSet()} ?: emptySet<String>())}
                            KnowledgeBlocksEditor(b.content(),{value->val new=b.withContent(value);new.images.forEach {onNewImage?.invoke(it.localPath);it.originalPath?.let {p->onNewImage?.invoke(p)}};update(note.copy(blocks=note.blocks.map {if(it.id==b.id)new else it}))},onImage,"note:${b.id}",previewIds=previewIds,onPreviewChange={id,preview->previewIds=if(preview)previewIds+id else previewIds-id;val j=JSONObject(prefs.getString(uiKey,"{}").orEmpty());val modes=j.optJSONObject("previews") ?: JSONObject();modes.put(b.id,org.json.JSONArray(previewIds.toList()));prefs.edit().putString(uiKey,j.put("previews",modes).toString()).commit()})
                            if(b.syncConflict){Text("共享知识已变化，当前输入已保留",color=MaterialTheme.colorScheme.error);AppTextButton(onClick={conflict=true}){Text("处理冲突")};AppTextButton(onClick={val copy=KnowledgeChanges.independent(b);selected=copy.id;editingIds=editingIds-b.id+copy.id;update(note.copy(blocks=note.blocks.map {if(it.id==b.id)copy else it}))}){Text("另存为独立知识")}}
                            AppOutlinedButton(onClick={merging=true}){Text("合并旧知识到本条")}
                        }else {if(b.knowledgeId?.let { it in lockedKnowledgeIds } == true) ExampleBadge();MarkdownTitle(b.title.ifBlank {"未命名知识"},style=MaterialTheme.typography.headlineSmall,identity=b.id);KnowledgePrerequisiteLinks(repo,b.knowledgeId,{detail=it});KnowledgeBlocksContent(b.content(),onImage)}
                        if(onSetExample!=null) ExampleRecordingCta(
                            onClick={exampleBlockId=b.id},
                            title="把本题设为例题",
                            supporting="复制题面与答案，原题仍保留",
                            actionLabel="设为例题",
                            enabled=!pages.isScrollInProgress,
                            modifier=Modifier.padding(top=2.dp)
                        )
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
