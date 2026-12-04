package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun KnowledgeSyncDialog(repo: QuizRepository, note: QuestionNote, onChange: (QuestionNote) -> Unit, onDismiss: () -> Unit) {
    val conflict = note.blocks.firstOrNull { it.syncConflict }
    if (conflict == null) { onDismiss(); return }
    val target = conflict.knowledgeId?.let(repo::resolveKnowledgeId)?.let { id -> repo.knowledge.firstOrNull { it.id == id } }
    ComfortAlertDialog(onDismissRequest = onDismiss, title = { Text("处理知识同步冲突") }, text = {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkdownTitle(conflict.title)
            Text(if (target == null) "知识库已删除此项，本题仍有未提交内容。" else "知识库已更新，本题也有未提交修改。")
            Text("本题内容：", style = MaterialTheme.typography.labelLarge)
            if (conflict.kind == NoteBlockKind.MARKDOWN) Text(conflict.text) else Text("${conflict.images.size} 张图片，另存会保留图片。")
            if (target != null) { Text("知识库内容：", style = MaterialTheme.typography.labelLarge); MarkdownTitle(target.title); Text(target.markdown) }
        }
    }, confirmButton = { AppButton(onClick = {
        onChange(note.copy(blocks = note.blocks.mapNotNull { if (it.id == conflict.id) target?.toBlock(it.id) else it }))
    }) { Text(if (target == null) "采用库状态并移除" else "采用知识库版本") } }, dismissButton = {
        Column {
            AppTextButton(onClick = { onChange(note.copy(blocks = note.blocks.map { if (it.id == conflict.id) KnowledgeChanges.independent(it) else it })) }) { Text("保留为独立新知识") }
            AppTextButton(onClick = onDismiss) { Text("取消，保留草稿") }
        }
    })
}
