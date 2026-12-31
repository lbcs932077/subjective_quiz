@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import com.yiqiu.subjectivequiz.state.EditorDraftStore
import com.yiqiu.subjectivequiz.state.NoteDraftStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.outlined.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Screen { HOME, PRACTICE, RECORD, KNOWLEDGE, KNOWLEDGE_EDITOR, ME, BANK, EDITOR, SESSION, KNOWLEDGE_SESSION, WRONG, FAVORITES, SETTINGS, DATA, ABOUT, NOTE, KNOWLEDGE_FAVORITES, KNOWLEDGE_REVIEW }

@Composable
fun QuizApp(repository: QuizRepository) {
    val context = LocalContext.current
    val knowledgeDraftStore = remember { com.yiqiu.subjectivequiz.state.KnowledgeDraftStore(context) }
    val activeEditorType = remember { knowledgeDraftStore.activeType() }
    val recoveredKnowledge = remember { knowledgeDraftStore.read()?.takeIf { activeEditorType == "KNOWLEDGE" } }
    var restoringKnowledge by remember { mutableStateOf(recoveredKnowledge != null) }
    var recordingHomeKnowledge by rememberSaveable { mutableStateOf(false) }
    var knowledgeHomeEntry by rememberSaveable { mutableStateOf(false) }
    val recovered = remember {
        EditorDraftStore(context).read()?.takeIf { draft -> (activeEditorType == null || activeEditorType == "QUESTION") && !draft.origin.startsWith("LINKED:") && repository.banks.any { it.id == draft.bankId } }
    }
    val noteDraftStore = remember { NoteDraftStore(context) }
    val recoveredNote = remember { noteDraftStore.active()?.takeIf { active -> (activeEditorType == null || activeEditorType == "NOTE") && repository.banks.any { b -> b.id == active.first && b.questions.any { it.id == active.second } } } }
    var screen by rememberSaveable { mutableStateOf(if (recoveredKnowledge != null) Screen.KNOWLEDGE_EDITOR else if (recovered != null) Screen.EDITOR else if (recoveredNote != null) Screen.NOTE else Screen.HOME) }
    var collectionReturn by rememberSaveable { mutableStateOf(Screen.HOME) }
    var reviewReturn by rememberSaveable { mutableStateOf(Screen.HOME) }
    fun openCollection(target: Screen) { collectionReturn = screen; screen = target }
    var bankId by rememberSaveable { mutableStateOf<String?>(recovered?.bankId ?: recoveredNote?.first) }
    var editing by rememberSaveable(stateSaver = QuestionSaver) {
        mutableStateOf(repository.banks.firstOrNull { it.id == recovered?.bankId }?.questions?.firstOrNull { it.id == recovered?.question?.id })
    }
    var editorReturn by rememberSaveable { mutableStateOf(when {
        recovered?.origin == "SESSION" && repository.practiceSession != null -> Screen.SESSION
        recovered?.origin == "KNOWLEDGE_SESSION" && repository.knowledgePracticeSession != null -> Screen.KNOWLEDGE_SESSION
        else -> Screen.BANK
    }) }
    var fullImage by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
    var autoUpdateChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(repository.updatePreferences.autoCheckEnabled) {
        if (!autoUpdateChecked && repository.updatePreferences.autoCheckEnabled) {
            autoUpdateChecked = true
            delay(1200L)
            val result = com.yiqiu.subjectivequiz.state.AppUpdateManager.checkLatestRelease(
                com.yiqiu.subjectivequiz.BuildConfig.VERSION_NAME
            )
            if (result is UpdateCheckResult.UpdateAvailable) {
                pendingUpdate = result.release
            }
        }
    }
    var noteRef by rememberSaveable(stateSaver = QuestionRefSaver) { mutableStateOf(recoveredNote?.let { active -> repository.banks.first { it.id == active.first }.let { bank -> QuestionRef(bank.id, bank.name, bank.questions.first { it.id == active.second }) } }) }
    var noteReturn by rememberSaveable { mutableStateOf(recoveredNote?.third?.let { runCatching { Screen.valueOf(it) }.getOrNull() } ?: Screen.HOME) }
    fun openNote(ref: QuestionRef) { noteDraftStore.markActive(ref.bankId, ref.question.id, screen.name); noteRef = ref; noteReturn = screen; screen = Screen.NOTE }
    fun closeNote() { noteDraftStore.clearActive(); noteRef = null; screen = noteReturn }
    var replacingBank by rememberSaveable { mutableStateOf<String?>(null) }
    fun startWrong(bank: String, confirmed: Boolean = false) {
        if (!confirmed && repository.practiceSession?.completed == false) replacingBank = bank
        else if (repository.startPractice(setOf(bank), Int.MAX_VALUE, true, SessionSource.WRONG_BOOK)) {
            replacingBank = null; screen = Screen.SESSION
        } else android.widget.Toast.makeText(context, "本题库暂无可练习的错题", android.widget.Toast.LENGTH_SHORT).show()
    }
    replacingBank?.let { bank -> ComfortAlertDialog(onDismissRequest = { replacingBank = null }, title = { Text("开始错题练习？") },
        text = { Text("现有练习会结束，已确认的题目保留打卡。") },
        confirmButton = { AppButton(onClick = { startWrong(bank, true) }) { Text("开始练习") } },
        dismissButton = { AppTextButton(onClick = { replacingBank = null }) { Text("取消") } }) }
    var pendingTab by rememberSaveable {mutableStateOf<Screen?>(null)}
    val recordingExits=remember {linkedMapOf<Any,()->Unit>()}
    val exitScope=rememberCoroutineScope()
    val registerRecordingExit:(Any, (()->Unit)?)->Unit={token,handler->
        if(handler!=null)recordingExits[token]=handler else {
            recordingExits.remove(token)
            if(pendingTab!=null)exitScope.launch {
                if(recordingExits.isEmpty()){pendingTab?.let {screen=it};pendingTab=null}
                else recordingExits.values.lastOrNull()?.invoke()
            }
        }
    }
    val tabs = listOf(Screen.HOME, Screen.RECORD, Screen.KNOWLEDGE, Screen.ME)
    val top = screen in tabs
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val exitGuard = remember { com.yiqiu.subjectivequiz.model.BackExitGuard() }
    val exitToast = remember { android.widget.Toast.makeText(context, "再滑一次退出软件", android.widget.Toast.LENGTH_SHORT) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) { exitGuard.reset(); exitToast.cancel() } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); exitToast.cancel() }
    }
    var previousScreen by rememberSaveable { mutableStateOf(screen) }
    var screenTransition by remember { mutableStateOf(PageTransition.FADE) }
    fun navigate(target: Screen, hint: PageTransition? = null) {
        if (target == screen) return
        val fromTab = tabs.indexOf(screen)
        val toTab = tabs.indexOf(target)
        screenTransition = hint ?: when {
            fromTab >= 0 && toTab >= 0 -> if (toTab > fromTab) PageTransition.TAB_RIGHT else PageTransition.TAB_LEFT
            fromTab >= 0 && toTab < 0 -> PageTransition.PUSH
            fromTab < 0 && toTab >= 0 -> PageTransition.POP
            screen == Screen.BANK && target == Screen.EDITOR -> PageTransition.PUSH
            screen == Screen.EDITOR && target == Screen.BANK -> PageTransition.POP
            screen == Screen.PRACTICE && (target == Screen.SESSION || target == Screen.KNOWLEDGE_SESSION) -> PageTransition.PUSH
            (screen == Screen.SESSION || screen == Screen.KNOWLEDGE_SESSION) && target == Screen.PRACTICE -> PageTransition.POP
            screen == Screen.SETTINGS && (target == Screen.DATA || target == Screen.ABOUT) -> PageTransition.PUSH
            (screen == Screen.DATA || screen == Screen.ABOUT) && target == Screen.SETTINGS -> PageTransition.POP
            target == Screen.NOTE || target == Screen.EDITOR -> PageTransition.PUSH
            screen == Screen.NOTE || screen == Screen.EDITOR -> PageTransition.POP
            else -> PageTransition.RISE
        }
        screen = target
    }
    LaunchedEffect(screen) { if (screen != previousScreen) { exitGuard.reset(); focus.clearFocus(); keyboard?.hide() }; previousScreen = screen }
    BackHandler {
        when (screen) {
            Screen.HOME -> if (exitGuard.onBack(android.os.SystemClock.elapsedRealtime())) {
                exitToast.cancel()
                generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                    .filterIsInstance<android.app.Activity>().firstOrNull()?.finish()
            } else exitToast.show()
            Screen.NOTE -> { screenTransition = PageTransition.POP; closeNote() }
            Screen.KNOWLEDGE_EDITOR -> { recordingHomeKnowledge = false; navigate(Screen.HOME, PageTransition.POP) }
            Screen.EDITOR -> navigate(editorReturn, PageTransition.POP)
            Screen.BANK -> navigate(Screen.RECORD, PageTransition.POP)
            Screen.RECORD -> navigate(Screen.HOME, PageTransition.TAB_LEFT)
            Screen.SESSION, Screen.KNOWLEDGE_SESSION -> navigate(Screen.PRACTICE, PageTransition.POP)
            Screen.DATA, Screen.ABOUT -> navigate(Screen.SETTINGS, PageTransition.POP)
            Screen.SETTINGS -> navigate(Screen.ME, PageTransition.POP)
            Screen.FAVORITES, Screen.KNOWLEDGE_FAVORITES -> navigate(collectionReturn, PageTransition.POP)
            Screen.KNOWLEDGE_REVIEW -> navigate(reviewReturn, PageTransition.POP)
            else -> navigate(Screen.HOME, PageTransition.POP)
        }
    }
    if (fullImage != null) FullImageDialog(fullImage!!) { fullImage = null }
    pendingUpdate?.let { release ->
        AppUpdateDialog(release = release, onDismiss = { pendingUpdate = null })
    }
    val pageState = rememberSaveableStateHolder()
    val markdownRenderer = rememberMarkdownRenderer()
    val density = LocalDensity.current
    val haptics = LocalAppHaptics.current
    val navCollapse = remember { BottomNavCollapseController() }
    val collapseThresholdPx = with(density) { 26.dp.toPx() }
    val releaseThresholdPx = with(density) { 18.dp.toPx() }
    val navScrollConnection = remember(top, collapseThresholdPx, releaseThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (top && source == NestedScrollSource.Drag && consumed.y != 0f) {
                    navCollapse.onVerticalScroll(consumed.y, collapseThresholdPx, releaseThresholdPx)
                }
                return Offset.Zero
            }
        }
    }
    val tabItems = remember {
        listOf(
            Triple(Screen.HOME, Icons.Filled.Home to Icons.Outlined.Home, "首页"),
            Triple(Screen.RECORD, Icons.AutoMirrored.Filled.LibraryBooks to Icons.AutoMirrored.Outlined.LibraryBooks, "题库"),
            Triple(Screen.KNOWLEDGE, Icons.Filled.AutoStories to Icons.Outlined.AutoStories, "知识库"),
            Triple(Screen.ME, Icons.Filled.Person to Icons.Outlined.Person, "我的")
        )
    }
    val selectedTabIndex = tabs.indexOf(screen).coerceAtLeast(0)
    val activeTabIcon = tabItems[selectedTabIndex].second.first
    val bottomClearance = if (top) (if (density.fontScale >= 1.3f) 106.dp else 92.dp) else 0.dp

    CompositionLocalProvider(
        LocalMarkdownRenderer provides markdownRenderer,
        LocalRecordingExit provides registerRecordingExit,
        LocalCancelRecordingExit provides { pendingTab = null },
        LocalBottomBarClearance provides bottomClearance
    ) {
    GlassScene(Modifier.fillMaxSize(), background = repository.profileBackground) {
    val navAnimMs = LocalEffects.current.duration(AppMotion.state)
    Box(Modifier.fillMaxSize().nestedScroll(navScrollConnection)) {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.statusBars
    ) { pad ->
        PageEntrance(screen, Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize(), transition = screenTransition) {
            val page: @Composable () -> Unit = {
            when (screen) {
                Screen.HOME -> HomeScreen(
                    repository,
                    onRecord = {
                        val draft = EditorDraftStore(context).read()?.takeIf { saved -> repository.banks.any { it.id == saved.bankId } }
                        if (draft != null) { bankId = draft.bankId; editing = repository.banks.first { it.id == bankId }.questions.firstOrNull { it.id == draft.question.id }; editorReturn = Screen.HOME; navigate(Screen.EDITOR, PageTransition.PUSH) }
                        else navigate(Screen.RECORD)
                    },
                    onPractice = { navigate(if (repository.practiceSession?.completed == false) Screen.SESSION else Screen.PRACTICE, PageTransition.PUSH) },
                    onWrong = { navigate(Screen.WRONG, PageTransition.PUSH) },
                    onFavorites = { screenTransition = PageTransition.PUSH; openCollection(Screen.FAVORITES) },
                    onKnowledgeFavorites = { screenTransition = PageTransition.PUSH; openCollection(Screen.KNOWLEDGE_FAVORITES) }, onKnowledgeReview = { reviewReturn = screen; navigate(Screen.KNOWLEDGE_REVIEW, PageTransition.PUSH) },
                    onRecordKnowledge = { restoringKnowledge = false; recordingHomeKnowledge = false; pageState.removeState("KNOWLEDGE:HOME");knowledgeHomeEntry=true; navigate(Screen.KNOWLEDGE) }
                )
                Screen.PRACTICE -> PracticeSetup(repository, onStart = { navigate(Screen.SESSION, PageTransition.PUSH) }, onResume = { navigate(Screen.SESSION, PageTransition.PUSH) }, onKnowledgeStart = { navigate(Screen.KNOWLEDGE_SESSION, PageTransition.PUSH) }, onBack = { navigate(Screen.HOME, PageTransition.POP) })
                Screen.KNOWLEDGE_EDITOR -> KnowledgeEditorHost(repository,
                    origin = if (recordingHomeKnowledge) "HOME" else recoveredKnowledge?.origin ?: "HOME",
                    onDismiss = { navigate(if (!recordingHomeKnowledge && recoveredKnowledge?.origin?.startsWith("LIBRARY") == true) Screen.KNOWLEDGE else Screen.HOME, PageTransition.POP); restoringKnowledge = false; recordingHomeKnowledge = false },
                    choosePositionFirst = recordingHomeKnowledge, inline = true)
                Screen.KNOWLEDGE -> KnowledgeDirectory(repository, initialLibraryId = null, onManageSubjects = { navigate(Screen.RECORD) })
                Screen.RECORD -> BankManager(repository, onBack = { navigate(Screen.HOME, PageTransition.TAB_LEFT) },
                    onRecord = { bankId = it; editing = null; editorReturn = Screen.BANK; navigate(Screen.EDITOR, PageTransition.PUSH) },
                    onBank = { bankId = it; navigate(Screen.BANK, PageTransition.PUSH) })
                Screen.ME -> MeScreen(repository, onSettings = { navigate(Screen.SETTINGS, PageTransition.PUSH) }, onFavorites = { screenTransition = PageTransition.PUSH; openCollection(Screen.FAVORITES) }, onKnowledgeFavorites = { screenTransition = PageTransition.PUSH; openCollection(Screen.KNOWLEDGE_FAVORITES) })
                Screen.SETTINGS -> SettingsScreen(repository, onBack = { navigate(Screen.ME, PageTransition.POP) }, onData = { navigate(Screen.DATA, PageTransition.PUSH) }, onAbout = { navigate(Screen.ABOUT, PageTransition.PUSH) })
                Screen.BANK -> BankScreen(repository, bankId, onBack = { navigate(Screen.RECORD, PageTransition.POP) }, onRecord = { editing = null; editorReturn = Screen.BANK; navigate(Screen.EDITOR, PageTransition.PUSH) }, onEdit = { editing = it; editorReturn = Screen.BANK; navigate(Screen.EDITOR, PageTransition.PUSH) }, onImage = { fullImage = it }, onNote = { screenTransition = PageTransition.PUSH; openNote(it) })
                Screen.EDITOR -> QuestionEditor(repository, bankId ?: repository.activeBank?.id, editing, onBack = { navigate(editorReturn, PageTransition.POP) }, onDone = { navigate(editorReturn, PageTransition.POP) }, onImage = { fullImage = it }, origin = editorReturn.name)
                Screen.SESSION -> PracticeScreen(repository, onPause = { navigate(Screen.PRACTICE, PageTransition.POP) }, onClose = { if (repository.closePractice()) navigate(Screen.PRACTICE, PageTransition.POP) else android.widget.Toast.makeText(context, "练习进度保存失败，请重试", android.widget.Toast.LENGTH_SHORT).show() }, onImage = { fullImage = it }, onNote = { screenTransition = PageTransition.PUSH; openNote(it) }, onEdit = { ref -> bankId = ref.bankId; editing = ref.question; editorReturn = Screen.SESSION; navigate(Screen.EDITOR, PageTransition.PUSH) })
                Screen.KNOWLEDGE_SESSION -> PracticeScreen(repository,
                    sessionId = KNOWLEDGE_PRACTICE_SESSION_ID,
                    onPause = { navigate(Screen.PRACTICE, PageTransition.POP) },
                    onClose = { if (repository.closePractice(KNOWLEDGE_PRACTICE_SESSION_ID)) navigate(Screen.PRACTICE, PageTransition.POP) else android.widget.Toast.makeText(context, "练习进度保存失败，请重试", android.widget.Toast.LENGTH_SHORT).show() },
                    onImage = { fullImage = it }, onNote = { screenTransition = PageTransition.PUSH; openNote(it) },
                    onEdit = { ref -> bankId = ref.bankId; editing = ref.question; editorReturn = Screen.KNOWLEDGE_SESSION; navigate(Screen.EDITOR, PageTransition.PUSH) })
                Screen.WRONG -> WrongBookScreen(repository, onBack = { navigate(Screen.HOME, PageTransition.POP) }, onStartBank = { screenTransition = PageTransition.PUSH; startWrong(it) }, onImage = { fullImage = it })
                Screen.FAVORITES -> FavoritesScreen(repository, onBack = { navigate(collectionReturn, PageTransition.POP) }, onImage = { fullImage = it })
                Screen.DATA -> DataScreen(repository, onBack = { navigate(Screen.SETTINGS, PageTransition.POP) })
                Screen.ABOUT -> AboutScreen(onBack = { navigate(Screen.SETTINGS, PageTransition.POP) })
                Screen.KNOWLEDGE_FAVORITES -> KnowledgeFavoritesScreen(repository, { navigate(collectionReturn, PageTransition.POP) }, { reviewReturn = screen; navigate(Screen.KNOWLEDGE_REVIEW, PageTransition.PUSH) }, { fullImage = it })
                Screen.KNOWLEDGE_REVIEW -> KnowledgeReviewScreen(repository, { navigate(reviewReturn, PageTransition.POP) }, { fullImage = it })
                Screen.NOTE -> {
                    val ref = noteRef
                    if (ref == null) LaunchedEffect(Unit) { navigate(noteReturn, PageTransition.POP) }
                    else NoteScreen(repository, ref, onBack = { screenTransition = PageTransition.POP; closeNote() }, onImage = { fullImage = it })
                }
            }
            }
            val pageKey = when (screen) {
                Screen.BANK -> "BANK:$bankId"
                Screen.RECORD -> "RECORD"
                Screen.KNOWLEDGE -> if(knowledgeHomeEntry) "KNOWLEDGE:HOME" else "KNOWLEDGE:TAB"
                Screen.SESSION -> "SESSION:${repository.practiceSession?.startedAt}"
                Screen.KNOWLEDGE_SESSION -> "KNOWLEDGE_SESSION:${repository.knowledgePracticeSession?.activitySessionId}"
                else -> screen.name
            }
            if (screen == Screen.EDITOR || screen == Screen.NOTE || screen == Screen.KNOWLEDGE_EDITOR) page()
            else pageState.SaveableStateProvider(pageKey, content = page)
        }
    }
    AnimatedVisibility(
        visible = top,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(tween(navAnimMs, easing = AppMotion.arrival)) { it / 2 } + fadeIn(tween(navAnimMs)),
        exit = slideOutVertically(tween(LocalEffects.current.duration(AppMotion.exit))) { it / 2 } + fadeOut(tween(LocalEffects.current.duration(AppMotion.exit)))
    ) {
        CollapsibleGlassNavigation(
            collapsed = navCollapse.collapsed,
            selectedIndex = selectedTabIndex,
            activeIcon = activeTabIcon,
            onCollapse = { if (navCollapse.collapse()) haptics.toggle(false) },
            onRelease = { if (navCollapse.release()) haptics.toggle(true) },
            itemCount = tabs.size
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val navLabelSize = minOf(12f, (maxWidth.value / tabs.size - 8f) / (3f * LocalDensity.current.fontScale)).sp
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    tabItems.forEach { (s, icons, label) ->
                        val selected = screen == s
                        val scheme = MaterialTheme.colorScheme
                        val tint by animateColorAsState(
                            if (selected) scheme.primary else scheme.onSurfaceVariant,
                            tween(LocalEffects.current.duration(AppMotion.state)),
                            label = "导航文字颜色"
                        )
                        val emphasis by animateFloatAsState(
                            if (selected) 1f else 0f,
                            if (LocalEffects.current.duration(1) == 0) snap() else AppMotion.bounceSpring,
                            label = "导航图标"
                        )
                        Column(
                            Modifier.weight(1f).fillMaxHeight()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                                .selectable(selected = selected, role = Role.Tab, onClick = {
                                    if (s != screen) haptics.tick()
                                    if (s != screen && recordingExits.isNotEmpty()) {
                                        pendingTab = s
                                        recordingExits.values.last().invoke()
                                    } else {
                                        if (s == Screen.KNOWLEDGE) knowledgeHomeEntry = false
                                        navigate(s)
                                    }
                                })
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                        ) {
                            Icon(
                                if (selected) icons.first else icons.second,
                                null,
                                Modifier.size(22.dp).graphicsLayer {
                                    translationY = -emphasis * 1.6.dp.toPx()
                                    scaleX = 1f + emphasis * .11f
                                    scaleY = scaleX
                                },
                                tint = tint
                            )
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = navLabelSize, lineHeight = 16.sp, letterSpacing = 0.sp),
                                color = tint,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
    }
    }
    }
}

