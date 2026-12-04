@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*

@Composable
internal fun NameDialog(title: String, value: String, onValue: (String) -> Unit, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ComfortAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, onValue, label = { Text("名称") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) },
        confirmButton = { AppButton(enabled = value.isNotBlank(), onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
internal fun CascadeDeleteDialog(
    impact: DeleteImpact,
    error: String = "",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var acknowledged by remember(impact) { mutableStateOf(!impact.requiresExtraConfirm) }
    val scheme = MaterialTheme.colorScheme
    val bullets = remember(impact) {
        buildList {
            if (impact.chapterCount > 0) add("${impact.chapterCount} 个章节")
            if (impact.sectionCount > 0) add("${impact.sectionCount} 个小节")
            if (impact.regularBankCount > 0) add("${impact.regularBankCount} 个普通题库")
            if (impact.questionCount > 0) {
                val exPart = if (impact.exampleQuestionCount > 0) "（含 ${impact.exampleQuestionCount} 道例题）" else ""
                add("${impact.questionCount} 道题目$exPart")
            } else if (impact.exampleBankCount > 0) {
                add("${impact.exampleBankCount} 个例题题库")
            }
            if (impact.knowledgeCount > 0) add("${impact.knowledgeCount} 个知识点")
            if (impact.draftCount > 0) add("${impact.draftCount} 条未保存草稿")
        }
    }
    ComfortAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteForever, null, tint = scheme.error) },
        title = { Text("彻底删除${impact.targetKindLabel}？") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("将删除${impact.targetKindLabel}「${impact.targetTitle}」，此操作无法恢复。", style = MaterialTheme.typography.bodyMedium)
                if (impact.isCompositeSubject) {
                    Text("仅删除本综合科目及其题库，所包含的基础科目与知识点保持不变。", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                if (bullets.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.errorContainer.copy(alpha = .48f),
                        border = BorderStroke(1.dp, scheme.error.copy(alpha = .24f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("以下内容将一并彻底删除：", style = MaterialTheme.typography.labelLarge, color = scheme.error)
                            bullets.forEach { line ->
                                Text("· $line", style = MaterialTheme.typography.bodySmall, color = scheme.onErrorContainer)
                            }
                            if (impact.deletedCompositeNames.isNotEmpty()) {
                                Text("· 综合科目：${impact.deletedCompositeNames.joinToString("、")}（仅含本基础科目，将一并删除）",
                                    style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            }
                        }
                    }
                }
                if (impact.trimmedCompositeNames.isNotEmpty() || impact.unlinkedQuestionCount > 0 || impact.unlinkedPrerequisiteCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("关联数据将自动同步：", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                            if (impact.trimmedCompositeNames.isNotEmpty()) {
                                Text("· 综合科目「${impact.trimmedCompositeNames.joinToString("、")}」将移除本基础科目", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            if (impact.unlinkedQuestionCount > 0) {
                                Text("· 另有 ${impact.unlinkedQuestionCount} 道其他题目将自动解除对已删知识点的关联", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            if (impact.unlinkedPrerequisiteCount > 0) {
                                Text("· ${impact.unlinkedPrerequisiteCount} 个其他知识点的前置引用将自动移除", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (impact.requiresExtraConfirm) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.errorContainer.copy(alpha = .22f),
                        modifier = Modifier.fillMaxWidth().clickable { acknowledged = !acknowledged }
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = acknowledged, onCheckedChange = { acknowledged = it })
                            Text("我已知晓将彻底删除以上内容且无法恢复", style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = scheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            AppDestructiveButton(enabled = acknowledged, onClick = onConfirm) { Text("彻底删除") }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

