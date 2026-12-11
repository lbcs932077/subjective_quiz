@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal enum class FeedbackTone { SUCCESS, STAGED, INFO }

internal data class FeedbackMessage(
    val id: Long = System.nanoTime(),
    val text: String,
    val tone: FeedbackTone = FeedbackTone.SUCCESS,
    val detail: String? = null
)

/** Persistent-until-dismissed or auto-fading inline confirmation bar that status chips cannot hide. */
@Composable
internal fun FeedbackBanner(
    message: FeedbackMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    autoDismissMs: Long = 3800L
) {
    val effects = LocalEffects.current
    val dur = effects.duration(AppMotion.state)
    LaunchedEffect(message?.id) {
        if (message != null && autoDismissMs > 0L) {
            delay(autoDismissMs)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier.fillMaxWidth(),
        enter = if (dur == 0) fadeIn(snap()) else expandVertically(tween(dur, easing = AppMotion.arrival)) + fadeIn(tween(dur)),
        exit = if (dur == 0) fadeOut(snap()) else shrinkVertically(tween(effects.duration(AppMotion.exit))) + fadeOut(tween(effects.duration(AppMotion.exit)))
    ) {
        val current = message ?: return@AnimatedVisibility
        val accents = LocalAppAccents.current
        val scheme = MaterialTheme.colorScheme
        val toneColor = when (current.tone) {
            FeedbackTone.SUCCESS -> accents.success
            FeedbackTone.STAGED -> accents.amber
            FeedbackTone.INFO -> accents.teal
        }
        val icon = when (current.tone) {
            FeedbackTone.SUCCESS -> Icons.Default.CheckCircle
            FeedbackTone.STAGED -> Icons.Default.BookmarkAdded
            FeedbackTone.INFO -> Icons.Default.Info
        }
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("feedback-banner"),
            shape = RoundedCornerShape(16.dp),
            color = lerp(scheme.surface, toneColor, .12f),
            border = BorderStroke(1.dp, toneColor.copy(alpha = .42f)),
            shadowElevation = 1.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(28.dp).background(toneColor.copy(alpha = .18f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, Modifier.size(16.dp), tint = toneColor)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        current.text,
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!current.detail.isNullOrBlank()) {
                        Text(
                            current.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, "关闭提示", Modifier.size(15.dp), tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Shared mint graph-accented module for viewing, picking, creating, and removing prerequisites. */
@Composable
internal fun PrerequisiteSectionCard(
    repo: QuizRepository,
    prerequisiteIds: List<String>,
    onOpen: (String) -> Unit,
    onPickExisting: (() -> Unit)?,
    onCreateNew: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onRemove: ((String) -> Unit)? = null,
    pendingCount: Int = 0,
    pendingContent: (@Composable ColumnScope.() -> Unit)? = null,
    compactHeader: Boolean = false
) {
    val accents = LocalAppAccents.current
    val accent = accents.teal
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    val effects = LocalEffects.current
    val entries = remember(prerequisiteIds, repo.knowledge.toList()) {
        prerequisiteIds.mapNotNull { id -> repo.knowledge.firstOrNull { it.id == id } }
    }
    val totalCount = entries.size + pendingCount
    val editable = onPickExisting != null || onCreateNew != null
    val shape = RoundedCornerShape(22.dp)
    val cardBrush = Brush.linearGradient(
        listOf(
            accent.copy(alpha = if (totalCount > 0) .105f else .07f),
            lerp(scheme.surfaceContainerLow, accent, .03f).copy(alpha = .92f)
        )
    )
    val borderBrush = Brush.linearGradient(
        listOf(
            accent.copy(alpha = if (totalCount > 0) .48f else .32f),
            lerp(scheme.outlineVariant, accent, .24f).copy(alpha = .42f)
        )
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (effects.duration(AppMotion.state) == 0) Modifier
                else Modifier.animateContentSize(animationSpec = spring(dampingRatio = .78f, stiffness = 540f))
            )
            .testTag("prerequisite-section-card"),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(cardBrush, shape)
                .drawBehind {
                    if (totalCount > 0) {
                        drawRect(
                            brush = Brush.verticalGradient(listOf(accent, accent.copy(alpha = .35f))),
                            size = Size(3.5.dp.toPx(), size.height)
                        )
                    }
                }
                .padding(
                    start = if (totalCount > 0) 16.dp else 14.dp,
                    end = 14.dp,
                    top = if (compactHeader) 12.dp else 13.dp,
                    bottom = if (compactHeader) 12.dp else 13.dp
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .background(
                                Brush.linearGradient(listOf(accent.copy(alpha = .26f), scheme.primary.copy(alpha = .12f))),
                                RoundedCornerShape(12.dp)
                            )
                            .border(.75.dp, accent.copy(alpha = .28f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AccountTree, null, Modifier.size(19.dp), tint = accent)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                "前置知识点",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface
                            )
                            Surface(
                                shape = AppButtonStyle.pillShape,
                                color = if (totalCount > 0) accent.copy(alpha = .16f) else scheme.surfaceContainerHigh.copy(alpha = .85f),
                                border = if (totalCount > 0) BorderStroke(.65.dp, accent.copy(alpha = .30f)) else null
                            ) {
                                AnimatedContent(
                                    targetState = if (totalCount > 0) "$totalCount 条" else "先修脉络",
                                    transitionSpec = {
                                        if (effects.duration(AppMotion.state) == 0) fadeIn(snap()) togetherWith fadeOut(snap())
                                        else fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                                    },
                                    label = "前置计数"
                                ) { badge ->
                                    Text(
                                        badge,
                                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (totalCount > 0) accent else scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (!compactHeader) {
                            Text(
                                if (totalCount == 0) "关联需要先掌握的基础知识，复习时一键回溯"
                                else "点击卡片可查看详情，构建清晰先修链",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (entries.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        entries.forEach { entry ->
                            val sectionName = repo.knowledgeSections.firstOrNull { it.id == entry.sectionId }?.name.orEmpty()
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(15.dp))
                                    .clickable(role = Role.Button) { haptics.tick(); onOpen(entry.id) }
                                    .testTag("prerequisite-item:${entry.id}"),
                                shape = RoundedCornerShape(15.dp),
                                color = scheme.surface.copy(alpha = .90f),
                                border = BorderStroke(.85.dp, accent.copy(alpha = .24f))
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 11.dp, end = if (onRemove != null) 4.dp else 10.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        Modifier.size(24.dp).background(accent.copy(alpha = .13f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.SubdirectoryArrowRight, null, Modifier.size(14.dp), tint = accent)
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        MarkdownTitle(entry.title, onClick = { haptics.tick(); onOpen(entry.id) }, compact = true, identity = entry.id)
                                        if (sectionName.isNotBlank()) {
                                            Text(
                                                sectionName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (onRemove != null) {
                                        IconButton(
                                            onClick = { haptics.reject(); onRemove(entry.id) },
                                            modifier = Modifier.size(34.dp).semantics { contentDescription = "解除关联" }
                                        ) {
                                            Icon(Icons.Default.Close, "解除关联", Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                                        }
                                    } else {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            null,
                                            Modifier.size(18.dp),
                                            tint = accent.copy(alpha = .82f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (pendingContent != null && pendingCount > 0) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp), content = pendingContent)
                }

                if (editable) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        if (onPickExisting != null) {
                            val interaction = remember { MutableInteractionSource() }
                            val fg = if (accent.luminance() > .44f) Color(0xFF072124) else Color.White
                            val btnShape = RoundedCornerShape(15.dp)
                            val btnBrush = Brush.horizontalGradient(
                                listOf(accent, lerp(accent, accents.success, .26f))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1.18f)
                                    .buttonMotion(interaction, enabled = true, minHeight = 46.dp)
                                    .clip(btnShape)
                                    .background(btnBrush, btnShape)
                                    .border(.75.dp, Color.White.copy(alpha = .18f), btnShape)
                                    .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Button) {
                                        haptics.tap()
                                        onPickExisting()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                                    .testTag("prerequisite-pick-button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.AddLink, null, Modifier.size(18.dp), tint = fg)
                                    Text(
                                        "选择前置知识",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = fg,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (onCreateNew != null) {
                            val interaction = remember { MutableInteractionSource() }
                            val btnShape = RoundedCornerShape(15.dp)
                            Box(
                                modifier = Modifier
                                    .weight(.92f)
                                    .buttonMotion(interaction, enabled = true, minHeight = 46.dp)
                                    .clip(btnShape)
                                    .background(accent.copy(alpha = .12f), btnShape)
                                    .border(1.dp, accent.copy(alpha = .44f), btnShape)
                                    .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Button) {
                                        haptics.tick()
                                        onCreateNew()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 11.dp)
                                    .testTag("prerequisite-create-button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, null, Modifier.size(17.dp), tint = accent)
                                    Text(
                                        "新录前置",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}

/** Pending unfinished child prerequisite strip used by KnowledgeWorkflow's draft stack. */
@Composable
internal fun PendingPrerequisiteRow(
    title: String,
    onOpen: () -> Unit,
    onRemove: (() -> Unit)?
) {
    val amber = LocalAppAccents.current.amber
    val haptics = LocalAppHaptics.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button) { haptics.tick(); onOpen() },
        shape = RoundedCornerShape(14.dp),
        color = amber.copy(alpha = .11f),
        border = BorderStroke(.85.dp, amber.copy(alpha = .34f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 11.dp, end = if (onRemove != null) 4.dp else 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.size(24.dp).background(amber.copy(alpha = .18f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Schedule, null, Modifier.size(14.dp), tint = amber)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    title.ifBlank { "未命名前置知识" },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("未完成草稿 · 点击继续补全", style = MaterialTheme.typography.labelSmall, color = amber)
            }
            if (onRemove != null) {
                IconButton(
                    onClick = { haptics.reject(); onRemove() },
                    modifier = Modifier.size(34.dp).semantics { contentDescription = "移除未完成项" }
                ) {
                    Icon(Icons.Default.Close, "移除未完成项", Modifier.size(16.dp), tint = amber)
                }
            }
        }
    }
}

/** Full-screen picker constrained to a single basic subject library with cycle exclusion. */
@Composable
internal fun PrerequisitePickerDialog(
    repo: QuizRepository,
    libraryId: String,
    targetKnowledgeId: String,
    currentPrerequisiteIds: List<String>,
    extraExcludedIds: Set<String> = emptySet(),
    initialSectionId: String? = null,
    onDismiss: () -> Unit,
    onPicked: (List<KnowledgeEntry>) -> Unit
) {
    val subjectId = repo.knowledgeLibraries.firstOrNull { it.id == libraryId }?.subjectId
    val excluded = remember(repo.knowledge.toList(), libraryId, targetKnowledgeId, currentPrerequisiteIds, extraExcludedIds) {
        repo.knowledge.filter { entry ->
            entry.libraryId != libraryId ||
                entry.id in extraExcludedIds ||
                !KnowledgePrerequisites.canLink(repo.knowledge, targetKnowledgeId, libraryId, currentPrerequisiteIds, entry.id)
        }.map { it.id }.toSet()
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetWindowEffect(MaterialTheme.colorScheme.background, fillWindow = true)
        GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground) {
            KnowledgeDirectory(
                repo = repo,
                initialLibraryId = libraryId,
                subjectId = subjectId,
                initialSectionId = initialSectionId,
                onDismiss = onDismiss,
                onAdd = { entries -> onPicked(entries) },
                selectedIds = currentPrerequisiteIds.toSet(),
                excludedKnowledgeIds = excluded,
                allowRecording = false
            )
        }
    }
}

private data class ScopedPrerequisiteDraft(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val sectionId: String? = null,
    val contentBlocks: List<KnowledgeContentBlock> = listOf(KnowledgeContentBlock()),
    val prerequisiteIds: List<String> = emptyList(),
    val previewBlockIds: Set<String> = emptySet()
) {
    fun isBlank(): Boolean = title.isBlank() && contentBlocks.all { it.entirelyEmpty() } && prerequisiteIds.isEmpty()
}

private fun encodeScopedStack(stack: List<ScopedPrerequisiteDraft>): String = JSONArray().apply {
    stack.forEach { d ->
        put(
            JSONObject()
                .put("id", d.id)
                .put("title", d.title)
                .put("sectionId", d.sectionId ?: JSONObject.NULL)
                .put("contentBlocks", KnowledgeContentCodec.encode(d.contentBlocks))
                .put("prerequisiteIds", JSONArray(d.prerequisiteIds))
                .put("previewBlockIds", JSONArray(d.previewBlockIds.toList()))
        )
    }
}.toString()

private fun decodeScopedStack(raw: String): List<ScopedPrerequisiteDraft> = runCatching {
    val array = JSONArray(raw)
    (0 until array.length()).map { i ->
        val j = array.getJSONObject(i)
        val section = if (j.isNull("sectionId")) null else j.optString("sectionId").takeIf(String::isNotBlank)
        val blocks = KnowledgeContentCodec.decode(j.optJSONArray("contentBlocks")).ifEmpty { listOf(KnowledgeContentBlock()) }
        ScopedPrerequisiteDraft(
            id = j.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = j.optString("title"),
            sectionId = section,
            contentBlocks = blocks,
            prerequisiteIds = KnowledgePrerequisites.ids(j.optJSONArray("prerequisiteIds")),
            previewBlockIds = KnowledgePrerequisites.ids(j.optJSONArray("previewBlockIds")).toSet()
        )
    }
}.getOrDefault(emptyList())

/**
 * Isolated, recursive prerequisite creator launched from NoteScreen.
 * Commits directly to canonical knowledge without mutating KnowledgeDraftStore's standalone stack
 * or adding the prerequisite into the originating question's note pages.
 */
@Composable
internal fun ScopedPrerequisiteEditorDialog(
    repo: QuizRepository,
    libraryId: String,
    defaultSectionId: String?,
    rootKnowledgeId: String,
    onDismiss: () -> Unit,
    onCreated: (KnowledgeEntry) -> Unit,
    onNewImage: ((String) -> Unit)? = null
) {
    val subjectId = repo.knowledgeLibraries.firstOrNull { it.id == libraryId }?.subjectId
    val validDefaultSection = defaultSectionId?.takeIf { sid ->
        repo.knowledgeSections.any { it.id == sid && it.libraryId == libraryId }
    }
    var stackRaw by rememberSaveable(libraryId, rootKnowledgeId) {
        mutableStateOf(encodeScopedStack(listOf(ScopedPrerequisiteDraft(sectionId = validDefaultSection))))
    }
    val stack = remember(stackRaw) { decodeScopedStack(stackRaw) }
    val current = stack.lastOrNull()
    if (current == null || subjectId == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    var previewing by rememberSaveable(current.id) { mutableStateOf(false) }
    var pickingExisting by rememberSaveable { mutableStateOf(false) }
    var choosingSection by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var fullImage by rememberSaveable { mutableStateOf<String?>(null) }
    var discardConfirm by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable(current.id) { mutableStateOf("") }
    var feedback by remember { mutableStateOf<FeedbackMessage?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptics = LocalAppHaptics.current
    val accent = LocalAppAccents.current.teal

    fun updateStack(next: List<ScopedPrerequisiteDraft>) {
        stackRaw = encodeScopedStack(next)
    }

    fun updateCurrent(transform: (ScopedPrerequisiteDraft) -> ScopedPrerequisiteDraft) {
        val next = stack.dropLast(1) + transform(current)
        updateStack(next)
        error = ""
    }

    fun popCurrent() {
        focus.clearFocus(force = true)
        keyboard?.hide()
        if (stack.size <= 1) onDismiss() else updateStack(stack.dropLast(1))
    }

    fun handleBack() {
        when {
            fullImage != null -> fullImage = null
            detailId != null -> detailId = null
            pickingExisting -> pickingExisting = false
            choosingSection -> choosingSection = false
            current.isBlank() -> popCurrent()
            else -> discardConfirm = true
        }
    }

    fun saveCurrent() {
        focus.clearFocus(force = true)
        keyboard?.hide()
        runCatching {
            val sectionId = current.sectionId?.takeIf { sid ->
                repo.knowledgeSections.any { it.id == sid && it.libraryId == libraryId }
            } ?: error("请选择前置知识所在小节")
            require(current.title.isNotBlank()) { "请填写前置知识点名称" }
            val blocks = current.contentBlocks
            require(blocks.isNotEmpty() && blocks.all { it.hasContent() }) { "请填写每个笔记块的内容，或删除空块" }
            require(blocks.none { it.kind == NoteBlockKind.MARKDOWN && MathMarkdown.containsForbiddenImage(it.text) }) {
                "Markdown 不允许图片语法，请添加图片块"
            }
            require(blocks.flatMap { it.images }.all { File(it.localPath).isFile && (it.originalPath == null || File(it.originalPath).isFile) }) {
                "图片文件缺失，请重新选择"
            }
            val cleanPrereqs = current.prerequisiteIds.filter { pid ->
                KnowledgePrerequisites.canLink(repo.knowledge, current.id, libraryId, current.prerequisiteIds, pid)
            }.distinct()
            repo.createKnowledge(
                libraryId = libraryId,
                title = current.title.trim(),
                markdown = blocks.markdownText(),
                kind = blocks.primaryKind(),
                images = blocks.allImages(),
                sectionId = sectionId,
                id = current.id,
                contentBlocks = blocks,
                prerequisiteIds = cleanPrereqs
            )
        }.onSuccess { entry ->
            haptics.confirm()
            if (stack.size > 1) {
                val parent = stack[stack.lastIndex - 1]
                val updatedParent = parent.copy(prerequisiteIds = (parent.prerequisiteIds + entry.id).distinct())
                updateStack(stack.dropLast(2) + updatedParent)
                feedback = FeedbackMessage(text = "已保存并关联「${entry.title}」", tone = FeedbackTone.SUCCESS)
            } else {
                onCreated(entry)
            }
        }.onFailure { failure ->
            haptics.reject()
            error = failure.message ?: "保存前置知识失败，请重试"
        }
    }

    Dialog(
        onDismissRequest = ::handleBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SheetWindowEffect(MaterialTheme.colorScheme.background, fillWindow = true)
        GlassScene(Modifier.fillMaxSize(), background = repo.profileBackground) {
            BackHandler { handleBack() }
            fullImage?.let { path -> FullImageDialog(path) { fullImage = null } }
            detailId?.let { id -> KnowledgeBrowser(repo, null, { detailId = null }, initialDetailId = id, detailOnly = true, allLibraries = true) }
            if (discardConfirm) {
                ComfortAlertDialog(
                    onDismissRequest = { discardConfirm = false },
                    title = { Text("放弃当前前置知识？") },
                    text = { Text("当前尚未保存的前置内容将被丢弃；已经保存到知识库的其他前置知识会继续保留。") },
                    confirmButton = {
                        AppDestructiveButton(onClick = { discardConfirm = false; popCurrent() }) { Text("放弃并返回") }
                    },
                    dismissButton = {
                        AppTextButton(onClick = { discardConfirm = false }) { Text("继续录入") }
                    }
                )
            }
            if (pickingExisting) {
                val ancestors = stack.map { it.id }.toSet() + rootKnowledgeId
                PrerequisitePickerDialog(
                    repo = repo,
                    libraryId = libraryId,
                    targetKnowledgeId = current.id,
                    currentPrerequisiteIds = current.prerequisiteIds,
                    extraExcludedIds = ancestors,
                    initialSectionId = current.sectionId,
                    onDismiss = { pickingExisting = false },
                    onPicked = { picked ->
                        val nextIds = (current.prerequisiteIds + picked.map { it.id }).distinct()
                        val valid = nextIds.all { KnowledgePrerequisites.canLink(repo.knowledge, current.id, libraryId, nextIds, it) }
                        if (valid) {
                            val addedCount = nextIds.size - current.prerequisiteIds.size
                            updateCurrent { it.copy(prerequisiteIds = nextIds) }
                            pickingExisting = false
                            if (addedCount > 0) {
                                haptics.confirm()
                                feedback = FeedbackMessage(
                                    text = if (addedCount == 1) "已关联「${picked.last().title}」" else "已关联 $addedCount 条前置",
                                    tone = FeedbackTone.INFO
                                )
                            }
                        } else {
                            haptics.reject()
                            error = "所选知识点会形成循环依赖，无法关联"
                            pickingExisting = false
                        }
                    }
                )
            }
            if (choosingSection) {
                KnowledgePlacementPicker(
                    repo = repo,
                    initialLibraryId = libraryId,
                    initialSectionId = current.sectionId,
                    onSelect = { _, sec -> updateCurrent { it.copy(sectionId = sec) }; choosingSection = false },
                    onDismiss = { choosingSection = false },
                    allowedSubjectIds = setOf(subjectId),
                    title = "选择前置知识所在小节",
                    confirmLabel = "使用此小节"
                )
            }

            val resolvedSection = current.sectionId?.let { sid ->
                repo.knowledgeSections.firstOrNull { it.id == sid && it.libraryId == libraryId }
            }
            if (resolvedSection == null) {
                KnowledgePlacementPicker(
                    repo = repo,
                    initialLibraryId = libraryId,
                    initialSectionId = null,
                    onSelect = { _, sec -> updateCurrent { it.copy(sectionId = sec) } },
                    onDismiss = ::handleBack,
                    allowedSubjectIds = setOf(subjectId),
                    title = "选择前置知识所在小节",
                    confirmLabel = "开始录入",
                    fullPage = true
                )
                return@GlassScene
            }

            stateHolder.SaveableStateProvider("scoped-prereq:${current.id}") {
                val scroll = rememberScrollState()
                Scaffold(
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = if (stack.size == 1) "前置知识" else "前置 · 第${stack.size}层",
                            onBack = ::handleBack,
                            actions = {
                                AppBarIconAction(
                                    icon = if (previewing) Icons.Default.Edit else Icons.Default.Visibility,
                                    label = if (previewing) "编辑前置知识" else "预览前置知识",
                                    onClick = { previewing = !previewing; focus.clearFocus(); keyboard?.hide() },
                                    active = !previewing
                                )
                                AppBarTextAction(
                                    text = "保存关联",
                                    onClick = ::saveCurrent,
                                    primary = true,
                                    icon = Icons.Default.Check,
                                    accent = accent
                                )
                            }
                        )
                    }
                ) { padding ->
                    BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                        CompositionLocalProvider(LocalEditorViewportHeight provides maxHeight) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(scroll).padding(AppLayout.page),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = AppButtonStyle.pillShape,
                                        color = accent.copy(alpha = .14f),
                                        border = BorderStroke(.75.dp, accent.copy(alpha = .28f))
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Default.AccountTree, null, Modifier.size(14.dp), tint = accent)
                                            Text(
                                                "${repo.libraryName(libraryId)} · 仅写入知识库",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent
                                            )
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.clip(AppButtonStyle.pillShape).clickable(role = Role.Button) {
                                            haptics.tick()
                                            choosingSection = true
                                        },
                                        shape = AppButtonStyle.pillShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Row(
                                            Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(resolvedSection.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Icon(Icons.Default.ExpandMore, "切换小节", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }

                                FeedbackBanner(message = feedback, onDismiss = { feedback = null })

                                PrerequisiteSectionCard(
                                    repo = repo,
                                    prerequisiteIds = current.prerequisiteIds,
                                    onOpen = { detailId = it },
                                    onPickExisting = { pickingExisting = true },
                                    onCreateNew = {
                                        focus.clearFocus(force = true)
                                        keyboard?.hide()
                                        feedback = null
                                        updateStack(stack + ScopedPrerequisiteDraft(sectionId = resolvedSection.id))
                                    },
                                    onRemove = { id -> updateCurrent { it.copy(prerequisiteIds = it.prerequisiteIds - id) } },
                                    compactHeader = true
                                )

                                if (error.isNotBlank()) {
                                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }

                                if (previewing) {
                                    MarkdownTitle(current.title.ifBlank { "未命名知识" }, style = MaterialTheme.typography.headlineSmall, identity = current.id)
                                    if (current.contentBlocks.all { it.entirelyEmpty() }) {
                                        Text("暂无内容，点击右上角编辑填写", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        KnowledgeBlocksContent(current.contentBlocks) { fullImage = it }
                                    }
                                } else {
                                    KnowledgeTitleEditor(
                                        value = current.title,
                                        onValueChange = { t -> updateCurrent { it.copy(title = t) } },
                                        isError = error.isNotBlank() && current.title.isBlank()
                                    )
                                    KnowledgeBlocksEditor(
                                        blocks = current.contentBlocks,
                                        onChange = { nextBlocks ->
                                            val oldPaths = current.contentBlocks.flatMap { it.images }.flatMap { listOfNotNull(it.localPath, it.originalPath) }.toSet()
                                            nextBlocks.flatMap { it.images }.forEach { img ->
                                                if (img.localPath !in oldPaths) onNewImage?.invoke(img.localPath)
                                                img.originalPath?.takeIf { it !in oldPaths }?.let { onNewImage?.invoke(it) }
                                            }
                                            updateCurrent { it.copy(contentBlocks = nextBlocks) }
                                        },
                                        onImage = { fullImage = it },
                                        editorKey = "scoped-prereq:${current.id}",
                                        previewIds = current.previewBlockIds,
                                        onPreviewChange = { id, value ->
                                            updateCurrent {
                                                it.copy(previewBlockIds = if (value) it.previewBlockIds + id else it.previewBlockIds - id)
                                            }
                                        }
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
