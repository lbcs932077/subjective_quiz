package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yiqiu.subjectivequiz.state.QuizRepository

/**
 * Records one example question for an already saved knowledge point. The target bank is the
 * section's immutable example bank; the current knowledge is seeded into the question note so
 * the relation is visible from both sides immediately after the atomic save.
 */
@Composable
internal fun ExampleQuestionEditor(
    repo: QuizRepository,
    knowledgeId: String,
    onDismiss: () -> Unit
) {
    val entry = repo.knowledge.firstOrNull { it.id == knowledgeId }
    if (entry == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val sectionId = entry.sectionId
    var bankId by remember(sectionId) { mutableStateOf(repo.exampleBank(sectionId)?.id) }
    var error by remember(sectionId) { mutableStateOf("") }
    LaunchedEffect(sectionId) {
        if (sectionId == null) {
            error = "知识点缺少所属小节，无法创建例题"
            return@LaunchedEffect
        }
        if (bankId == null) {
            runCatching { repo.ensureExampleBank(sectionId).id }
                .onSuccess { bankId = it }
                .onFailure { error = it.message ?: "无法创建例题题库" }
        }
    }
    var image by remember { mutableStateOf<String?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetWindowEffect(MaterialTheme.colorScheme.background, fillWindow = true)
        GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground) {
            val target = bankId
            if (target == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text(error.ifBlank { "正在准备例题题库…" }, style = MaterialTheme.typography.bodySmall)
                    if (error.isNotBlank()) AppTextButton(onClick = onDismiss) { Text("关闭") }
                }
            } else {
                QuestionEditor(
                    repo = repo,
                    bankId = target,
                    existing = null,
                    onBack = onDismiss,
                    onDone = onDismiss,
                    onImage = { image = it },
                    origin = "EXAMPLE:${entry.id}",
                    exampleKnowledgeId = entry.id,
                    protectedKnowledgeIds = setOf(entry.id),
                    draftOrigin = "EXAMPLE:${entry.id}"
                )
            }
            image?.let { path -> FullImageDialog(path) { image = null } }
        }
    }
}
