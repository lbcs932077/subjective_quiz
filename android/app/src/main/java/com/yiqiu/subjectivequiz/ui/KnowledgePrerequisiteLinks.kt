package com.yiqiu.subjectivequiz.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun KnowledgePrerequisiteLinks(
    repo: QuizRepository,
    knowledgeId: String?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    prerequisiteIdsOverride: List<String>? = null
) {
    val ids = prerequisiteIdsOverride ?: repo.knowledge.firstOrNull { it.id == knowledgeId }?.prerequisiteIds.orEmpty()
    if (ids.none { id -> repo.knowledge.any { it.id == id } }) return
    PrerequisiteSectionCard(
        repo = repo,
        prerequisiteIds = ids,
        onOpen = onOpen,
        onPickExisting = null,
        onCreateNew = null,
        modifier = modifier,
        onRemove = null,
        compactHeader = true
    )
}
