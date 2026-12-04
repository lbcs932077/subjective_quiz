@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun KnowledgePlacementPicker(repo: QuizRepository, initialLibraryId: String? = null, initialSectionId: String? = null,
    onSelect: (String, String) -> Unit, onDismiss: () -> Unit, allowedSubjectIds: Set<String>? = null,
    allowedChapterId: String? = null, title: String = "知识点保存位置", confirmLabel: String = "使用此位置", fullPage: Boolean = false) {
    var libraryId by rememberSaveable { mutableStateOf(repo.subjectChapters.firstOrNull { it.id == allowedChapterId }?.libraryId ?: initialLibraryId) }
    var chapterId by rememberSaveable { mutableStateOf(allowedChapterId ?: repo.knowledgeSections.firstOrNull { it.id == initialSectionId }?.chapterId) }
    var sectionId by rememberSaveable { mutableStateOf(initialSectionId) }
    var creatingChapter by remember { mutableStateOf(false) }
    var creatingSection by remember { mutableStateOf(false) }
    if (creatingChapter && libraryId != null) ChapterEditDialog(repo, libraryId!!, onDismiss = { creatingChapter = false })
    if (creatingSection && chapterId != null) SectionEditDialog(repo, chapterId!!, onDismiss = { creatingSection = false })
    BackHandler(enabled = fullPage) { onDismiss() }
    val content: @Composable () -> Unit = {
        val scheme = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().then(if (fullPage) Modifier.fillMaxSize() else Modifier.heightIn(max = 640.dp)).navigationBarsPadding()) {
            Column(Modifier.weight(1f, fill = fullPage).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("选择基础科目、章节和小节", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (repo.basicSubjects.isEmpty()) Text("请返回题库页创建基础科目；当前内容会保留为草稿。", color = scheme.onSurfaceVariant)
                if (allowedChapterId == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repo.knowledgeLibraries.filter { allowedSubjectIds == null || it.subjectId in allowedSubjectIds }.forEach { lib ->
                        FilterChip(libraryId == lib.id, { if (libraryId != lib.id) { chapterId = null; sectionId = null }; libraryId = lib.id }, shape = RoundedCornerShape(14.dp), label = { Text(lib.name) })
                    }
                }
                repo.subjectChapters.filter { it.libraryId == libraryId && (allowedChapterId == null || it.id == allowedChapterId) }.sortedBy { it.order }.forEach { c ->
                    val active = chapterId == c.id
                    Surface(shape = RoundedCornerShape(14.dp), color = if (active) scheme.primaryContainer.copy(alpha = .35f) else Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().clickable { chapterId = c.id; sectionId = null }.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(active, { chapterId = c.id; sectionId = null }); Text(c.name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (libraryId != null && allowedChapterId == null) AppTonalButton(onClick = { creatingChapter = true }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("新建章节")
                }
                val sections = repo.knowledgeSections.filter { it.chapterId == chapterId }.sortedBy { it.order }
                if (sections.isNotEmpty()) {
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .40f))
                    sections.forEach { section ->
                        val active = sectionId == section.id
                        Surface(shape = RoundedCornerShape(14.dp), color = if (active) scheme.primaryContainer.copy(alpha = .45f) else Color.Transparent, modifier = Modifier.fillMaxWidth().padding(start = 12.dp)) {
                            Row(Modifier.fillMaxWidth().clickable { sectionId = section.id }.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(active, { sectionId = section.id }); Text(section.name, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (chapterId != null) AppTonalButton(onClick = { creatingSection = true }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding, modifier = Modifier.padding(start = 12.dp)) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("新建小节")
                }
            }
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .45f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppOutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                AppButton(
                    enabled = repo.knowledgeSections.any { it.id == sectionId && it.libraryId == libraryId && it.chapterId == chapterId },
                    onClick = { onSelect(libraryId!!, sectionId!!) },
                    modifier = Modifier.weight(1f)
                ) { Text(confirmLabel) }
            }
        }
    }
    if (fullPage) Scaffold(containerColor = Color.Transparent, topBar = { AppTopBar("选择录入小节", onDismiss) }) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) { content() }
    } else KnowledgeSheet(onDismissRequest = onDismiss) { content() }

}
