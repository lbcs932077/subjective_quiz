@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

/**
 * Direct-read textbook-style example card: always displays BOTH the full prompt (题面) AND
 * reference answer (参考答案) directly inline—never hiding the solution behind a practice gate.
 */
@Composable
internal fun ExampleQuestionCard(
    repo: QuizRepository,
    ref: QuestionRef,
    onOpen: (() -> Unit)?,
    onImage: (String) -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = "查看例题",
    onManage: (() -> Unit)? = null,
    knowledgeTitle: String? = null,
    isCurrentQuestion: Boolean = false
) {
    val accents = LocalAppAccents.current
    val accent = accents.amber
    val success = accents.success
    val scheme = MaterialTheme.colorScheme
    val hasPrompt = ref.question.prompt.isValid()
    val hasAnswer = ref.question.answer.isValid()

    AppCard(
        modifier.fillMaxWidth().testTag("example-question:${ref.question.id}"),
        role = CardRole.READING,
        colors = CardDefaults.cardColors(containerColor = lerp(scheme.surface, accent, .055f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExampleBadge()
                Text(
                    "第 ${ref.question.number.ifBlank { "—" }} 题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (isCurrentQuestion) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = success.copy(alpha = .14f),
                        border = BorderStroke(.7.dp, success.copy(alpha = .38f))
                    ) {
                        Text(
                            "本题",
                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = success,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (!ref.question.isReady()) {
                    Surface(shape = RoundedCornerShape(50), color = scheme.errorContainer) {
                        Text("待补全", Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall, color = scheme.onErrorContainer)
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!knowledgeTitle.isNullOrBlank()) {
                    Surface(
                        shape = AppButtonStyle.pillShape,
                        color = scheme.primaryContainer.copy(alpha = .55f),
                        border = BorderStroke(.65.dp, scheme.primary.copy(alpha = .24f))
                    ) {
                        Row(
                            Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(KnowledgeIcon, null, Modifier.size(12.dp), tint = scheme.primary)
                            Text(
                                knowledgeTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    repo.bankPath(ref.bankId).ifBlank { ref.bankName },
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Direct Prompt (题面)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Default.Description, null, Modifier.size(14.dp), tint = accent)
                    Text("题面", style = MaterialTheme.typography.labelMedium, color = accent, fontWeight = FontWeight.SemiBold)
                }
                if (hasPrompt) {
                    QuestionContentView(ref.question.prompt, onImageClick = onImage, showCopy = false)
                } else {
                    Text("暂无题面内容", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }

            // Direct Reference Answer (参考答案) — always shown directly alongside prompt!
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerLow.copy(alpha = .85f),
                border = BorderStroke(.8.dp, accent.copy(alpha = .24f))
            ) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Default.CheckCircleOutline, null, Modifier.size(15.dp), tint = success)
                        Text("参考答案", style = MaterialTheme.typography.labelMedium, color = success, fontWeight = FontWeight.SemiBold)
                    }
                    if (hasAnswer) {
                        QuestionContentView(ref.question.answer, onImageClick = onImage, showCopy = false)
                    } else {
                        Text("暂无参考答案", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }

            if (onManage != null || onOpen != null) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onManage != null) {
                        AppTextButton(
                            onClick = onManage,
                            shape = ExampleStyle.shape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Tune, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("管理例题")
                        }
                    }
                    if (onOpen != null) {
                        AppOutlinedButton(
                            onClick = onOpen,
                            shape = ExampleStyle.shape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Icon(Icons.Default.Visibility, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(actionLabel)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Displays all example questions (题面 + 参考答案 directly visible) associated with a single
 * bound knowledge point inside NoteScreen ("本题知识").
 */
@Composable
internal fun BoundKnowledgeExamplesSection(
    repo: QuizRepository,
    examples: List<QuestionRef>,
    currentQuestionId: String?,
    onViewExample: (QuestionRef) -> Unit,
    onManageExample: ((QuestionRef) -> Unit)?,
    onRecordExample: (() -> Unit)?,
    onImage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val amber = LocalAppAccents.current.amber
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExampleBadge(label = "本知识点例题 (${examples.size})")
            Spacer(Modifier.weight(1f))
            if (onRecordExample != null) {
                ExampleActionButton("录入例题", onRecordExample, compact = true)
            }
        }
        if (examples.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = amber.copy(alpha = .05f),
                border = BorderStroke(.75.dp, amber.copy(alpha = .22f))
            ) {
                Text(
                    "该知识点暂无关联例题",
                    Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        } else {
            examples.forEach { exRef ->
                key(exRef.question.id) {
                    ExampleQuestionCard(
                        repo = repo,
                        ref = exRef,
                        onOpen = { onViewExample(exRef) },
                        onImage = onImage,
                        actionLabel = "查看例题",
                        onManage = onManageExample?.let { manage -> { manage(exRef) } },
                        isCurrentQuestion = exRef.question.id == currentQuestionId
                    )
                }
            }
        }
    }
}

internal data class BoundKnowledgeExampleEntry(
    val knowledgeId: String,
    val knowledgeTitle: String,
    val exampleRef: QuestionRef
)

/**
 * Displays all example questions (题面 + 参考答案 directly visible) associated with the
 * knowledge points bound to a question inside QuestionEditor (both viewing and editing modes).
 */
@Composable
internal fun QuestionBoundExamplesSection(
    repo: QuizRepository,
    entries: List<BoundKnowledgeExampleEntry>,
    currentQuestionId: String?,
    onViewExample: (String, QuestionRef) -> Unit,
    onManageExample: (String, String, QuestionRef) -> Unit,
    onImage: (String) -> Unit,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = true
) {
    if (entries.isEmpty()) return
    var expanded by remember(entries.size, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val amber = LocalAppAccents.current.amber
    val haptics = LocalAppHaptics.current
    val animDur = LocalEffects.current.duration(AppMotion.state)

    Column(
        modifier
            .fillMaxWidth()
            .then(if (animDur == 0) Modifier else Modifier.animateContentSize(spring(dampingRatio = .80f, stiffness = 540f)))
            .testTag("question-bound-examples-section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) {
                    haptics.tick()
                    expanded = !expanded
                },
            shape = RoundedCornerShape(16.dp),
            color = amber.copy(alpha = .09f),
            border = BorderStroke(.9.dp, amber.copy(alpha = .34f))
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExampleBadge(label = "关联知识例题 (${entries.size})")
                Spacer(Modifier.weight(1f))
                Text(
                    if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall,
                    color = amber
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "收起关联例题" else "展开关联例题",
                    modifier = Modifier.size(19.dp),
                    tint = amber
                )
            }
        }
        if (expanded) {
            entries.forEach { item ->
                key("${item.knowledgeId}:${item.exampleRef.question.id}") {
                    ExampleQuestionCard(
                        repo = repo,
                        ref = item.exampleRef,
                        onOpen = { onViewExample(item.knowledgeId, item.exampleRef) },
                        onImage = onImage,
                        actionLabel = "查看例题",
                        onManage = { onManageExample(item.knowledgeId, item.knowledgeTitle, item.exampleRef) },
                        knowledgeTitle = item.knowledgeTitle,
                        isCurrentQuestion = item.exampleRef.question.id == currentQuestionId
                    )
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
    onSetExample: (() -> Unit)? = null,
    existingExample: QuestionRef? = null,
    onManageExample: ((QuestionRef) -> Unit)? = null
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
            if (existingExample != null && onManageExample != null) {
                ExampleCommittedChip(onClick = { onManageExample(existingExample) }, compact = true)
            } else if (onSetExample != null) {
                ExampleActionButton("设为例题", onSetExample, compact = true)
            }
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

internal fun examplePromptSummary(prompt: QuestionContent): String {
    val textLine = prompt.markdownText()
        .lineSequence()
        .map { line ->
            line.trim()
                .replace(Regex("^#{1,6}\\s+"), "")
                .replace(Regex("^>\\s*"), "")
                .replace(Regex("^[-*+]\\s+"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim()
        }
        .firstOrNull { it.isNotBlank() }
    if (textLine != null) return textLine
    val imageCount = prompt.editBlocks().allImages().size
    return if (imageCount > 0) "图片题面（共 $imageCount 张）" else "例题内容"
}

/**
 * Live state-aware example section for KnowledgeWorkflow (standalone recording & editing).
 * Automatically reflects recorded examples upon returning from ExampleQuestionEditor and allows
 * direct inspection/editing/removal or recording additional examples.
 */
@Composable
internal fun KnowledgeExamplesCard(
    examples: List<QuestionRef>,
    onRecordExample: () -> Unit,
    onInspectExample: (QuestionRef) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onViewExample: ((QuestionRef) -> Unit)? = null,
    onImage: (String) -> Unit = {}
) {
    val accents = LocalAppAccents.current
    val amber = accents.amber
    val success = accents.success
    val scheme = MaterialTheme.colorScheme
    val effects = LocalEffects.current
    val haptics = LocalAppHaptics.current
    val animDur = effects.duration(AppMotion.state)
    val colorSpec = if (animDur == 0) snap<Color>() else tween(animDur)
    val hasExamples = examples.isNotEmpty()
    val modeKey = if (hasExamples) "HAS_EXAMPLES" else "EMPTY"

    val startBg by animateColorAsState(
        if (hasExamples) lerp(amber, success, .55f).copy(alpha = .14f)
        else amber.copy(alpha = if (enabled) .075f else .035f),
        colorSpec, label = "知识例题卡片底色"
    )
    val endBg by animateColorAsState(
        if (hasExamples) lerp(scheme.surfaceContainerLow, success, .05f).copy(alpha = .94f)
        else scheme.surfaceContainerLow.copy(alpha = .86f),
        colorSpec, label = "知识例题卡片尾色"
    )
    val borderColor by animateColorAsState(
        if (hasExamples) success.copy(alpha = .50f) else amber.copy(alpha = if (enabled) .32f else .15f),
        colorSpec, label = "知识例题卡片描边"
    )
    val leadColor by animateColorAsState(
        if (hasExamples) success else amber,
        colorSpec, label = "知识例题卡片主色"
    )
    val iconScale by animateFloatAsState(
        if (hasExamples) 1.06f else 1f,
        if (animDur == 0) snap() else AppMotion.bounceSpring,
        label = "知识例题图标弹性"
    )
    val shape = RoundedCornerShape(22.dp)
    val stripeBrush = Brush.verticalGradient(
        if (hasExamples) listOf(success, amber.copy(alpha = .55f))
        else listOf(amber.copy(alpha = .65f), amber.copy(alpha = .22f))
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (animDur == 0) Modifier else Modifier.animateContentSize(spring(dampingRatio = .78f, stiffness = 540f)))
            .testTag("knowledge-examples-card:$modeKey"),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(if (hasExamples) 1.35.dp else 1.dp, borderColor)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(startBg, endBg)), shape)
                .drawBehind {
                    drawRect(brush = stripeBrush, size = Size(4.dp.toPx(), size.height))
                }
                .padding(start = 16.dp, end = 13.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                        .background(leadColor.copy(alpha = if (hasExamples) .20f else .15f), RoundedCornerShape(12.dp))
                        .border(.75.dp, leadColor.copy(alpha = .32f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = hasExamples,
                        transitionSpec = {
                            if (animDur == 0) fadeIn(snap()) togetherWith fadeOut(snap())
                            else (fadeIn(tween(180)) + scaleIn(initialScale = .78f, animationSpec = AppMotion.bounceSpring)) togetherWith fadeOut(tween(110))
                        },
                        label = "知识例题状态图标"
                    ) { recorded ->
                        Icon(
                            imageVector = if (recorded) Icons.Default.CheckCircle else Icons.Default.Lightbulb,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = leadColor
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (hasExamples) "已录入 ${examples.size} 道例题" else "为这个知识点录一道例题",
                            modifier = Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasExamples) {
                            Surface(
                                modifier = Modifier.align(Alignment.CenterVertically),
                                shape = AppButtonStyle.pillShape,
                                color = success.copy(alpha = .17f),
                                border = BorderStroke(.65.dp, success.copy(alpha = .36f))
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, null, Modifier.size(11.dp), tint = success)
                                    Text(
                                        "已关联",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = success,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        if (hasExamples) "点击下方例题可查看、编辑或移除副本" else "录入后将同步展示在本知识点下",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ExampleActionButton(
                    label = if (hasExamples) "继续录入" else "录入例题",
                    onClick = {
                        haptics.tick()
                        onRecordExample()
                    },
                    enabled = enabled,
                    compact = true
                )
            }
            if (hasExamples) {
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    examples.forEachIndexed { index, ref ->
                        val numLabel = ref.question.number.ifBlank { "${index + 1}" }
                        val summary = examplePromptSummary(ref.question.prompt)
                        val rowShape = RoundedCornerShape(16.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("knowledge-example-item:${ref.question.id}"),
                            shape = rowShape,
                            color = scheme.surface.copy(alpha = .92f),
                            border = BorderStroke(.85.dp, success.copy(alpha = .36f))
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                // Clickable summary header opens management sheet (preserving fast edit/remove flow)
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = enabled, role = Role.Button) {
                                            haptics.tick()
                                            onInspectExample(ref)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = AppButtonStyle.pillShape,
                                        color = amber.copy(alpha = .15f),
                                        border = BorderStroke(.7.dp, amber.copy(alpha = .32f))
                                    ) {
                                        Text(
                                            "例题 $numLabel",
                                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = amber,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        summary,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (onViewExample != null) {
                                        Surface(
                                            modifier = Modifier
                                                .clip(AppButtonStyle.pillShape)
                                                .clickable(enabled = enabled, role = Role.Button) {
                                                    haptics.tick()
                                                    onViewExample(ref)
                                                },
                                            shape = AppButtonStyle.pillShape,
                                            color = scheme.primaryContainer.copy(alpha = .65f)
                                        ) {
                                            Text(
                                                "全屏查看",
                                                Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onPrimaryContainer,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = "查看或管理例题 $numLabel",
                                        modifier = Modifier.size(17.dp),
                                        tint = scheme.onSurfaceVariant
                                    )
                                }
                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .34f))
                                // Direct inline display of BOTH prompt (题面) and reference answer (参考答案)
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("题面", style = MaterialTheme.typography.labelSmall, color = amber, fontWeight = FontWeight.SemiBold)
                                    if (ref.question.prompt.isValid()) {
                                        QuestionContentView(ref.question.prompt, onImageClick = onImage, showCopy = false)
                                    } else {
                                        Text("暂无题面内容", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                    }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = scheme.surfaceContainerLow.copy(alpha = .85f),
                                        border = BorderStroke(.7.dp, amber.copy(alpha = .22f))
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("参考答案", style = MaterialTheme.typography.labelSmall, color = success, fontWeight = FontWeight.SemiBold)
                                            if (ref.question.answer.isValid()) {
                                                QuestionContentView(ref.question.answer, onImageClick = onImage, showCopy = false)
                                            } else {
                                                Text("暂无参考答案", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal sealed interface ExampleBindingState {
    data object None : ExampleBindingState
    data object Staged : ExampleBindingState
    data class Committed(val ref: QuestionRef) : ExampleBindingState
}

internal data class ExampleTargetItem(
    val blockId: String,
    val knowledgeId: String?,
    val title: String,
    val state: ExampleBindingState
)

internal fun exampleReadinessHint(
    promptBlocks: List<KnowledgeContentBlock>,
    answerBlocks: List<KnowledgeContentBlock>
): String {
    val hasPrompt = QuestionContent.Blocks(promptBlocks.filterNot { it.entirelyEmpty() }).isValid()
    val hasAnswer = QuestionContent.Blocks(answerBlocks.filterNot { it.entirelyEmpty() }).isValid()
    return when {
        !hasPrompt && !hasAnswer -> "题面与答案可稍后再填 · 保存题目时自动生成例题"
        !hasPrompt -> "待补全题面 · 保存题目时自动生成例题"
        !hasAnswer -> "待补全参考答案 · 保存题目时自动生成例题"
        else -> "题面与答案已就绪 · 保存题目后同步生成例题"
    }
}

/** Persistent confirmed pill rendered on bound ordinary questions already copied to an example bank. */
@Composable
internal fun ExampleCommittedChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "已是例题",
    compact: Boolean = true
) {
    val success = LocalAppAccents.current.success
    val haptics = LocalAppHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val shape = ExampleStyle.shape
    Surface(
        modifier = modifier
            .buttonMotion(interaction, enabled = true, minHeight = if (compact) 36.dp else 44.dp)
            .clip(shape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button) {
                haptics.tick()
                onClick()
            }
            .testTag("example-committed-chip"),
        shape = shape,
        color = success.copy(alpha = .14f),
        border = BorderStroke(1.dp, success.copy(alpha = .48f))
    ) {
        Row(
            Modifier.padding(horizontal = if (compact) 10.dp else 14.dp, vertical = if (compact) 6.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(if (compact) 15.dp else 17.dp), tint = success)
            Text(label, style = MaterialTheme.typography.labelLarge, color = success, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Tri-state interactive example selector card (None / Staged-until-save / Committed).
 * Communicates live status clearly at a glance and supports incomplete question drafts during editing.
 */
@Composable
internal fun ExampleStatusCard(
    repo: QuizRepository,
    targets: List<ExampleTargetItem>,
    stagedMode: Boolean,
    readinessHint: String = "保存题目时自动生成例题",
    singleTargetMode: Boolean = false,
    enabled: Boolean = true,
    onPrimaryClick: () -> Unit,
    onChipClick: ((ExampleTargetItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accents = LocalAppAccents.current
    val amber = accents.amber
    val success = accents.success
    val scheme = MaterialTheme.colorScheme
    val effects = LocalEffects.current
    val haptics = LocalAppHaptics.current
    val animDur = effects.duration(AppMotion.state)
    val colorSpec = if (animDur == 0) snap<Color>() else tween(animDur)

    val committed = targets.filter { it.state is ExampleBindingState.Committed }
    val staged = targets.filter { it.state is ExampleBindingState.Staged }
    val activeTargets = committed + staged
    val modeKey = when {
        staged.isNotEmpty() -> "STAGED"
        committed.isNotEmpty() -> "COMMITTED"
        else -> "NONE"
    }

    val startBg by animateColorAsState(
        when (modeKey) {
            "STAGED" -> amber.copy(alpha = .18f)
            "COMMITTED" -> lerp(amber, success, .55f).copy(alpha = .14f)
            else -> amber.copy(alpha = if (enabled) .07f else .035f)
        }, colorSpec, label = "例题卡片底色"
    )
    val endBg by animateColorAsState(
        when (modeKey) {
            "STAGED" -> lerp(scheme.surfaceContainerLow, amber, .06f).copy(alpha = .94f)
            "COMMITTED" -> lerp(scheme.surfaceContainerLow, success, .045f).copy(alpha = .94f)
            else -> scheme.surfaceContainerLow.copy(alpha = .86f)
        }, colorSpec, label = "例题卡片尾色"
    )
    val borderColor by animateColorAsState(
        when (modeKey) {
            "STAGED" -> amber.copy(alpha = .66f)
            "COMMITTED" -> success.copy(alpha = .50f)
            else -> amber.copy(alpha = if (enabled) .30f else .15f)
        }, colorSpec, label = "例题卡片描边"
    )
    val leadColor by animateColorAsState(
        if (modeKey == "COMMITTED") success else amber,
        colorSpec, label = "例题卡片主色"
    )
    val iconScale by animateFloatAsState(
        if (modeKey == "NONE") 1f else 1.06f,
        if (animDur == 0) snap() else AppMotion.bounceSpring,
        label = "例题图标弹性"
    )

    val single = if (singleTargetMode || targets.size == 1) targets.firstOrNull() else null
    val headline: String
    val pillLabel: String?
    val pillColor: Color
    val supporting: String
    val actionLabel: String

    when {
        targets.isEmpty() -> {
            headline = "把本题设为例题"
            pillLabel = null
            pillColor = amber
            supporting = if (stagedMode) "先选知识点，无需等题面答案填完" else "从知识库选择要关联的知识点"
            actionLabel = "选择知识点"
        }
        single != null -> when (val s = single.state) {
            ExampleBindingState.None -> {
                headline = "把本题设为例题"
                pillLabel = null
                pillColor = amber
                supporting = if (stagedMode) "随时可先标记，保存题目后自动入库" else "复制题面与答案到该知识点的例题库"
                actionLabel = "设为例题"
            }
            ExampleBindingState.Staged -> {
                headline = "已标记为例题"
                pillLabel = "待保存生成"
                pillColor = amber
                supporting = "$readinessHint · 再点取消"
                actionLabel = "已标记"
            }
            is ExampleBindingState.Committed -> {
                headline = "已设为例题"
                pillLabel = "已收录"
                pillColor = success
                val bankLabel = repo.bankListName(s.ref.bankId).ifBlank { s.ref.bankName }
                supporting = "已收录于「$bankLabel / 例题」· 第 ${s.ref.question.number.ifBlank { "—" }} 题"
                actionLabel = "管理"
            }
        }
        committed.isEmpty() && staged.isEmpty() -> {
            headline = "把本题设为例题"
            pillLabel = null
            pillColor = amber
            supporting = if (stagedMode) "可多选预标记，保存题目后生成" else "选择一个或多个知识点作为例题"
            actionLabel = "选择知识点"
        }
        staged.isNotEmpty() && committed.isEmpty() -> {
            headline = "已标记 ${staged.size} 个知识点"
            pillLabel = "待保存生成"
            pillColor = amber
            supporting = readinessHint
            actionLabel = "管理"
        }
        committed.isNotEmpty() && staged.isEmpty() -> {
            headline = "已设为 ${committed.size} 个知识点例题"
            pillLabel = "已收录"
            pillColor = success
            supporting = "点击标签或管理可查看、编辑或移除副本"
            actionLabel = "管理"
        }
        else -> {
            headline = "例题已设置"
            pillLabel = "${committed.size} 已收录 · ${staged.size} 待生成"
            pillColor = amber
            supporting = readinessHint
            actionLabel = "管理"
        }
    }

    val shape = RoundedCornerShape(22.dp)
    val stripeBrush = Brush.verticalGradient(
        when (modeKey) {
            "COMMITTED" -> listOf(success, amber.copy(alpha = .55f))
            "STAGED" -> listOf(amber, lerp(amber, scheme.primary, .25f))
            else -> listOf(amber.copy(alpha = .62f), amber.copy(alpha = .20f))
        }
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (animDur == 0) Modifier else Modifier.animateContentSize(spring(dampingRatio = .78f, stiffness = 540f)))
            .testTag("example-status-card:$modeKey"),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(if (modeKey == "NONE") 1.dp else 1.35.dp, borderColor)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(startBg, endBg)), shape)
                .drawBehind {
                    drawRect(brush = stripeBrush, size = Size(4.dp.toPx(), size.height))
                }
                .clickable(enabled = enabled, role = Role.Button) {
                    if (stagedMode && single != null && single.state !is ExampleBindingState.Committed) {
                        haptics.toggle(single.state is ExampleBindingState.None)
                    } else {
                        haptics.tick()
                    }
                    onPrimaryClick()
                }
                .padding(start = 16.dp, end = 13.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                            .background(leadColor.copy(alpha = if (modeKey == "NONE") .15f else .22f), RoundedCornerShape(12.dp))
                            .border(.75.dp, leadColor.copy(alpha = .32f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = modeKey,
                            transitionSpec = {
                                if (animDur == 0) fadeIn(snap()) togetherWith fadeOut(snap())
                                else (fadeIn(tween(180)) + scaleIn(initialScale = .78f, animationSpec = AppMotion.bounceSpring)) togetherWith fadeOut(tween(110))
                            },
                            label = "例题状态图标"
                        ) { state ->
                            Icon(
                                imageVector = when (state) {
                                    "STAGED" -> Icons.Default.BookmarkAdded
                                    "COMMITTED" -> Icons.Default.CheckCircle
                                    else -> Icons.Default.Lightbulb
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = leadColor
                            )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                headline,
                                modifier = Modifier.align(Alignment.CenterVertically),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pillLabel != null) {
                                Surface(
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    shape = AppButtonStyle.pillShape,
                                    color = pillColor.copy(alpha = .17f),
                                    border = BorderStroke(.65.dp, pillColor.copy(alpha = .36f))
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            if (modeKey == "COMMITTED") Icons.Default.CheckCircle else Icons.Default.Schedule,
                                            null,
                                            Modifier.size(11.dp),
                                            tint = pillColor
                                        )
                                        Text(
                                            pillLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pillColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            supporting,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when {
                        single != null && single.state is ExampleBindingState.Staged -> {
                            val fg = if (amber.luminance() > .44f) Color(0xFF1F160A) else Color.White
                            Surface(
                                shape = ExampleStyle.shape,
                                color = amber
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.BookmarkAdded, null, Modifier.size(15.dp), tint = fg)
                                    Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        modeKey == "COMMITTED" && (single != null || targets.size > 1) -> {
                            Surface(
                                shape = ExampleStyle.shape,
                                color = success.copy(alpha = .14f),
                                border = BorderStroke(1.dp, success.copy(alpha = .48f))
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Tune, null, Modifier.size(15.dp), tint = success)
                                    Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = success, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        targets.size > 1 && staged.isNotEmpty() -> {
                            Surface(
                                shape = ExampleStyle.shape,
                                color = amber.copy(alpha = .18f),
                                border = BorderStroke(1.dp, amber.copy(alpha = .50f))
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Tune, null, Modifier.size(15.dp), tint = amber)
                                    Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = amber, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                        else -> {
                            ExampleActionButton(
                                label = actionLabel,
                                onClick = onPrimaryClick,
                                enabled = enabled,
                                compact = true
                            )
                        }
                    }
                }

                if (!singleTargetMode && targets.size > 1 && activeTargets.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeTargets.forEach { item ->
                            val isCommitted = item.state is ExampleBindingState.Committed
                            val chipTone = if (isCommitted) success else amber
                            Surface(
                                modifier = Modifier
                                    .clip(AppButtonStyle.pillShape)
                                    .clickable(enabled = enabled, role = Role.Button) {
                                        haptics.tick()
                                        onChipClick?.invoke(item) ?: onPrimaryClick()
                                    },
                                shape = AppButtonStyle.pillShape,
                                color = scheme.surface.copy(alpha = .88f),
                                border = BorderStroke(.85.dp, chipTone.copy(alpha = .45f))
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        if (isCommitted) Icons.Default.CheckCircle else Icons.Default.BookmarkAdded,
                                        null,
                                        Modifier.size(13.dp),
                                        tint = chipTone
                                    )
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}

/** Bottom sheet for multi-knowledge example selection and direct access to committed example management. */
@Composable
internal fun ExampleTargetsSheet(
    repo: QuizRepository,
    targets: List<ExampleTargetItem>,
    stagedMode: Boolean,
    readinessHint: String,
    onToggleTarget: (ExampleTargetItem) -> Unit,
    onManageCommitted: (ExampleTargetItem, QuestionRef) -> Unit,
    onDismiss: () -> Unit,
    onPickFromLibrary: (() -> Unit)? = null
) {
    val amber = LocalAppAccents.current.amber
    val success = LocalAppAccents.current.success
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(38.dp).background(amber.copy(alpha = .16f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Lightbulb, null, Modifier.size(20.dp), tint = amber)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("管理本题例题", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (stagedMode) readinessHint else "选择知识点立即复制为例题，已收录项可查看或移除",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                targets.forEach { item ->
                    val state = item.state
                    val rowBg = when (state) {
                        ExampleBindingState.None -> scheme.surface
                        ExampleBindingState.Staged -> amber.copy(alpha = .13f)
                        is ExampleBindingState.Committed -> success.copy(alpha = .11f)
                    }
                    val rowBorder = when (state) {
                        ExampleBindingState.None -> scheme.outlineVariant.copy(alpha = .55f)
                        ExampleBindingState.Staged -> amber.copy(alpha = .55f)
                        is ExampleBindingState.Committed -> success.copy(alpha = .46f)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) {
                                when (state) {
                                    is ExampleBindingState.Committed -> { haptics.tick(); onManageCommitted(item, state.ref) }
                                    ExampleBindingState.Staged -> { haptics.toggle(false); onToggleTarget(item) }
                                    ExampleBindingState.None -> { haptics.toggle(true); onToggleTarget(item) }
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = rowBg,
                        border = BorderStroke(1.dp, rowBorder)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = when (state) {
                                    ExampleBindingState.None -> Icons.Default.Lightbulb
                                    ExampleBindingState.Staged -> Icons.Default.BookmarkAdded
                                    is ExampleBindingState.Committed -> Icons.Default.CheckCircle
                                },
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                                tint = when (state) {
                                    ExampleBindingState.None -> scheme.onSurfaceVariant
                                    ExampleBindingState.Staged -> amber
                                    is ExampleBindingState.Committed -> success
                                }
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when (state) {
                                        ExampleBindingState.None -> if (item.knowledgeId == null) "待随题保存的知识点 · 点此标记" else "未设为该知识点的例题"
                                        ExampleBindingState.Staged -> "已标记 · 保存题目后自动生成"
                                        is ExampleBindingState.Committed -> "${repo.bankListName(state.ref.bankId).ifBlank { state.ref.bankName }} / 例题 · 第 ${state.ref.question.number.ifBlank { "—" }} 题"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            when (state) {
                                ExampleBindingState.None -> Surface(
                                    shape = AppButtonStyle.pillShape,
                                    color = amber.copy(alpha = .12f),
                                    border = BorderStroke(.8.dp, amber.copy(alpha = .38f))
                                ) {
                                    Text(
                                        if (stagedMode) "标记" else "设为例题",
                                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = amber
                                    )
                                }
                                ExampleBindingState.Staged -> {
                                    val fg = if (amber.luminance() > .44f) Color(0xFF1F160A) else Color.White
                                    Surface(shape = AppButtonStyle.pillShape, color = amber) {
                                        Text(
                                            "已标记",
                                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = fg,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                is ExampleBindingState.Committed -> Surface(
                                    shape = AppButtonStyle.pillShape,
                                    color = success.copy(alpha = .14f),
                                    border = BorderStroke(.85.dp, success.copy(alpha = .45f))
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text("管理", style = MaterialTheme.typography.labelMedium, color = success, fontWeight = FontWeight.SemiBold)
                                        Icon(Icons.Default.ChevronRight, null, Modifier.size(14.dp), tint = success)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (onPickFromLibrary != null) {
                AppTonalButton(
                    onClick = onPickFromLibrary,
                    shape = AppButtonStyle.pillShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从知识库添加更多知识点")
                }
            }
            AppButton(onClick = onDismiss, shape = AppButtonStyle.pillShape, modifier = Modifier.fillMaxWidth()) {
                Text("完成")
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** Lightweight sheet shown when tapping a committed example: inspect/edit it or confirm removal. */
@Composable
internal fun ExampleManageSheet(
    repo: QuizRepository,
    knowledgeTitle: String,
    exampleRef: QuestionRef,
    onOpenExample: (QuestionRef) -> Unit,
    onRemoveExample: (QuestionRef) -> Unit,
    onDismiss: () -> Unit,
    onImage: (String) -> Unit
) {
    val liveRef = repo.liveQuestion(exampleRef.bankId, exampleRef.question.id)
    if (liveRef == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var confirmRemove by remember { mutableStateOf(false) }
    val amber = LocalAppAccents.current.amber
    val success = LocalAppAccents.current.success
    val scheme = MaterialTheme.colorScheme
    val sectionLabel = repo.bankListName(liveRef.bankId).ifBlank { liveRef.bankName }
    val pathLabel = repo.bankPath(liveRef.bankId).ifBlank { sectionLabel }
    val numLabel = liveRef.question.number.ifBlank { "—" }

    if (confirmRemove) {
        ComfortAlertDialog(
            onDismissRequest = { confirmRemove = false },
            icon = { Icon(Icons.Default.DeleteOutline, null, Modifier.size(26.dp), tint = scheme.error) },
            title = { Text("移除这条例题副本？") },
            text = { Text("仅删除「$sectionLabel / 例题」中的第 $numLabel 题副本。\n原题和知识点的关联关系都会完整保留。") },
            confirmButton = {
                AppDestructiveButton(onClick = { confirmRemove = false; onRemoveExample(liveRef) }) { Text("确认移除") }
            },
            dismissButton = {
                AppTextButton(onClick = { confirmRemove = false }) { Text("取消") }
            }
        )
    }

    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                Box(
                    Modifier.size(40.dp).background(success.copy(alpha = .16f), RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(22.dp), tint = success)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExampleBadge(label = "已收录例题")
                        Text("第 $numLabel 题", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    }
                    MarkdownTitle(knowledgeTitle.ifBlank { "当前知识点" }, style = MaterialTheme.typography.titleMedium, compact = true)
                    Text(
                        "$pathLabel / 例题",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                shape = RoundedCornerShape(18.dp),
                color = amber.copy(alpha = .065f),
                border = BorderStroke(.85.dp, amber.copy(alpha = .26f))
            ) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("题面", style = MaterialTheme.typography.labelSmall, color = amber, fontWeight = FontWeight.SemiBold)
                    QuestionContentView(liveRef.question.prompt, onImageClick = onImage, showCopy = false)
                    HorizontalDivider(color = amber.copy(alpha = .22f))
                    Text("参考答案", style = MaterialTheme.typography.labelSmall, color = success, fontWeight = FontWeight.SemiBold)
                    if (liveRef.question.answer.isValid()) {
                        QuestionContentView(liveRef.question.answer, onImageClick = onImage, showCopy = false)
                    } else {
                        Text("暂无参考答案", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
            AppButton(
                onClick = { onOpenExample(liveRef) },
                shape = AppButtonStyle.pillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = amber,
                    contentColor = if (amber.luminance() > .44f) Color(0xFF1F160A) else Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Visibility, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("查看 / 编辑例题")
            }
            AppDestructiveTextButton(
                onClick = { confirmRemove = true },
                shape = AppButtonStyle.pillShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("移除例题副本")
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/** Opens an existing example copy full-screen in viewing mode (with one-tap edit toggle). */
@Composable
internal fun ExampleQuestionViewerDialog(
    repo: QuizRepository,
    knowledgeId: String,
    exampleRef: QuestionRef,
    onDismiss: () -> Unit
) {
    val live = repo.liveQuestion(exampleRef.bankId, exampleRef.question.id)
    if (live == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var image by remember { mutableStateOf<String?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        PageWindowEffect(MaterialTheme.colorScheme.background)
        GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground) {
            QuestionEditor(
                repo = repo,
                bankId = live.bankId,
                existing = live.question,
                onBack = onDismiss,
                onDone = onDismiss,
                onImage = { image = it },
                origin = "EXAMPLE_VIEW:${live.question.id}",
                exampleKnowledgeId = knowledgeId,
                protectedKnowledgeIds = setOf(knowledgeId),
                draftOrigin = "EXAMPLE_VIEW:${live.question.id}"
            )
            image?.let { path -> FullImageDialog(path) { image = null } }
        }
    }
}
