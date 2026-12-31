@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

@Composable
internal fun SubjectKindToggle(composite: Boolean, onChange: (Boolean) -> Unit) {
    AppTonalButton(
        onClick = { onChange(!composite) },
        shape = AppButtonStyle.pillShape,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        androidx.compose.animation.AnimatedContent(targetState = composite, label = "科目类型切换") { isComposite ->
            Text(if (isComposite) "综合科目" else "基础科目", style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(5.dp))
        Icon(Icons.Default.SwapHoriz, "切换科目类型", Modifier.size(17.dp))
    }
}

@Composable
internal fun CatalogRow(title: String, subtitle: String, onClick: () -> Unit, onManage: (() -> Unit)? = null,
    leadingIcon: ImageVector? = null, accent: Color? = null) {
    LibraryNodeCard(title = title, subtitle = subtitle, onClick = onClick, onManage = onManage, icon = leadingIcon, accent = accent)
}

/**
 * One directory row for subjects, chapters, sections and banks. Keeping a single component
 * makes the whole library hierarchy share the same rhythm, icon well and trailing action.
 */
@Composable
internal fun LibraryNodeCard(title: String, subtitle: String, onClick: () -> Unit, onManage: (() -> Unit)? = null,
    icon: ImageVector? = null, accent: Color? = null, badge: String? = null, badgeTint: Color? = null,
    footer: (@Composable () -> Unit)? = null) {
    val accents = LocalAppAccents.current
    val haptics = LocalAppHaptics.current
    val tint = accent ?: MaterialTheme.colorScheme.primary
    val badgeColor = badgeTint ?: tint
    AppCard(Modifier.fillMaxWidth().pressFeedback().clickable(role = Role.Button) { haptics.tick(); onClick() }) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(start = 16.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) Box(Modifier.size(44.dp).background(
                    Brush.linearGradient(listOf(tint.copy(alpha = .17f), accents.mint.copy(alpha = .08f))),
                    RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(22.dp), tint = tint)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (badge != null) Surface(shape = RoundedCornerShape(50), color = badgeColor.copy(alpha = .12f)) {
                            Text(badge, Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall, color = badgeColor)
                        }
                    }
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onManage != null) AppIconButton(Icons.Default.MoreVert, "管理 $title", onManage, iconSize = 21.dp)
                else CatalogChevron()
            }
            if (footer != null) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .35f))
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    footer()
                }
            }
        }
    }
}

@Composable
private fun CatalogChevron(description: String? = null) {
    Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = .075f)) {
        Icon(Icons.Default.ChevronRight, description, Modifier.padding(7.dp).size(18.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = .80f))
    }
}

@Composable
internal fun SubjectSelectionCard(title: String, subtitle: String, onOpen: () -> Unit,
    modifier: Modifier = Modifier, selection: ToggleableState? = null, onToggle: (() -> Unit)? = null,
    selectionDescription: String = "选择整个科目 $title") {
    val accents = LocalAppAccents.current
    val haptics = LocalAppHaptics.current
    val selectedTint by animateColorAsState(
        if (selection != null && selection != ToggleableState.Off) MaterialTheme.colorScheme.primary.copy(alpha = .11f) else Color.Transparent,
        tween(LocalEffects.current.duration(AppMotion.state)), label = "科目选择")
    AppCard(modifier.fillMaxWidth().heightIn(min = 96.dp).testTag("subject-card:$title")
        .pressFeedback().clickable(role = Role.Button) { haptics.tick(); onOpen() }, shape = RoundedCornerShape(UiSpacing.cardRadius)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 96.dp)
            .background(Brush.horizontalGradient(listOf(selectedTint, accents.mint.copy(alpha = .035f), Color.Transparent))).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (selection != null) TriStateCheckbox(selection, onToggle, modifier = Modifier.semantics { contentDescription = selectionDescription })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CatalogChevron("进入 $title")
        }
    }
}

@Composable
internal fun SubjectManageDialog(
    repo: QuizRepository,
    subject: Subject,
    onEditComposite: ((CompositeSubject) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var name by remember(subject.id) { mutableStateOf(subject.name) }
    var error by remember { mutableStateOf("") }
    var confirmImpact by remember { mutableStateOf<DeleteImpact?>(null) }
    confirmImpact?.let { impact ->
        CascadeDeleteDialog(
            impact = impact,
            error = error,
            onConfirm = {
                runCatching { repo.deleteSubject(subject.id) }
                    .onSuccess { confirmImpact = null; onDismiss() }
                    .onFailure { error = it.message.orEmpty() }
            },
            onDismiss = { confirmImpact = null; error = "" }
        )
        return
    }
    ComfortAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理科目") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = "" },
                    label = { Text("科目名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (repo.isComposite(subject.id) && onEditComposite != null) {
                    AppTonalButton(
                        onClick = {
                            repo.compositeSubjects.firstOrNull { it.id == subject.id }?.let(onEditComposite)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AccountTree, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("编辑包含的基础科目")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                AppDestructiveTextButton(
                    onClick = {
                        error = ""
                        confirmImpact = repo.previewDelete(DeleteTarget.Subject(subject.id))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("删除科目")
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            AppButton(enabled = name.isNotBlank(), onClick = {
                runCatching { repo.renameSubject(subject.id, name) }
                    .onSuccess { onDismiss() }
                    .onFailure { error = it.message.orEmpty() }
            }) { Text("保存") }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
internal fun CompositeSubjectDialog(repo: QuizRepository, existing: CompositeSubject? = null, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var selected by remember { mutableStateOf(existing?.basicSubjectIds?.toSet().orEmpty()) }
    var error by remember { mutableStateOf("") }
    var pendingUnlink by remember { mutableStateOf<CompositeUpdateImpact?>(null) }
    fun commitSave() {
        runCatching {
            if (existing == null) repo.createCompositeSubject(name, selected.toList()).id
            else { repo.updateCompositeSubject(existing.id, name, selected.toList()); existing.id }
        }.onSuccess { pendingUnlink = null; onSaved(it) }.onFailure { pendingUnlink = null; error = it.message.orEmpty() }
    }
    pendingUnlink?.let { impact ->
        ComfortAlertDialog(
            onDismissRequest = { pendingUnlink = null },
            icon = { Icon(Icons.Default.LinkOff, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("解除关联并保存？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("移除基础科目「${impact.removedSubjectNames.joinToString("、")}」后：", style = MaterialTheme.typography.bodyMedium)
                    if (impact.unlinkedQuestionCount > 0) Text("· 本综合科目中有 ${impact.unlinkedQuestionCount} 道题将自动解除对这些科目知识点的关联", style = MaterialTheme.typography.bodySmall)
                    if (impact.affectedDraftCount > 0) Text("· ${impact.affectedDraftCount} 条草稿中的对应知识引用将被自动清理", style = MaterialTheme.typography.bodySmall)
                    Text("原基础科目与知识点内容不受影响。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { AppDestructiveButton(onClick = ::commitSave) { Text("确认保存") } },
            dismissButton = { AppTextButton(onClick = { pendingUnlink = null }) { Text("取消") } }
        )
        return
    }
    ComfortAlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "创建综合科目" else "编辑综合科目") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it; error = "" }, label = { Text("科目名称") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            Text("选择包含的基础科目，知识库将实时共享", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (repo.basicSubjects.isEmpty()) Text("请先创建至少一个基础科目", color = MaterialTheme.colorScheme.onSurfaceVariant)
            repo.basicSubjects.forEach { s -> Row(Modifier.fillMaxWidth().clickable { selected = if (s.id in selected) selected - s.id else selected + s.id }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(s.id in selected, { selected = if (it) selected + s.id else selected - s.id }); Text(s.name)
            } }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { AppButton(enabled = name.isNotBlank() && selected.isNotEmpty(), onClick = {
        val preview = existing?.let { repo.previewCompositeUpdate(it.id, selected.toList()) }
        if (preview != null && preview.hasUnlinks) pendingUnlink = preview else commitSave()
    }) { Text("保存") } }, dismissButton = { AppTextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
internal fun ChapterEditDialog(repo: QuizRepository, libraryId: String, chapter: SubjectChapter? = null, onDismiss: () -> Unit) {
    var number by remember { mutableStateOf(chapter?.number.orEmpty()) }
    var title by remember { mutableStateOf(chapter?.title.orEmpty()) }
    var error by remember { mutableStateOf("") }
    var confirmImpact by remember { mutableStateOf<DeleteImpact?>(null) }
    val peers = repo.subjectChapters.filter { it.libraryId == libraryId }.sortedBy { it.order }
    val position = peers.indexOfFirst { it.id == chapter?.id }
    if (confirmImpact != null && chapter != null) {
        CascadeDeleteDialog(
            impact = confirmImpact!!,
            error = error,
            onConfirm = {
                runCatching { repo.deleteChapter(chapter.id) }
                    .onSuccess { confirmImpact = null; onDismiss() }
                    .onFailure { error = it.message.orEmpty() }
            },
            onDismiss = { confirmImpact = null; error = "" }
        )
        return
    }
    ComfortAlertDialog(onDismissRequest = onDismiss, title = { Text(if (chapter == null) "新建章节" else "管理章节") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(number, { number = it; error = "" }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                label = { Text("章号") }, prefix = { Text("第") }, suffix = { Text("章") })
            OutlinedTextField(title, { title = it; error = "" }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                label = { Text("章节名称") })
            Text(if (chapter == null) "题库与知识库共用此章节" else "修改章号不会改变小节编号或排序", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (chapter != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(-1 to "上移", 1 to "下移").forEach { (delta, label) -> AppTonalButton(enabled = position >= 0 && position + delta in peers.indices, onClick = {
                    runCatching { val ids = peers.map { it.id }.toMutableList(); ids.add(position + delta, ids.removeAt(position)); repo.reorderChapters(libraryId, ids) }
                        .onFailure { error = it.message.orEmpty() }
                }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text(label) } }
                AppDestructiveTextButton(onClick = { error = ""; confirmImpact = repo.previewDelete(DeleteTarget.Chapter(chapter.id)) }) {
                    Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("删除章节")
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { AppButton(enabled = number.isNotBlank() && title.isNotBlank(), onClick = {
        runCatching { if (chapter == null) repo.createChapter(libraryId, number, title)
            else repo.updateChapter(repo.subjectChapters.first { it.id == chapter.id }.copy(number = number, title = title)) }
            .onSuccess { onDismiss() }.onFailure { error = it.message.orEmpty() }
    }) { Text("保存") } }, dismissButton = { AppTextButton(onClick = onDismiss) { Text("关闭") } })
}

@Composable
internal fun SectionEditDialog(repo: QuizRepository, chapterId: String, section: SubjectSection? = null, onDismiss: () -> Unit) {
    var number by remember { mutableStateOf(section?.number.orEmpty()) }
    var title by remember { mutableStateOf(section?.title.orEmpty()) }
    var error by remember { mutableStateOf("") }
    var moving by remember { mutableStateOf(false) }
    var confirmImpact by remember { mutableStateOf<DeleteImpact?>(null) }
    val parent = repo.subjectChapters.firstOrNull { it.id == chapterId }
    val peers = repo.knowledgeSections.filter { it.chapterId == chapterId }.sortedBy { it.order }
    val position = peers.indexOfFirst { it.id == section?.id }
    if (confirmImpact != null && section != null) {
        CascadeDeleteDialog(
            impact = confirmImpact!!,
            error = error,
            onConfirm = {
                runCatching { repo.deleteSection(section.id) }
                    .onSuccess { confirmImpact = null; onDismiss() }
                    .onFailure { error = it.message.orEmpty() }
            },
            onDismiss = { confirmImpact = null; error = "" }
        )
        return
    }
    ComfortAlertDialog(onDismissRequest = onDismiss, title = { Text(if (section == null) "新建小节" else "管理小节") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            parent?.let {
                Surface(shape = AppButtonStyle.shape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(it.name, Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(number, { number = it; error = "" }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                label = { Text("完整编号") }, prefix = { Text("小节") })
            OutlinedTextField(title, { title = it; error = "" }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
                label = { Text("小节名称") })
            Text(if (section == null) "保存后会自动创建本小节的例题题库" else "修改编号不会改变显示顺序；例题排名第一", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (section != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(-1 to "上移", 1 to "下移").forEach { (delta, label) -> AppTonalButton(enabled = position >= 0 && position + delta in peers.indices, onClick = {
                        runCatching { val ids = peers.map { it.id }.toMutableList(); ids.add(position + delta, ids.removeAt(position)); repo.reorderSections(chapterId, ids) }
                            .onFailure { error = it.message.orEmpty() }
                    }, shape = AppButtonStyle.compactShape, contentPadding = AppButtonStyle.compactPadding) { Text(label) } }
                    AppDestructiveTextButton(onClick = { error = ""; confirmImpact = repo.previewDelete(DeleteTarget.Section(section.id)) }) {
                        Icon(Icons.Default.DeleteOutline, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("删除小节")
                    }
                }
                val destinations = repo.subjectChapters.filter { it.basicSubjectId == section.basicSubjectId && it.id != chapterId }.sortedBy { it.order }
                if (destinations.isNotEmpty()) {
                    val unchanged = number == section.number && title == section.title
                    AppTextButton(enabled = unchanged, onClick = { moving = !moving }) { Icon(Icons.Default.DriveFileMove, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("移到其他章节") }
                    if (!unchanged) Text("保存名称修改后可移动小节", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (moving && unchanged) destinations.forEach { target ->
                        AppOutlinedButton(onClick = { runCatching { repo.moveSection(section.id, target.id) }.onSuccess { onDismiss() }
                            .onFailure { error = it.message.orEmpty() } }, modifier = Modifier.fillMaxWidth()) { Text(target.name) }
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { AppButton(enabled = parent != null && number.isNotBlank() && title.isNotBlank(), onClick = {
        runCatching { if (section == null) repo.createSection(chapterId, number, title)
            else repo.updateSection(repo.knowledgeSections.first { it.id == section.id }.copy(number = number, title = title)) }
            .onSuccess { onDismiss() }.onFailure { error = it.message.orEmpty() }
    }) { Text("保存") } }, dismissButton = { AppTextButton(onClick = onDismiss) { Text("关闭") } })
}

internal fun libraryPath(libraries: List<KnowledgeLibrary>, id: String?): String = libraries.firstOrNull { it.id == id }?.name ?: "选择基础科目"

@Composable
internal fun ChapterOrderSheet(repo: QuizRepository, libraryId: String, onDismiss: () -> Unit) {
    BlockOrderSheet(repo.subjectChapters.filter { it.libraryId == libraryId }.sortedBy { it.order }.map { c ->
        val sectionIds = repo.knowledgeSections.filter { it.chapterId == c.id }.map { it.id }.toSet()
        OrderItem(c.id, c.name, "${sectionIds.size} 个小节 · ${repo.banks.count { it.chapterId == c.id && it.kind == BankKind.REGULAR }} 个题库 · ${repo.knowledge.count { it.sectionId in sectionIds }} 个知识点", "章节")
    }, onApply = { repo.reorderChapters(libraryId, it) }, onDismiss = onDismiss, title = "调整章节顺序")
}

@Composable
internal fun SectionOrderSheet(repo: QuizRepository, chapterId: String, onDismiss: () -> Unit) {
    BlockOrderSheet(repo.knowledgeSections.filter { it.chapterId == chapterId }.sortedBy { it.order }.map { s ->
        OrderItem(s.id, s.name, "${repo.banks.count { it.sectionId == s.id && it.kind == BankKind.REGULAR }} 个题库 · ${repo.exampleQuestionCount(s.id)} 道例题 · ${repo.knowledge.count { it.sectionId == s.id }} 个知识点", "小节")
    }, onApply = { repo.reorderSections(chapterId, it) }, onDismiss = onDismiss, title = "调整小节顺序")
}
