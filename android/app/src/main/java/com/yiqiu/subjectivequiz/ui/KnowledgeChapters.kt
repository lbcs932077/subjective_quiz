@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

/**
 * The knowledge detail view now leads with example questions, then ordinary bound questions.
 * Origins stay available as a compact secondary block so the page has one clear hierarchy.
 */
@Composable
internal fun KnowledgeQuestionSection(
    repo: QuizRepository,
    entry: KnowledgeEntry,
    onOpen: ((QuestionRef) -> Unit)?,
    onImage: (String) -> Unit,
    onRecordExample: () -> Unit,
    onSetExample: ((QuestionRef) -> Unit)? = null,
    onManageExample: ((QuestionRef) -> Unit)? = null,
    onViewExample: ((QuestionRef) -> Unit)? = null
) {
    val refs = repo.knowledgeReferences(entry.id)
    val examples = refs.filter { repo.isExampleBank(it.bankId) }
    val ordinary = refs.filterNot { repo.isExampleBank(it.bankId) }
    var showOrigins by remember(entry.id) { mutableStateOf(false) }
    var showSupplement by remember(entry.id) { mutableStateOf(false) }
    val originRotation by animateFloatAsState(if (showOrigins) 180f else 0f, tween(LocalEffects.current.duration(AppMotion.state)), label = "出处箭头")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("关联题目 (${refs.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface)
            if (refs.isNotEmpty()) ExampleActionButton("录入例题", onRecordExample, compact = true)
        }
        if (examples.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExampleBadge()
                Text("共 ${examples.size} 道例题", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            examples.forEach { ref ->
                key(ref.question.id) {
                    ExampleQuestionCard(
                        repo = repo,
                        ref = ref,
                        onOpen = onViewExample?.let { view -> { view(ref) } },
                        onImage = onImage,
                        actionLabel = "查看例题",
                        onManage = onManageExample?.let { manage -> { manage(ref) } }
                    )
                }
            }
        }
        if (ordinary.isNotEmpty()) {
            Text("其他关联题目", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            ordinary.forEach { ref ->
                val open: (() -> Unit)? = if (ref.question.isReady() && onOpen != null) ({ onOpen(ref) }) else null
                val existingExample = repo.findExampleQuestion(entry.id, ref.question.prompt, ref.question.answer)
                BoundQuestionRow(repo, ref, open,
                    onSetExample = if (ref.question.isReady() && onSetExample != null) ({ onSetExample(ref) }) else null,
                    existingExample = existingExample,
                    onManageExample = onManageExample)
            }
        }
        if (refs.isEmpty()) {
            ExampleRecordingCta(onClick = onRecordExample, title = "还没有关联题目")
        }
        if (entry.origins.isNotEmpty() || entry.originKind == KnowledgeOriginKind.UNKNOWN) {
            HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
            AppTextButton(onClick = { showOrigins = !showOrigins }, modifier = Modifier.heightIn(min = 44.dp)) {
                Text(if (showOrigins) "收起来源" else "知识出处")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).graphicsLayer { rotationZ = originRotation })
            }
            val animDur = LocalEffects.current.duration(AppMotion.state)
            AnimatedVisibility(
                visible = showOrigins,
                enter = expandVertically(tween(animDur, easing = AppMotion.arrival)) + fadeIn(tween(animDur)),
                exit = shrinkVertically(tween(LocalEffects.current.duration(AppMotion.exit))) + fadeOut(tween(LocalEffects.current.duration(AppMotion.exit)))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (entry.origins.isEmpty()) {
                        Text(if (entry.originKind == KnowledgeOriginKind.INDEPENDENT) "独立录入的教材知识"
                            else "旧知识的创作出处未知", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (refs.isNotEmpty()) {
                            if (!showSupplement) AppTextButton(onClick = { showSupplement = true }) { Text("补录来源") }
                            else refs.forEach { ref ->
                                AppTextButton(onClick = { repo.addOrigin(entry.id, ref); showSupplement = false }) {
                                    Text("将 ${ref.bankName} · ${ref.question.number} 记为出处")
                                }
                            }
                        }
                    } else entry.origins.forEach { origin ->
                        val live = repo.liveQuestion(origin.bankId, origin.questionId)
                        val label = "${live?.bankName ?: origin.bankName} · 第 ${live?.question?.number ?: origin.number} 题"
                        val ref = refs.firstOrNull { it.bankId == origin.bankId && it.question.id == origin.questionId }
                        val status = when { live == null -> "（已删除）"; ref == null -> "（已解除关联）"; else -> "" }
                        if (ref != null && onOpen != null) AppTextButton(onClick = { onOpen(ref) }) { Text(label) }
                        else Text(label + status, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
