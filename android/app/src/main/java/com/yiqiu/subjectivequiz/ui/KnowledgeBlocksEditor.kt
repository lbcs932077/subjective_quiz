@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yiqiu.subjectivequiz.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*

@Composable
internal fun KnowledgeBlocksEditor(blocks: List<KnowledgeContentBlock>, onChange: (List<KnowledgeContentBlock>) -> Unit, onImage: (String) -> Unit, editorKey: String, previewIds: Set<String>? = null, onPreviewChange: ((String,Boolean)->Unit)? = null) {
    var deleting by remember { mutableStateOf<String?>(null) }
    fun remove(id: String) { onChange(blocks.filterNot { it.id == id }.ifEmpty { listOf(KnowledgeContentBlock()) }); deleting = null }
    if (deleting != null) ComfortAlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除笔记块？") }, text = { Text("此块中的 Markdown 和图片将从当前知识点移除。") },
        confirmButton = { AppDestructiveButton(onClick = { remove(deleting!!) }) { Text("删除") } }, dismissButton = { AppTextButton(onClick = { deleting = null }) { Text("取消") } })
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEachIndexed { index, block -> key(editorKey, block.id) {
            var localPreview by rememberSaveable { mutableStateOf(false) }
            val preview = previewIds?.contains(block.id) ?: localPreview
            fun update(value: KnowledgeContentBlock) { onChange(blocks.map { if (it.id == block.id) value else it }) }
            ReadingCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("笔记块 ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        if (blocks.size > 1) {
                            AppIconButton(Icons.Default.KeyboardArrowUp, "上移块 ${index + 1}", { onChange(blocks.toMutableList().apply { add(index - 1, removeAt(index)) }) }, enabled = index > 0)
                            AppIconButton(Icons.Default.KeyboardArrowDown, "下移块 ${index + 1}", { onChange(blocks.toMutableList().apply { add(index + 1, removeAt(index)) }) }, enabled = index < blocks.lastIndex)
                        }
                        AppIconButton(Icons.Default.DeleteOutline, "删除块 ${index + 1}", { if (block.text.isNotBlank() || block.images.isNotEmpty()) deleting = block.id else remove(block.id) }, destructive = true, iconSize = 19.dp)
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(NoteBlockKind.MARKDOWN to "Markdown", NoteBlockKind.IMAGES to "图片").forEachIndexed { i, (kind, label) ->
                            SegmentedButton(selected = block.kind == kind, onClick = { update(block.copy(kind = kind)) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                        }
                    }
                    val scope = if (block.id == "legacy") editorKey else "$editorKey:${block.id}"
                    if (block.kind == NoteBlockKind.MARKDOWN) {
                        MarkdownEditorActions(preview, { if(onPreviewChange!=null) onPreviewChange(block.id,it) else localPreview=it }, block.text, { update(block.copy(text = it)) }, scope)
                        if (preview) MarkdownContent(block.text) else MarkdownEditor(block.text, { update(block.copy(text = it)) }, "知识点正文", 160.dp, 8.dp, scope)
                    } else KnowledgeImagesEditor(block.images, { update(block.copy(images = it)) }, onImage)
                }
            }
        } }
        AppTonalButton(onClick = { onChange(blocks + KnowledgeContentBlock()) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("添加笔记块")
        }
    }
}
@Composable
internal fun KnowledgeBlocksContent(blocks: List<KnowledgeContentBlock>, onImage: (String) -> Unit) {
    if (blocks.size == 1) {
        val block = blocks.first()
        key(block.id) {
            if (block.kind == NoteBlockKind.MARKDOWN) MarkdownContent(block.text)
            else QuestionContentView(QuestionContent.Images(block.images), onImageClick = onImage)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { blocks.forEachIndexed { index, block -> key(block.id) {
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .75f),
            border = BorderStroke(.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .50f))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("笔记块 ${index + 1} · ${if (block.kind == NoteBlockKind.MARKDOWN) "Markdown" else "图片"}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .40f))
                if (block.kind == NoteBlockKind.MARKDOWN) MarkdownContent(block.text)
                else QuestionContentView(QuestionContent.Images(block.images), onImageClick = onImage)
            }
        }
    } } }
}
