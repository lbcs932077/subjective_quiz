@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

/** The shared amber language for example banks and example questions. */
internal object ExampleStyle {
    val shape = RoundedCornerShape(18.dp)
}

@Composable
internal fun ExampleBadge(modifier: Modifier = Modifier, label: String = "例题") {
    val accent = LocalAppAccents.current.amber
    Surface(
        modifier = modifier.semantics { contentDescription = "例题标识" },
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = .14f),
        border = BorderStroke(.8.dp, accent.copy(alpha = .28f))
    ) {
        Row(Modifier.padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Default.Lightbulb, null, Modifier.size(13.dp), tint = accent)
            Text(label, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** A pinned example-bank card used by the bank browser. */
@Composable
internal fun ExampleBankCard(bank: QuizBank, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAppAccents.current.amber
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier.fillMaxWidth().pressFeedback().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .testTag("example-bank:${bank.id}")
            .semantics { contentDescription = "例题题库" },
        role = CardRole.ACTION,
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = .075f))
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(
                Brush.verticalGradient(listOf(accent, accent.copy(alpha = .45f))),
                RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
            ))
            Row(
                Modifier.weight(1f).heightIn(min = 92.dp).padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(44.dp).background(
                    Brush.linearGradient(listOf(accent.copy(alpha = .22f), scheme.primary.copy(alpha = .06f))),
                    RoundedCornerShape(14.dp)
                ), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoStories, null, Modifier.size(23.dp), tint = accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(bank.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        ExampleBadge()
                    }
                    Text(
                        "${bank.questions.size} 道例题 · 与本节知识点双向关联",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(shape = RoundedCornerShape(13.dp), color = accent.copy(alpha = .14f)) {
                    Icon(Icons.Default.ChevronRight, "进入例题题库", Modifier.padding(7.dp).size(18.dp), tint = accent)
                }
            }
        }
    }
}

/** A compact, first-class example card in the knowledge detail page. */
@Composable
internal fun ExampleQuestionCard(
    repo: QuizRepository,
    ref: QuestionRef,
    onOpen: (() -> Unit)?,
    onImage: (String) -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = "查看题目"
) {
    val accent = LocalAppAccents.current.amber
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier.fillMaxWidth().testTag("example-question:${ref.question.id}"),
        role = CardRole.READING,
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = .055f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExampleBadge()
                Text(
                    "第 ${ref.question.number.ifBlank { "—" }} 题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (!ref.question.isReady()) {
                    Surface(shape = RoundedCornerShape(50), color = scheme.errorContainer) {
                        Text("待补全", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall, color = scheme.onErrorContainer)
                    }
                }
            }
            Text(
                repo.bankPath(ref.bankId).ifBlank { ref.bankName },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            QuestionPreviewView(ref.question.prompt, onImage)
            if (onOpen != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    AppOutlinedButton(
                        onClick = onOpen,
                        shape = ExampleStyle.shape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(actionLabel)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Default.ChevronRight, null, Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

/** A compact row for ordinary questions bound to a knowledge point. */
@Composable
internal fun BoundQuestionRow(
    repo: QuizRepository,
    ref: QuestionRef,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onSetExample: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val clickable = if (onClick != null) {
        Modifier.pressFeedback().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
    } else Modifier
    AppCard(
        modifier.fillMaxWidth().then(clickable).testTag("bound-question:${ref.question.id}"),
        role = CardRole.READING
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(shape = RoundedCornerShape(12.dp), color = scheme.primary.copy(alpha = .09f)) {
                Icon(Icons.Default.AutoStories, null, Modifier.padding(9.dp).size(19.dp), tint = scheme.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${ref.bankName} · 第 ${ref.question.number.ifBlank { "—" }} 题", style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold)
                Text(
                    repo.bankPath(ref.bankId).removeSuffix(" / ${ref.bankName}").ifBlank { repo.bankPath(ref.bankId) },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!ref.question.isReady()) {
                Text("待补全", style = MaterialTheme.typography.labelSmall, color = scheme.error)
            }
            if (onSetExample != null) ExampleActionButton("设为例题", onSetExample, compact = true)
            if (onClick != null) Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant.copy(alpha = .7f))
        }
    }
}

/** The primary knowledge point locked to an example question. */
@Composable
internal fun ExampleBoundKnowledge(entry: KnowledgeEntry, modifier: Modifier = Modifier) {
    val accent = LocalAppAccents.current.amber
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier.fillMaxWidth(),
        role = CardRole.READING,
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = .055f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(34.dp).background(accent.copy(alpha = .15f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AutoStories, null, Modifier.size(18.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExampleBadge()
                    Text("已绑定知识点", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
                MarkdownTitle(entry.title, style = MaterialTheme.typography.titleSmall, compact = true)
            }
        }
    }
}

@Composable
internal fun ExampleActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val accent = LocalAppAccents.current.amber
    AppOutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = ExampleStyle.shape,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = accent,
            disabledContentColor = accent.copy(alpha = .38f)
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = if (enabled) .45f else .18f)),
        contentPadding = if (compact) PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        else PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Icon(Icons.Default.Lightbulb, null, Modifier.size(if (compact) 15.dp else 17.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, maxLines = 1)
    }
}

/** Amber confirmation shared by every "set this question as the knowledge's example" entry. */
@Composable
internal fun ExampleSetDialog(
    questionLabel: String,
    knowledgeTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppAccents.current.amber
    val label = questionLabel.ifBlank { "这道题" }
    ComfortAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lightbulb, null, Modifier.size(26.dp), tint = accent) },
        iconContentColor = accent,
        containerColor = androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.surface, accent, .06f),
        title = { Text("设为知识点例题？") },
        text = { Text("会把「$label」复制到“${knowledgeTitle.ifBlank { "当前知识点" }}”所在小节的例题题库，并关联该知识点。原题仍保留在原题库。") },
        confirmButton = { ExampleActionButton("设为例题", onConfirm) },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
internal fun ExampleRecordingCta(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    title: String = "为这个知识点录一道例题",
    supporting: String = "",
    actionLabel: String = "录入例题"
) {
    val accent = LocalAppAccents.current.amber
    val scheme = MaterialTheme.colorScheme
    AppCard(
        modifier.fillMaxWidth().testTag("example-recording-cta"),
        role = CardRole.ACTION,
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = if (enabled) .07f else .035f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.size(34.dp).background(accent.copy(alpha = .16f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lightbulb, null, Modifier.size(18.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (supporting.isNotBlank()) Text(supporting, style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ExampleActionButton(actionLabel, onClick, enabled = enabled, compact = true)
        }
    }
}
