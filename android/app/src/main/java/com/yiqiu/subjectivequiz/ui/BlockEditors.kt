@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.yiqiu.subjectivequiz.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.style.TextOverflow
import com.yiqiu.subjectivequiz.model.MarkdownSection
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineStart

data class OrderItem(val id: String, val title: String, val summary: String, val kindLabel: String = "Markdown")

@Composable
internal fun BlockOrderSheet(items: List<OrderItem>, onApply: (List<String>) -> Unit, onDismiss: () -> Unit,
    title: String = "调整顺序") {
    val saver = remember(items) { Saver<List<OrderItem>, ArrayList<String>>(
        save = { ArrayList(it.map { item -> item.id }) },
        restore = { ids -> ids.mapNotNull { id -> items.firstOrNull { it.id == id } } }) }
    var order by rememberSaveable(items, stateSaver = saver) { mutableStateOf(items) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var dragged by remember { mutableStateOf<String?>(null) }
    var dragTop by remember { mutableFloatStateOf(0f) }
    var total by remember { mutableFloatStateOf(0f) }
    var edgeScroll by remember { mutableFloatStateOf(0f) }
    var direction by remember { mutableFloatStateOf(0f) }
    var dragBefore by remember { mutableStateOf(items) }
    var settling by remember { mutableStateOf<String?>(null) }
    val settleOffset = remember { Animatable(0f) }
    var error by remember { mutableStateOf("") }
    val duration = LocalEffects.current.duration(260)
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    fun move(from: Int, to: Int) { if (from != to && from in order.indices && to in order.indices) order = order.toMutableList().apply { add(to, removeAt(from)) } }
    fun moveAtCenter(center: Float) {
        val from = order.indexOfFirst { it.id == dragged }
        val targets = list.layoutInfo.visibleItemsInfo.filter { item ->
            val to = order.indexOfFirst { it.id == item.key }
            if (direction > 0) to > from && center >= item.offset + item.size / 2f
            else direction < 0 && to in 0 until from && center <= item.offset + item.size / 2f
        }
        val target = if (direction > 0) targets.maxByOrNull { it.index } else targets.minByOrNull { it.index }
        target?.let { move(from, order.indexOfFirst { e -> e.id == it.key }) }
    }
    fun finishDrag(cancel: Boolean = false) {
        val id = dragged ?: return
        val offset = dragTop + total - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.offset ?: 0)
        if (cancel) order = dragBefore
        edgeScroll = 0f
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            settleOffset.snapTo(offset)
            dragged = null; total = 0f; settling = id
            settleOffset.animateTo(0f, tween(duration, easing = FastOutSlowInEasing))
            if (settling == id) settling = null
        }
    }
    LaunchedEffect(dragged, edgeScroll) {
        while (dragged != null && edgeScroll != 0f) {
            list.scrollBy(edgeScroll)
            val id = dragged
            val current = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
            val center = dragTop + total + (current?.size ?: 48) / 2
            moveAtCenter(center)
            delay(16)
        }
    }
    KnowledgeSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text("长按手柄拖动，或使用上下箭头；完成后应用。", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f).padding(vertical = 12.dp), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(order, key = { _, item -> item.id }) { index, item ->
                    val active = dragged == item.id
                    val floating = active || settling == item.id
                    val lift by animateFloatAsState(if (active) 1f else 0f, tween(duration), label = "sort-lift")
                    val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.id }
                    AppCard(Modifier.fillMaxWidth().testTag("order:${item.id}").zIndex(if (floating) 1f else 0f)
                        .animateItemPlacement(tween(if (floating) 0 else duration, easing = FastOutSlowInEasing)).graphicsLayer {
                            translationY = when { active -> dragTop + total - (info?.offset ?: 0); settling == item.id -> settleOffset.value; else -> 0f }
                            scaleX = 1f + .02f * lift; scaleY = scaleX; shadowElevation = 8.dp.toPx() * lift
                        }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DragHandle, "拖动 ${item.title}", Modifier.size(48.dp).pointerInput(item.id) {
                                detectDragGesturesAfterLongPress(onDragStart = {
                                    settling = null; error = ""
                                    dragBefore = order; dragged = item.id; dragTop = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.id }?.offset?.toFloat() ?: 0f; total = 0f; direction = 0f
                                }, onDragEnd = { finishDrag() }, onDragCancel = { finishDrag(cancel = true) }) { change, delta ->
                                    change.consume(); total += delta.y; if (delta.y != 0f) direction = delta.y
                                    val current = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.id }
                                    val center = dragTop + total + (current?.size ?: 48) / 2
                                    moveAtCenter(center)
                                    val edge = 64.dp.toPx()
                                    edgeScroll = when { center < list.layoutInfo.viewportStartOffset + edge -> -12f; center > list.layoutInfo.viewportEndOffset - edge -> 12f; else -> 0f }
                                }
                            })
                            Column(Modifier.weight(1f)) {
                                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(item.kindLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(item.summary, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(enabled = index > 0, onClick = { move(index, index - 1) }) { Icon(Icons.Default.KeyboardArrowUp, "上移 ${item.title}") }
                            IconButton(enabled = index < order.lastIndex, onClick = { move(index, index + 1) }) { Icon(Icons.Default.KeyboardArrowDown, "下移 ${item.title}") }
                        }
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppOutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                AppButton(enabled = dragged == null && settling == null, onClick = {
                    try { onApply(order.map { it.id }); onDismiss() }
                    catch (failure: Exception) { error = failure.message ?: "顺序保存失败，请重试" }
                }, modifier = Modifier.weight(1f)) { Text("完成") }
            }
        }
    }
}

@Composable
internal fun MarkdownSectionsEditor(blocks: List<MarkdownSection>, onChange: (List<MarkdownSection>) -> Unit, scopeKey: String, resetToken: Int) {
    var sorting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<MarkdownSection?>(null) }
    if (sorting) BlockOrderSheet(blocks.mapIndexed { i, b -> OrderItem(b.id, "块 ${i + 1}", b.text) },
        onApply = { ids -> onChange(ids.map { id -> blocks.first { it.id == id } }) }, onDismiss = { sorting = false })
    deleting?.let { block -> ComfortAlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这块 Markdown？") },
        text = { Text("仅删除当前块，其他内容保留。") },
        confirmButton = { AppDestructiveButton(onClick = { onChange(blocks.filterNot { it.id == block.id }); deleting = null }) { Text("删除") } },
        dismissButton = { AppTextButton(onClick = { deleting = null }) { Text("取消") } }) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(enabled = blocks.size > 1, onClick = { sorting = true },
                modifier = Modifier.heightIn(min = 48.dp), shape = AppButtonStyle.shape,
                colors = appOutlinedButtonColors()) { Text("调整顺序") }
        }
        blocks.forEachIndexed { index, block -> key(block.id) {
            var preview by rememberSaveable(scopeKey, block.id) { mutableStateOf(false) }
            fun edit(text: String) = onChange(blocks.map { if (it.id == block.id) it.copy(text = text) else it })
            AppCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Markdown ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { if (block.text.isBlank()) onChange(blocks.filterNot { it.id == block.id }) else deleting = block }) { Icon(Icons.Default.Close, "删除 Markdown ${index + 1}") }
                }
                MarkdownEditorActions(preview, { preview = it }, block.text, ::edit, "$scopeKey:${block.id}")
                if (preview) MarkdownContent(block.text)
                else MarkdownEditor(block.text, ::edit, "输入 Markdown 和公式…", 120.dp, 8.dp, "$scopeKey:${block.id}", resetToken,
                    onSplit = { cursor ->
                        val at = cursor.coerceIn(0, block.text.length)
                        onChange(blocks.toMutableList().apply { set(index, block.copy(text = block.text.substring(0, at))); add(index + 1, MarkdownSection(text = block.text.substring(at))) })
                    })
            } }
        } }
        AppOutlinedButton(onClick = { onChange(blocks + MarkdownSection()) }, modifier = Modifier.heightIn(min = 48.dp),
            shape = AppButtonStyle.shape, colors = appOutlinedButtonColors()) { Text("添加 Markdown 块") }
    }
}
