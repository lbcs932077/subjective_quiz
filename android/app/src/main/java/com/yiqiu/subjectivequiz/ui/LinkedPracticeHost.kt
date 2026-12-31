package com.yiqiu.subjectivequiz.ui

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.state.EditorDraftStore

internal val LocalLinkedPracticeParent = staticCompositionLocalOf<String?> { null }

/** A separate window keeps the originating knowledge sheet and its draft alive. */
@Composable
internal fun LinkedPracticeHost(repo: QuizRepository, sessionId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var page by rememberSaveable(sessionId) { mutableStateOf(if (EditorDraftStore(context).read()?.origin == "LINKED:$sessionId") "editor" else "practice") }
    var image by rememberSaveable { mutableStateOf<String?>(null) }
    val pageStates = rememberSaveableStateHolder()
    var recoveredChild by rememberSaveable(sessionId) {
        mutableStateOf(repo.linkedChildFor(sessionId))
    }
    fun close() {
        if (repo.closePractice(sessionId)) { onDismiss() }
        else Toast.makeText(context, "练习进度保存失败，请重试", Toast.LENGTH_SHORT).show()
    }
    Dialog(onDismissRequest = { if (page == "practice") close() else page = "practice" },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PageWindowEffect(androidx.compose.material3.MaterialTheme.colorScheme.background)
        CompositionLocalProvider(LocalLinkedPracticeParent provides sessionId) {
        GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground) {
            val session = repo.practiceFor(sessionId)
            val ref = session?.questions?.getOrNull(session.index)?.let { repo.liveQuestion(it.bankId, it.question.id) }
            if (ref == null) LaunchedEffect(Unit) { close() }
            else when (page) {
                "knowledge" -> NoteScreen(repo, ref, onBack = { page = "practice" }, onImage = { image = it })
                "editor" -> QuestionEditor(repo, ref.bankId, ref.question, onBack = { page = "practice" },
                    onDone = { page = "practice" }, onImage = { image = it }, origin = "LINKED:$sessionId")
                else -> pageStates.SaveableStateProvider("practice:$sessionId") {
                    PracticeScreen(repo, onClose = { close() }, onPause = { close() }, onImage = { image = it },
                        onNote = { page = "knowledge" }, onEdit = { page = "editor" }, sessionId = sessionId)
                }
            }
            image?.let { FullImageDialog(it) { image = null } }
            recoveredChild?.let { child -> LinkedPracticeHost(repo, child) { recoveredChild = null } }
        }
    }
    }
}
