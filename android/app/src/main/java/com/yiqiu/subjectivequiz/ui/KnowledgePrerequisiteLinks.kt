package com.yiqiu.subjectivequiz.ui
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.state.QuizRepository
@Composable
internal fun KnowledgePrerequisiteLinks(repo:QuizRepository,knowledgeId:String?,onOpen:(String)->Unit) {
    val entry=repo.knowledge.firstOrNull { it.id==knowledgeId } ?: return
    if(entry.prerequisiteIds.isEmpty()) return
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text("前置知识点（${entry.prerequisiteIds.size}）",style=MaterialTheme.typography.titleMedium)
        entry.prerequisiteIds.forEach { id -> repo.knowledge.firstOrNull { it.id==id }?.let { child ->
            AppTextButton(onClick={onOpen(id)},modifier=Modifier.fillMaxWidth()) { MarkdownTitle(child.title,onClick={onOpen(id)},compact=true,identity=child.id) }
        } }
    }
}
