@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

/** This configuration and its running session are independent of ordinary practice. */
@Composable
internal fun KnowledgePracticeSetup(repo: QuizRepository, onStart: () -> Unit) {
    var selected by rememberSaveable(stateSaver = BankSelectionSaver) { mutableStateOf(repo.knowledgePracticeSession?.selectedKnowledgeIds ?: emptySet<String>()) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var matchAll by rememberSaveable { mutableStateOf(repo.knowledgePracticeSession?.matchAllKnowledge ?: false) }
    var random by rememberSaveable { mutableStateOf(true) }
    var count by rememberSaveable { mutableStateOf("20") }
    var restart by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val available = repo.knowledgeQuestions(selected, matchAll).size
    val valid = (count.toIntOrNull() ?: 0) > 0
    fun start() {
        runCatching { repo.startKnowledgePractice(selected, matchAll, count.toIntOrNull() ?: 20, random) }
            .onSuccess { if (it) { error = ""; onStart() } else error = "没有可练习的完整题目" }
            .onFailure { error = it.message ?: "练习进度保存失败，请重试" }
    }
    if (browsing) KnowledgeBrowser(repo, null, onDismiss = { browsing = false },
        selectedIds = selected, onAdd = { entries -> selected = selected + entries.map { it.id } }, allLibraries = true)
    if (restart) ComfortAlertDialog(onDismissRequest = { restart = false }, title = { Text("重新开始知识点练习？") },
        text = { Text("当前知识点练习会结束，已确认的题目计入学习打卡。普通练习进度保留。") },
        confirmButton = { AppButton(onClick = { restart = false; start() }) { Text("开始新练习") } },
        dismissButton = { AppTextButton(onClick = { restart = false }) { Text("取消") } })
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
      AppCard(Modifier.fillMaxWidth()) {
       Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KnowledgeAction(onClick = { browsing = true }, label = "搜索并选择知识点", modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            selected.forEach { id -> InputChip(selected = true, onClick = { selected = selected - id }, label = {
                Text(repo.knowledge.firstOrNull { it.id == id }?.title ?: "知识点已删除")
            }, trailingIcon = { Icon(Icons.Default.Close, "移除所选知识点", Modifier.size(18.dp)) }, modifier = Modifier.heightIn(min = 48.dp).pressFeedback()) }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { listOf(false to "匹配任一", true to "匹配全部").forEachIndexed { i, choice ->
            SegmentedButton(selected = matchAll == choice.first, onClick = { matchAll = choice.first }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(choice.second) }
        } }
        StudyCountBadge("匹配 $available 道完整题目")
       }
      }
      AppCard(Modifier.fillMaxWidth()) {
       Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudySectionTitle("刷题方式", Icons.Default.Tune)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) { listOf(true to "随机刷题", false to "顺序刷题").forEachIndexed { i, choice ->
            SegmentedButton(selected = random == choice.first, onClick = { random = choice.first }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(choice.second) }
        } }
        OutlinedTextField(count, { count = it.filter(Char::isDigit).take(6) }, label = { Text("题量") }, singleLine = true, shape = RoundedCornerShape(16.dp), isError = !valid, supportingText = { Text("最多 $available 题") }, modifier = Modifier.fillMaxWidth())
       }
      }
        repo.knowledgePracticeSession?.takeUnless { it.completed }?.let { AppTonalButton(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("继续知识点练习（${it.committed.size}/${it.questions.size}）") } }
        AppButton(enabled = selected.isNotEmpty() && available > 0 && valid, onClick = { if (repo.knowledgePracticeSession?.completed == false) restart = true else start() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("开始练习")
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    }
}
