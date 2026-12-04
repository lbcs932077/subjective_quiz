package com.yiqiu.subjectivequiz.ui
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

internal data class ActiveKnowledgeMerge(val id:String,val title:String,val libraryId:String?,val submit:(Set<String>,Map<String,Int>)->Unit)
internal val LocalKnowledgeMergeTarget=staticCompositionLocalOf<ActiveKnowledgeMerge?>{null}
@Composable internal fun MergeKnowledgeChooser(repo:QuizRepository,target:ActiveKnowledgeMerge,onDismiss:()->Unit) {
    var picked by remember {mutableStateOf<List<KnowledgeEntry>?>(null)};var error by remember {mutableStateOf("")}
    val entries=picked
    if(entries==null) KnowledgeBrowser(repo,repo.knowledgeLibraries.firstOrNull {it.id==target.libraryId}?.subjectId,onDismiss,initialLibraryId=target.libraryId,allLibraries=false,closeOnAdd=false,selectedIds=setOf(target.id),onAdd={picked=it.filterNot {e->e.id==target.id}},allowRecording=false)
    else ComfortAlertDialog(onDismissRequest=onDismiss,title={Text("合并并保存")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("保留：${target.title.ifBlank {"当前知识"}}")
        Text("删除旧知识："+entries.joinToString {it.title})
        Text("迁移 ${entries.flatMap {repo.knowledgeReferences(it.id)}.distinctBy {it.question.id}.size} 道题的关联；正文采用当前编辑内容。")
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
    }},confirmButton={AppButton(enabled=entries.isNotEmpty(),onClick={runCatching {target.submit(entries.map {it.id}.toSet(),entries.associate {it.id to it.revision})}.onSuccess {onDismiss()}.onFailure {error=it.message.orEmpty()}}){Text("合并并保存")}},dismissButton={AppTextButton(onClick=onDismiss){Text("取消")}})
}
