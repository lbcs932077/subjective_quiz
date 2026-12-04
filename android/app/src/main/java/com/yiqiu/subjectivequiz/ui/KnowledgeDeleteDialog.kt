@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun KnowledgeDeleteDialog(repo: QuizRepository, source: KnowledgeEntry, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    var target by rememberSaveable(source.id) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(source.id) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val active=LocalKnowledgeMergeTarget.current
    val refs = repo.knowledgeReferences(source.id)
    val prereqUsers = repo.knowledge.count { source.id in it.prerequisiteIds }
    val candidates = KnowledgeChanges.search(repo.knowledgeInLibrary(source.libraryId, includeInherited = false).filterNot { it.id == source.id }, query)
    val canMerge = target != null && repo.knowledge.any { it.id == target }
    fun remove(merge: Boolean) {
        runCatching { if (merge) repo.mergeKnowledge(source.id, requireNotNull(target)) else repo.deleteKnowledge(source.id) }
            .onSuccess { onDeleted() }.onFailure { error = it.message ?: "操作失败，请重试" }
    }
    ComfortAlertDialog(onDismissRequest = onDismiss, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("删除知识点？")
        MarkdownTitle(source.title, identity = source.id)
        Text("所属库：${repo.knowledgeLibraries.firstOrNull { it.id == source.libraryId }?.name ?: "已失效"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if(active!=null && active.libraryId==source.libraryId && active.id!=source.id) AppTonalButton(onClick={runCatching {active.submit(setOf(source.id),mapOf(source.id to source.revision))}.onSuccess {onDeleted()}.onFailure {error=it.message.orEmpty()}}, modifier = Modifier.fillMaxWidth()){Text("并入正在编辑的知识")}
            val prereqPart = if (prereqUsers > 0) "，并被 $prereqUsers 个知识设为前置" else ""
            Text("关联 ${refs.size} 道题（其中 ${refs.count { repo.isExampleBank(it.bankId) }} 道例题）$prereqPart。彻底删除会解除这些关联并保留原题；也可选择同库另一知识合并转移引用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(query, { query = it }, label = { Text("可选：搜索要合并到的知识") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                items(candidates, key = { it.id }) { entry ->
                    Row(Modifier.fillMaxWidth().clickable { target = if (target == entry.id) null else entry.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(target == entry.id, { target = if (target == entry.id) null else entry.id })
                        Column(Modifier.weight(1f)) { MarkdownTitle(entry.title, onClick = { target = if (target == entry.id) null else entry.id }, identity = entry.id); Text(if (entry.kind == NoteBlockKind.IMAGES) "图片知识" else "Markdown 知识", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (candidates.isEmpty()) item { Text("没有可合并的知识，可直接彻底删除或取消。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        if (canMerge) AppButton(onClick = { remove(true) }) { Text("合并并删除") }
        else AppDestructiveButton(onClick = { remove(false) }) { Text("彻底删除") }
    }, dismissButton = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AppTextButton(onClick = onDismiss) { Text("取消") }
            if (canMerge) AppDestructiveTextButton(onClick = { remove(false) }) { Text("直接彻底删除") }
        }
    })
}
