@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

enum class MarkdownAction(val label: String) {
    DIVIDER("分割线"), HEADING("标题"), LINK("链接"), BOLD("粗体"), ITALIC("斜体"), LIST("列表"), QUOTE("引用"), CODE("代码"), MATH("公式")
}

// Measured by the page after app-bar and IME insets, outside its scroll container.
internal val LocalEditorViewportHeight = compositionLocalOf { 424.dp }

/** Clear belongs to a single Markdown source, never to the whole note or question. */
@Composable
internal fun MarkdownEditorActions(
    preview: Boolean,
    onPreview: (Boolean) -> Unit,
    text: String,
    onText: (String) -> Unit,
    editorKey: String,
    previewLabel: String = "预览"
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !preview, onClick = { onPreview(false) }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.heightIn(min = 44.dp).testTag("markdown-edit:$editorKey"), label = { Text("编辑") })
        FilterChip(selected = preview, onClick = { onPreview(true) }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.heightIn(min = 44.dp).testTag("markdown-preview:$editorKey"), label = { Text(previewLabel) })
        Spacer(Modifier.weight(1f))
        AppDestructiveTextButton(enabled = text.isNotEmpty(), onClick = { onText(""); onPreview(false) },
            modifier = Modifier.testTag("markdown-clear:$editorKey")) {
            Icon(Icons.Default.DeleteSweep, null, Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("清空")
        }
    }
}

/** A quiet tonal chip for the dense Markdown tool rail. */
@Composable
private fun MarkdownShortcutChip(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceContainerLow.copy(alpha = if (enabled) .94f else .48f),
        contentColor = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = .38f),
        border = BorderStroke(.8.dp, scheme.outlineVariant.copy(alpha = if (enabled) .58f else .30f)),
        modifier = modifier.heightIn(min = 40.dp).pressFeedback()) {
        Text(label, Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** Applies toolbar edits to the field selection instead of appending to the document. */
object MarkdownEdits {
    fun apply(value: TextFieldValue, action: MarkdownAction): TextFieldValue = when (action) {
        MarkdownAction.DIVIDER -> divider(value)
        MarkdownAction.HEADING -> prefixLines(value, "# ")
        MarkdownAction.LINK -> link(value)
        MarkdownAction.LIST -> prefixLines(value, "- ")
        MarkdownAction.QUOTE -> prefixLines(value, "> ")
        MarkdownAction.BOLD -> surround(value, "**", "**", "粗体")
        MarkdownAction.ITALIC -> surround(value, "*", "*", "斜体")
        MarkdownAction.CODE -> surround(value, "`", "`", "代码")
        MarkdownAction.MATH -> surround(value, "\$\$", "\$\$", "x^2")
    }

    private fun divider(value: TextFieldValue): TextFieldValue {
        val at = value.selection.min.coerceIn(0, value.text.length)
        val before = value.text.substring(0, at)
        val after = value.text.substring(at)
        // Blank lines keep the rule separate from paragraphs, headings and lists.
        val leading = if (before.isEmpty()) "" else "\n".repeat((2 - before.takeLastWhile { it == '\n' }.length).coerceAtLeast(0))
        val trailing = "\n".repeat((2 - after.takeWhile { it == '\n' }.length).coerceAtLeast(0))
        val inserted = leading + "---" + trailing
        return TextFieldValue(before + inserted + after, TextRange(at + leading.length + 3 + 2))
    }

    private fun surround(value: TextFieldValue, before: String, after: String, placeholder: String): TextFieldValue {
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(start, value.text.length)
        val body = value.text.substring(start, end).ifEmpty { placeholder }
        val result = value.text.replaceRange(start, end, before + body + after)
        val bodyStart = start + before.length
        return TextFieldValue(result, TextRange(bodyStart, bodyStart + body.length))
    }

    /** Inserts [label](url); selects the URL for existing text, otherwise the label placeholder. */
    private fun link(value: TextFieldValue): TextFieldValue {
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(start, value.text.length)
        val selected = value.text.substring(start, end)
        val label = selected.ifEmpty { "链接文字" }
        val url = "https://"
        val inserted = "[$label]($url)"
        val targetStart = if (selected.isEmpty()) start + 1 else start + label.length + 3
        val targetLength = if (selected.isEmpty()) label.length else url.length
        return TextFieldValue(value.text.replaceRange(start, end, inserted),
            TextRange(targetStart, targetStart + targetLength))
    }

    private fun prefixLines(value: TextFieldValue, prefix: String): TextFieldValue {
        val text = value.text
        val start = value.selection.min.coerceIn(0, text.length)
        val end = value.selection.max.coerceIn(start, text.length)
        fun lineStart(at: Int) = if (at == 0) 0 else text.lastIndexOf('\n', at - 1) + 1
        val lastIncluded = if (end > start && text[end - 1] == '\n') end - 1 else end
        val lastLine = lineStart(lastIncluded)
        val positions = mutableListOf<Int>()
        var position = lineStart(start)
        while (position <= lastLine) {
            positions += position
            val newline = text.indexOf('\n', position)
            if (newline < 0) break
            position = newline + 1
        }
        var result = text
        positions.asReversed().forEach { at -> result = result.replaceRange(at, at, prefix) }
        fun shifted(at: Int) = at + prefix.length * positions.count { it <= at }
        return TextFieldValue(result, TextRange(shifted(value.selection.start), shifted(value.selection.end)))
    }
}

@Composable
fun MarkdownEditor(
    text: String,
    onText: (String) -> Unit,
    placeholder: String,
    minHeight: Dp,
    spacing: Dp,
    editorKey: String,
    resetToken: Int = 0,
    onSplit: ((Int) -> Unit)? = null
) {
    var fieldValue by rememberSaveable(editorKey, resetToken, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    // Synchronize before publishing the field, so a selection callback cannot write
    // its old full text back after an external clear or caret split.
    if (fieldValue.text != text) fieldValue = TextFieldValue(text, TextRange(text.length))
    val context = LocalContext.current
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val focusRequester = remember { FocusRequester() }
    val cursorRequester = remember { BringIntoViewRequester() }
    val textScroll = rememberScrollState()
    val interaction = remember { MutableInteractionSource() }
    var focused by rememberSaveable(editorKey,resetToken) { mutableStateOf(false) }
    val restoreFocus=remember(editorKey,resetToken){focused}
    LaunchedEffect(editorKey,resetToken){if(restoreFocus){withFrameNanos { };runCatching {focusRequester.requestFocus()}}}
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val viewport = LocalEditorViewportHeight.current
    val editorHeight = (viewport - 64.dp).coerceIn(80.dp, 360.dp)
    val fieldMinimum = minHeight.coerceAtMost(editorHeight)
    val safety = with(density) { 12.dp.toPx() }
    // The requester belongs to the undecorated text node, so cursor coordinates
    // never depend on outlined-field padding or a hidden internal scroll offset.
    LaunchedEffect(focused, fieldValue.text, fieldValue.selection, viewport, imeBottom,
        layout?.size, density.fontScale) {
        if (!focused) return@LaunchedEffect
        val requestedText = fieldValue.text
        snapshotFlow { layout }.filterNotNull().first { it.layoutInput.text.text == requestedText }
        withFrameNanos { }
        val measured = layout?.takeIf { it.layoutInput.text.text == requestedText } ?: return@LaunchedEffect
        val caret = measured.getCursorRect(fieldValue.selection.end.coerceIn(0, requestedText.length))
        cursorRequester.bringIntoView(Rect(caret.left, caret.top - safety,
            caret.right.coerceAtLeast(caret.left + 1f), caret.bottom + safety))
    }
    fun update(value: TextFieldValue) {
        val textChanged = value.text != fieldValue.text
        fieldValue = value
        if (textChanged) onText(value.text)
    }
    Column(Modifier.semantics { testTagsAsResourceId = true }, verticalArrangement = Arrangement.spacedBy(spacing)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MarkdownAction.entries.forEach { action ->
                MarkdownShortcutChip(action.label, onClick = {
                    update(MarkdownEdits.apply(fieldValue, action))
                    focusRequester.requestFocus()
                })
            }
            if (onSplit != null) MarkdownShortcutChip("在光标处拆分", onClick = { onSplit(fieldValue.selection.start) })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkdownShortcutChip("复制选中", enabled = !fieldValue.selection.collapsed,
                modifier = Modifier.testTag("markdown-copy-selection:$editorKey"), onClick = {
                    clipboard.setPrimaryClip(ClipData.newPlainText("知识", fieldValue.text.substring(fieldValue.selection.min, fieldValue.selection.max)))
                })
            MarkdownShortcutChip("复制全文", enabled = text.isNotEmpty(),
                modifier = Modifier.testTag("markdown-copy-all:$editorKey"), onClick = {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Markdown", text))
                })
        }
        BasicTextField(
            value = fieldValue,
            onValueChange = ::update,
            modifier = Modifier.fillMaxWidth()
                .testTag("markdown-input:$editorKey")
                .focusRequester(focusRequester)
                .onFocusChanged { focused = it.isFocused },
            interactionSource = interaction,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            onTextLayout = { layout = it },
            decorationBox = { innerTextField ->
                OutlinedTextFieldDefaults.DecorationBox(
                    value = fieldValue.text, innerTextField = {
                        // CoreTextField is measured at its full text height. Only this
                        // viewport scrolls, and its padded content can expose either end.
                        Box(Modifier.fillMaxWidth()
                            .heightIn(min = (fieldMinimum - 8.dp).coerceAtLeast(1.dp),
                                max = (editorHeight - 8.dp).coerceAtLeast(1.dp))
                            .verticalScroll(textScroll)
                            .testTag("markdown-text-viewport:$editorKey")) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                                Box(Modifier.fillMaxWidth().bringIntoViewRequester(cursorRequester)) {
                                    innerTextField()
                                }
                            }
                        }
                    },
                    enabled = true, singleLine = false,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interaction,
                    placeholder = { Text(placeholder, Modifier.padding(vertical = 12.dp)) },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    container = {
                        OutlinedTextFieldDefaults.ContainerBox(
                            enabled = true,
                            isError = false,
                            interactionSource = interaction,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                )
            }
        )
    }
}
