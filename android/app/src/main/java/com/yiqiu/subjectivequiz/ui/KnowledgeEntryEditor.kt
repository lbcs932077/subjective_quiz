@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yiqiu.subjectivequiz.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.model.KnowledgeEntry

@Composable
internal fun KnowledgeEditorHost(repo: QuizRepository, libraryId: String? = null, sectionId: String? = null,
    origin: String = "HOME", onDismiss: () -> Unit, onSaved: (KnowledgeEntry) -> Unit = {}, parentChapterId: String? = null,
    choosePositionFirst: Boolean = false, inline: Boolean = false, existingKnowledgeId: String? = null, onBackRequestForDetail: ((()->Unit)->Unit)? = null, initialDraftId:String? = null) {
    val back = remember { arrayOfNulls<() -> Unit>(1) }
    val content: @Composable () -> Unit = { KnowledgeWorkflow(repo, libraryId, sectionId, origin, existingKnowledgeId, onDismiss, onSaved, { back[0]=it;onBackRequestForDetail?.invoke(it) },initialDraftId) }
    if(inline) content() else Dialog(onDismissRequest={ back[0]?.invoke() ?: onDismiss() },properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        SheetWindowEffect(MaterialTheme.colorScheme.background,fillWindow=true)
        GlassScene(Modifier.fillMaxSize(),background=repo.profileBackground) { content() }
    }
}
@Composable
internal fun KnowledgeEntryEditor(repo:QuizRepository,libraryId:String?,sectionId:String?,origin:String,onBack:()->Unit,onSaved:(KnowledgeEntry)->Unit,
    onBackRequest:((()->Unit)->Unit)?=null,parentChapterId:String?=null) = KnowledgeWorkflow(repo,libraryId,sectionId,origin,null,onBack,onSaved,onBackRequest)
@Composable
internal fun KnowledgeChapterPicker(repo:QuizRepository,libraryId:String?,selected:String?,onSelect:(String?)->Unit,onDismiss:()->Unit) =
    KnowledgePlacementPicker(repo,libraryId,selected,{_,section->onSelect(section)},onDismiss)
