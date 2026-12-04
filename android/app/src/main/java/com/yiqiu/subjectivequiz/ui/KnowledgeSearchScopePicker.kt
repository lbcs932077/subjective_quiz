package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.SubjectSection
import com.yiqiu.subjectivequiz.model.KnowledgeReviewScope
import com.yiqiu.subjectivequiz.state.QuizRepository

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KnowledgeSearchScopePicker(repo: QuizRepository, sections: List<SubjectSection>, selected: Set<String>,
    currentSection: String?, subjectSections: Set<String>, onApply: (Set<String>) -> Unit, onDismiss: () -> Unit,
    currentChapter: String? = null) {
    var pending by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(selected.intersect(sections.map { it.id }.toSet())) }
    fun toggle(ids: Set<String>) { pending = KnowledgeReviewScope.toggle(pending, ids) }
    fun state(ids: Set<String>) = if (ids.isNotEmpty() && pending.containsAll(ids)) ToggleableState.On else if (ids.any { it in pending }) ToggleableState.Indeterminate else ToggleableState.Off
    KnowledgeSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("选择搜索范围", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sections.any { it.id == currentSection }) FilterChip(pending == setOf(currentSection), { pending = setOf(currentSection!!) }, label = { Text("本小节") })
                val chapterIds = sections.filter { it.chapterId == currentChapter }.map { it.id }.toSet()
                if (chapterIds.isNotEmpty()) FilterChip(pending == chapterIds, { pending = chapterIds }, label = { Text("本章节") })
                FilterChip(pending == subjectSections, { pending = subjectSections }, label = { Text("本科目") })
                FilterChip(pending == sections.map { it.id }.toSet(), { pending = sections.map { it.id }.toSet() }, label = { Text("全部可选知识") })
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                repo.basicSubjects.filter { s -> sections.any { it.basicSubjectId == s.id } }.forEach { subject ->
                    val ids = sections.filter { it.basicSubjectId == subject.id }.map { it.id }.toSet()
                    item(key = "subject:" + subject.id) { Row(Modifier.fillMaxWidth().clickable { toggle(ids) }, verticalAlignment = Alignment.CenterVertically) {
                        TriStateCheckbox(state(ids), { toggle(ids) }); Text(subject.name, style = MaterialTheme.typography.titleMedium)
                    } }
                    repo.subjectChapters.filter { it.basicSubjectId == subject.id }.sortedBy { it.order }.forEach { chapter ->
                        val group = sections.filter { it.chapterId == chapter.id }.sortedBy { it.order }
                        val chapterIds = group.map { it.id }.toSet()
                        item(key = "chapter:" + chapter.id) { Row(Modifier.fillMaxWidth().padding(start = 12.dp).clickable { toggle(chapterIds) }, verticalAlignment = Alignment.CenterVertically) {
                            TriStateCheckbox(state(chapterIds), { toggle(chapterIds) }); Text(chapter.name)
                        } }
                        items(group, key = { "section:" + it.id }) { section -> Row(Modifier.fillMaxWidth().padding(start = 28.dp).clickable { toggle(setOf(section.id)) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(section.id in pending, { toggle(setOf(section.id)) }, Modifier.semantics { contentDescription = "搜索范围小节 ${section.name}" }); Text(section.name)
                        } }
                    }
                }
            }
            Text("已选 ${pending.size} 个小节 · ${repo.knowledge.count { it.sectionId in pending }} 个知识点", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AppTextButton(onClick = onDismiss) { Text("取消") }; AppButton(onClick = { onApply(pending) }) { Text("应用范围") }
            }
        }
    }
}
