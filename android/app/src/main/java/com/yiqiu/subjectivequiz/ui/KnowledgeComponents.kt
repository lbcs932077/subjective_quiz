@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.NoteDraftStore
import com.yiqiu.subjectivequiz.state.QuizRepository

/** An open book with a bookmark, shared by every knowledge-library entrance. */
internal val KnowledgeIcon: ImageVector = ImageVector.Builder(
    name = "KnowledgeBook", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(2f, 4f); curveTo(5.2f, 2.5f, 8.7f, 2.8f, 12f, 4.4f)
        curveTo(15.3f, 2.8f, 18.8f, 2.5f, 22f, 4f)
        lineTo(22f, 21f); curveTo(18.4f, 19.5f, 15.1f, 19.7f, 12f, 21.4f)
        curveTo(8.9f, 19.7f, 5.6f, 19.5f, 2f, 21f); close()
        moveTo(4f, 5.4f); lineTo(4f, 18.3f)
        curveTo(6.4f, 17.8f, 8.8f, 18.1f, 11f, 19f); lineTo(11f, 6.2f)
        curveTo(8.7f, 5.1f, 6.3f, 4.8f, 4f, 5.4f); close()
        moveTo(13f, 6.2f); lineTo(13f, 19f)
        curveTo(15.2f, 18.1f, 17.6f, 17.8f, 20f, 18.3f); lineTo(20f, 5.4f)
        lineTo(18f, 5f); lineTo(18f, 12f); lineTo(16f, 10.4f); lineTo(14f, 12f)
        lineTo(14f, 5.8f); close()
    }
}.build()

@Composable
internal fun KnowledgeAction(onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "知识库") {
    AppOutlinedButton(onClick = onClick, shape = AppButtonStyle.shape,
        colors = appOutlinedButtonColors(), modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)) {
        Icon(KnowledgeIcon, null, Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

internal fun appendKnowledge(note: QuestionNote, entries: List<KnowledgeEntry>): QuestionNote {
    val present = note.blocks.mapNotNull { it.knowledgeId }.toMutableSet()
    val additions = entries.filter { present.add(it.id) }.map { it.toBlock() }
    return if (additions.isEmpty()) note else note.copy(blocks = note.blocks + additions)
}

@Composable
internal fun QuestionKnowledgeTags(repo: QuizRepository, questionId: String,
    modifier: Modifier = Modifier, noteOverride: QuestionNote? = null,
    snapshotTags: List<KnowledgeTag> = emptyList(), snapshotCaptured: Boolean = false,
    onTagClick: ((String) -> Unit)? = null, initiallyExpanded: Boolean = false) {
    val context = LocalContext.current
    val drafts = remember { NoteDraftStore(context) }
    val local = noteOverride?.let { repo.reconcileKnowledge(it).note }
    val tags = if (snapshotCaptured) snapshotTags else if (local != null) local.blocks.filter { !it.syncConflict && (it.knowledgeId == null || it.knowledgeId?.let(repo::resolveKnowledgeId) != null) && it.hasContent() && !it.needsNaming && it.title.isNotBlank() }
        .map { block ->
            val entry = repo.knowledge.firstOrNull { it.id == block.knowledgeId }
            val baseline = repo.storedNote(questionId)?.blocks?.firstOrNull { it.id == block.id && it.knowledgeId == block.knowledgeId }
            val title = if (entry != null && baseline != null && block.title == baseline.title) entry.title else block.title
            KnowledgeTag(block.knowledgeId ?: "draft:${block.id}", title, entry?.libraryId.orEmpty())
        }.distinctBy { it.id }
    else repo.knowledgeTags(questionId).ifEmpty { snapshotTags }
    var detailId by rememberSaveable(questionId) { mutableStateOf<String?>(null) }
    detailId?.let { id -> KnowledgeBrowser(repo, null, { detailId = null },
        allLibraries = true, initialDetailId = id, detailOnly = true) }
    val pending = local != null && local.blocks != repo.noteFor(questionId).blocks
    var expanded by remember(questionId, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val animDur = LocalEffects.current.duration(AppMotion.state)
    val amber = LocalAppAccents.current.amber
    val chevronRot by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, androidx.compose.animation.core.tween(animDur), label = "知识标签箭头")
    if (tags.isNotEmpty()) Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AppTextButton(onClick = { expanded = !expanded }, shape = AppButtonStyle.compactShape,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier.heightIn(min = 44.dp).testTag("knowledge-tags-toggle:$questionId")) {
            Icon(Icons.Default.ExpandMore, null, Modifier.size(19.dp).let { m -> m.then(androidx.compose.ui.Modifier.graphicsLayer { rotationZ = chevronRot }) })
            Spacer(Modifier.width(5.dp))
            Text(if (expanded) "收起知识点" else "显示知识点 (${tags.size})")
        }
        if (pending) Text("关联待保存", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(animDur, easing = AppMotion.arrival)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(animDur)),
            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(LocalEffects.current.duration(AppMotion.exit))) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(LocalEffects.current.duration(AppMotion.exit)))
        ) {
            FlowRow(Modifier.fillMaxWidth().testTag("knowledge-tags:$questionId"),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    val exists = repo.knowledge.any { it.id == tag.id }
                    val exampleCount = if (exists) repo.knowledgeReferences(tag.id).count { repo.isExampleBank(it.bankId) } else 0
                    val openAction: (() -> Unit)? = if (exists || onTagClick != null) {
                        { if (onTagClick != null) onTagClick(tag.id) else detailId = tag.id }
                    } else null
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .50f),
                        border = BorderStroke(.6.dp, MaterialTheme.colorScheme.primary.copy(alpha = .20f)),
                        modifier = Modifier.heightIn(min = 36.dp).testTag("knowledge-tag:${tag.id}")
                            .then(if (openAction != null) Modifier.clickable(onClick = openAction) else Modifier)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            KnowledgeTagTitle(tag.title, onClick = openAction)
                            if (exampleCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = amber.copy(alpha = .18f),
                                    border = BorderStroke(.6.dp, amber.copy(alpha = .38f))
                                ) {
                                    Text(
                                        "例题 $exampleCount",
                                        Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = amber
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun KnowledgeTagTitle(title: String, onClick: (() -> Unit)? = null) =
    MarkdownTitle(title, style = MaterialTheme.typography.labelMedium, onClick = onClick, compact = true)

/** The question stays composed beneath this dialog, including its scroll and exam timer. */
@Composable
internal fun QuestionKnowledgePanel(repo: QuizRepository, ref: QuestionRef, onDismiss: () -> Unit,
    onImage: (String) -> Unit) {
    val context = LocalContext.current
    val drafts = remember { NoteDraftStore(context) }
    var showingNote by rememberSaveable(ref.question.id) { mutableStateOf(false) }
    var importedNote by rememberSaveable(ref.question.id, stateSaver = NoteSaver) {
        mutableStateOf(drafts.read(ref.question.id) ?: repo.noteFor(ref.question.id))
    }
    var error by remember { mutableStateOf("") }
    var browserDirty by remember { mutableStateOf(false) }
    var discardKnowledge by remember { mutableStateOf<Boolean?>(null) }
    val modeState = rememberSaveableStateHolder()
    val browserBack = remember { arrayOfNulls<() -> Unit>(1) }
    val noteBack = remember { arrayOfNulls<() -> Unit>(1) }
    fun openNote() {
        importedNote = drafts.read(ref.question.id) ?: repo.noteFor(ref.question.id)
        showingNote = true
    }
    if (discardKnowledge != null) ComfortAlertDialog(onDismissRequest = { discardKnowledge = null },
        title = { Text("放弃知识点修改？") }, text = { Text("尚未同步的修改会被丢弃。") },
        confirmButton = { AppDestructiveButton(onClick = {
            val toNote = discardKnowledge == true; discardKnowledge = null; browserDirty = false
            if (toNote) { modeState.removeState("library"); openNote() } else onDismiss()
        }) { Text("放弃") } }, dismissButton = { AppTextButton(onClick = { discardKnowledge = null }) { Text("继续编辑") } })
    FullScreenPageDialog(repo, onDismissRequest = {
        val back = if (showingNote) noteBack[0] else browserBack[0]
        back?.invoke() ?: onDismiss()
    }) {
        PageEntrance(showingNote, Modifier.fillMaxSize(), transition = if (showingNote) PageTransition.PUSH else PageTransition.POP) {
        Column(Modifier.fillMaxSize()) {
            if (showingNote) modeState.SaveableStateProvider("note") {
                NoteScreen(repo, ref, onBack = { showingNote = false }, onImage = onImage,
                    draftNote = importedNote, initialEditing = true, onBackRequest = { noteBack[0] = it })
            }
            else {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(KnowledgeIcon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("查找并引用知识", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    AppTonalButton(onClick = { if (browserDirty) discardKnowledge = true else openNote() },
                        shape = AppButtonStyle.pillShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)) { Text("本题知识") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
                if (error.isNotBlank()) Text(error, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error)
                modeState.SaveableStateProvider("library") {
                KnowledgeBrowser(repo, repo.knowledgeScope(ref.bankId), onDismiss = onDismiss,
                    initialLibraryId = repo.libraryForBank(ref.bankId), embedded = true, closeOnAdd = false,
                    onDirtyChange = { browserDirty = it },
                    onBackRequest = { browserBack[0] = it },
                    selectedIds = (drafts.read(ref.question.id) ?: repo.noteFor(ref.question.id)).blocks.mapNotNull { it.knowledgeId }.toSet(), onAdd = { entries ->
                        val merged = appendKnowledge(drafts.read(ref.question.id) ?: repo.noteFor(ref.question.id), entries)
                        modeState.removeState("note")
                        runCatching { drafts.write(merged) }.onSuccess {
                            importedNote = merged; showingNote = true
                            Toast.makeText(context, "已加入本题知识，保存后提交", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            runCatching { drafts.write(merged) }
                            importedNote = merged; error = it.message ?: "导入失败，已保留草稿"
                            showingNote = true
                        }
                    })
                }
            }
        }
        }
    }
}
