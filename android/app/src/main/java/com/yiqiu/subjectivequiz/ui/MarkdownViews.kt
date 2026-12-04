package com.yiqiu.subjectivequiz.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.text.Spanned
import android.text.style.URLSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.yiqiu.subjectivequiz.model.NoteBlock
import com.yiqiu.subjectivequiz.model.NoteBlockKind
import com.yiqiu.subjectivequiz.model.content

internal val LocalMarkdownRenderer = staticCompositionLocalOf<MarkdownRenderer?> { null }

internal val LocalTitleLayoutObserver = staticCompositionLocalOf<((String, String, androidx.compose.ui.text.TextLayoutResult) -> Unit)?> { null }

internal data class NoteReadingPart(
    val key: String, val sectionId: String, val isFirst: Boolean, val isLast: Boolean,
    val markdown: MarkdownBlock? = null, val images: NoteBlock? = null, val title: String = "", val source: String = "", val knowledgeId: String? = null
)

/** Keep each user-created passage intact while virtualizing its internal Markdown blocks. */
internal fun noteReadingSection(block: NoteBlock, markdown: List<MarkdownBlock> = emptyList()): List<NoteReadingPart> {
    if (block.kind == NoteBlockKind.IMAGES) return listOf(NoteReadingPart("${block.id}:images", block.id, true, true, images = block, title = block.title, knowledgeId = block.knowledgeId))
    if (markdown.isEmpty()) return listOf(NoteReadingPart("${block.id}:empty", block.id, true, true, title = block.title, source = block.text, knowledgeId = block.knowledgeId))
    return markdown.mapIndexed { index, part ->
        NoteReadingPart("${block.id}:$index", block.id, index == 0, index == markdown.lastIndex, markdown = part, title = block.title, source = if (index == 0) block.text else "", knowledgeId = block.knowledgeId)
    }
}

@Composable
internal fun rememberNoteReading(blocks: List<NoteBlock>, renderer: MarkdownRenderer, width: Int): List<NoteReadingPart>? =
    rememberNoteReadingOrdered(blocks, renderer, width)

@Composable
private fun rememberNoteReadingOrdered(blocks: List<NoteBlock>, renderer: MarkdownRenderer, width: Int): List<NoteReadingPart>? {
    val last = remember(renderer, width) { arrayOfNulls<List<NoteBlock>>(1) }
    return produceState<List<NoteReadingPart>?>(null, blocks, renderer, width) {
        // Reordering already rendered sections should not remove all list items
        // for a loading frame; retaining them allows placement animations to run.
        if (last[0]?.toSet() != blocks.toSet()) value = null
        value = withContext(Dispatchers.Default) {
            blocks.flatMap { block ->
                if (block.contentBlocks.isNotEmpty()) {
                    val parts = block.content().flatMap { child ->
                        val nested = block.copy(id = "${block.id}:${child.id}", kind = child.kind, text = child.text, images = child.images, contentBlocks = emptyList())
                        noteReadingSection(nested, if (child.kind == NoteBlockKind.MARKDOWN) renderer.document(child.text, width).blocks else emptyList())
                    }
                    parts.mapIndexed { i, part -> part.copy(sectionId = block.id, isFirst = i == 0, isLast = i == parts.lastIndex, title = if (i == 0) block.title else "") }
                } else if (block.kind == NoteBlockKind.IMAGES) noteReadingSection(block)
                else noteReadingSection(block, renderer.document(block.text, width).blocks)
            }
        }
        last[0] = blocks
    }.value
}

@Composable
internal fun rememberMarkdownRenderer(fontSize: androidx.compose.ui.unit.TextUnit = 16.sp): MarkdownRenderer {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val style = MarkdownStyle(
        with(density) { fontSize.toPx() },
        density.density,
        scheme.onSurface.toArgb(),
        scheme.primary.toArgb(),
        scheme.surfaceVariant.toArgb(),
        scheme.surface.toArgb()
    )
    return LocalMarkdownRenderer.current?.withStyle(context, style) ?: remember(context, style) { MarkdownRenderer(context, style) }
}

@Composable
internal fun rememberMarkdownDocument(text: String, renderer: MarkdownRenderer, width: Int): MarkdownDocument? {
    return produceState<MarkdownDocument?>(null, text, renderer, width) {
        value = null
        // produceState cancels the old job; withContext will not publish a cancelled result.
        value = withContext(Dispatchers.Default) { renderer.document(text, width.coerceAtLeast(1)) }
    }.value
}

@Composable
private fun rememberTitleDocument(text: String, renderer: MarkdownRenderer): MarkdownDocument? = key(text, renderer) {
    val width = Int.MAX_VALUE / 4
    produceState(renderer.cachedDocument(text, width), text, renderer) {
        if (value == null) value = withContext(Dispatchers.Default) { renderer.document(text, width) }
    }.value
}

/** Compatibility entry point. Vertical scrolling belongs to the enclosing page. */
@Composable
fun MarkdownContent(text: String, modifier: Modifier = Modifier, showCopy: Boolean = true) {
    val renderer = rememberMarkdownRenderer()
    BoxWithConstraints(modifier.fillMaxWidth().protectKnowledgeGestures()) {
        val width = with(LocalDensity.current) { maxWidth.roundToPx() }
        val document = rememberMarkdownDocument(text, renderer, width)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showCopy && text.isNotEmpty()) MarkdownCopyAction(text)
            if (document == null && text.isNotBlank()) Text("正在排版…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            document?.blocks?.forEachIndexed { index, block -> key(index) { MarkdownBlockView(block, renderer.style) } }
        }
    }
}

/** One inline title pipeline for details, cards and compact question/selection tags. */
@Composable
internal fun MarkdownTitle(text: String, modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium, onClick: (() -> Unit)? = null,
    compact: Boolean = false, identity: String = text) {
    val observer = LocalTitleLayoutObserver.current
    // Ordinary names do not need asynchronous native TextView measurement.
    if (text.none { it in "\\$`*_[#<>~" }) {
        val container = if (compact) modifier.widthIn(max = 250.dp) else modifier.fillMaxWidth()
        SelectionContainer(modifier = container.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
            Text(text, modifier = if (compact) Modifier else Modifier.fillMaxWidth(),
                style = style, softWrap = true, onTextLayout = { observer?.invoke(identity, text, it) })
        }
        return
    }
    val renderer = rememberMarkdownRenderer(style.fontSize)
    val click by rememberUpdatedState(onClick)
    val prepared = remember(text) { TitleMarkdown.prepare(text) }
    val container = if (compact) modifier.widthIn(max = 250.dp) else modifier.fillMaxWidth()
    BoxWithConstraints(container.protectKnowledgeGestures()) {
        val boundedWidth = if (constraints.hasBoundedWidth) with(LocalDensity.current) { maxWidth.roundToPx() } else null
        // Width-independent parsing leaves every formula in the title's inline selection.
        // The native view below owns wrapping or a local horizontal viewport for wide math.
        val document = rememberTitleDocument(prepared.markdown, renderer)
        if (document == null || (boundedWidth != null && boundedWidth <= 0)) {
            // Do not seed a selectable native layout with raw Markdown or a 0px viewport.
            Text(text, modifier = (if (compact) Modifier else Modifier.fillMaxWidth())
                .then(if (onClick != null) Modifier.clickable { click?.invoke() } else Modifier), style = style)
            return@BoxWithConstraints
        }
        val title = remember(document, prepared) { titleSpans(document, prepared) }
        val wide = boundedWidth != null && titleHasWideFormula(title, boundedWidth)
        val weight = style.fontWeight?.weight ?: if (compact) 400 else 500
        val viewport = if (wide) null else boundedWidth
        val fillWidth = !compact && !wide
        val currentClick: (() -> Unit)? = if (onClick != null) ({ click?.invoke() }) else null
        // Bind synchronously inside factory so the initial Compose measure sees real text & LayoutParams,
        // and pass onReset so LazyColumn/HorizontalPager reuse never strips the child view.
        key(identity, renderer, wide) {
            if (wide) {
                // A Compose viewport owns the horizontal drag so an enclosing pager or swipe
                // container never steals the gesture from the formula.
                val scroll = rememberScrollState()
                AndroidView(
                    modifier = (if (compact) Modifier.widthIn(max = 250.dp) else Modifier.fillMaxWidth())
                        .testTag("markdown-title-scroll").clipToBounds().horizontalScroll(scroll),
                    factory = { context ->
                        textView(context, renderer.style, activateOnSingleTap = true).apply {
                            setHorizontallyScrolling(true)
                            bindTitleText(this, title, renderer.style, text, weight, null, false, currentClick)
                        }
                    },
                    onReset = { view -> (view as? KnowledgeTitleTextView)?.resetForReuse() },
                    update = { view -> bindTitleText(view, title, renderer.style, text, weight, null, false, currentClick) }
                )
            } else {
                AndroidView(
                    modifier = if (compact) Modifier else Modifier.fillMaxWidth(),
                    factory = { context ->
                        textView(context, renderer.style, activateOnSingleTap = true).apply {
                            bindTitleText(this, title, renderer.style, text, weight, viewport, fillWidth, currentClick)
                        }
                    },
                    onReset = { view -> (view as? KnowledgeTitleTextView)?.resetForReuse() },
                    update = { view -> bindTitleText(view, title, renderer.style, text, weight, viewport, fillWidth, currentClick) }
                )
            }
        }
    }
}

private fun bindTitleText(view: TextView, rendered: CharSequence, style: MarkdownStyle, source: String,
    weight: Int, viewport: Int?, fillWidth: Boolean, onClick: (() -> Unit)?) {
    (view as KnowledgeTitleTextView).bindTitle(rendered, style, weight, viewport, source, fillWidth)
    view.setOnClickListener(if (onClick != null) android.view.View.OnClickListener { onClick() } else null)
    view.customSelectionActionModeCallback = titleSourceCopy(view, source)
}

private fun titleSourceCopy(view: TextView, source: String) = object : ActionMode.Callback {
    private val sourceId = 0x5449544c
    override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
        if (menu?.findItem(sourceId) == null) menu?.add(Menu.NONE, sourceId, Menu.NONE, "复制标题源码")
        return true
    }
    override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?) = onCreateActionMode(mode, menu)
    override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
        if (item?.itemId != sourceId) return false
        view.context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("知识点名称", source))
        mode?.finish()
        return true
    }
    override fun onDestroyActionMode(mode: ActionMode?) {}
}

@Composable
internal fun MarkdownCopyAction(source: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AppTextButton(onClick = { context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Markdown", source)) }, enabled = source.isNotEmpty(), modifier = modifier) { Text("复制 Markdown") }
}

@Composable
internal fun MarkdownBlockView(block: MarkdownBlock, style: MarkdownStyle, modifier: Modifier = Modifier) {
    if (block.children.isNotEmpty() || block.kind == MarkdownKind.QUOTE) {
        val quoted = block.kind == MarkdownKind.QUOTE
        val quoteColor = MaterialTheme.colorScheme.primary
        val quoteIndent = (style.bodyPx * 1.5f / style.density).dp
        val container = modifier.fillMaxWidth().then(if (quoted) Modifier
            .testTag("markdown-quote")
            .background(quoteColor.copy(alpha = .055f), RoundedCornerShape(8.dp))
            .padding(vertical = 10.dp, horizontal = 12.dp)
            .drawBehind { drawLine(quoteColor, Offset(3.dp.toPx(), 0f), Offset(3.dp.toPx(), size.height), 3.dp.toPx()) }
            .padding(start = quoteIndent) else Modifier)
        Column(container, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            block.children.forEachIndexed { index, child -> key(index) { MarkdownBlockView(child, style) } }
        }
        return
    }
    when (block.kind) {
        MarkdownKind.DIVIDER -> HorizontalDivider(modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        MarkdownKind.TABLE -> TableBlockView(block, style, modifier)
        MarkdownKind.CODE -> CodeBlockView(block, style, modifier)
        MarkdownKind.FORMULA -> {
            val quoteColor = MaterialTheme.colorScheme.primary
            val scroll = rememberScrollState()
            val quotePositions = remember(block.margins) {
                var position = 0
                block.margins.mapNotNull { margin ->
                    val quotePosition = if (margin.quote) position else null
                    position += margin.widthPx
                    quotePosition
                }
            }
            val indent = (block.margins.sumOf { it.widthPx } / style.density).dp
            Column(modifier.fillMaxWidth().testTag("markdown-formula")
                .then(if (quotePositions.isNotEmpty()) Modifier.background(quoteColor.copy(alpha = .055f), RoundedCornerShape(8.dp)) else Modifier)
                .drawBehind { quotePositions.forEach { x ->
                    val ruleX = x + 3.dp.toPx()
                    drawLine(quoteColor, Offset(ruleX, 0f), Offset(ruleX, size.height), 3.dp.toPx())
                } }.padding(start = indent), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f),
                    border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))) {
                    HorizontalText(block.text, style, false,
                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp), scroll)
                }
                if (scroll.maxValue > 0) Text("左右滑动查看公式", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> {
            val quoted = block.kind == MarkdownKind.QUOTE
            AndroidView(
                modifier = modifier.fillMaxWidth().then(if (quoted) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = .055f), RoundedCornerShape(8.dp)).padding(vertical = 10.dp, horizontal = 12.dp) else Modifier),
                factory = { context -> textView(context, style).apply { bindText(this, block.text, style) } },
                onReset = { view -> view.tag = null },
                update = { view -> bindText(view, block.text, style) }
            )
        }
    }
}

private fun textView(context: android.content.Context, style: MarkdownStyle, activateOnSingleTap: Boolean = false) =
    (if (activateOnSingleTap) KnowledgeTitleTextView(context) else TextView(context)).apply {
    setPadding(0, 0, 0, 0)
    setTextIsSelectable(true)
    // Retain native selection; only short, unmoved taps activate a link.
    var downX = 0f; var downY = 0f; var downTime = 0L
    var selectableAtDown = false
    val slop = ViewConfiguration.get(context).scaledTouchSlop
    // A selectable title first gains focus. Use selection at DOWN rather than
    // the selection Android creates on focus; long/double taps remain native.
    val detector = if (activateOnSingleTap) android.view.GestureDetector(context, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent) = true
        override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
            if (selectableAtDown) return false
            val offset = getOffsetForPosition(event.x, event.y)
            val link = offset >= 0 && (this@apply.text as? Spanned)?.getSpans(offset, offset, URLSpan::class.java)?.isNotEmpty() == true
            return if (link) false else performClick()
        }
    }) else null
    setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x; downY = event.y; downTime = event.eventTime
            selectableAtDown = selectionStart != selectionEnd
        }
        detector?.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && !selectableAtDown &&
            event.eventTime - downTime < ViewConfiguration.getLongPressTimeout() &&
            kotlin.math.abs(event.x - downX) < slop && kotlin.math.abs(event.y - downY) < slop) {
            val spanned = text as? Spanned
            val lines = layout
            val x = event.x - totalPaddingLeft + scrollX
            val y = event.y - totalPaddingTop + scrollY
            if (spanned != null && lines != null && y >= 0 && y < lines.height) {
                val line = lines.getLineForVertical(y.toInt())
                if (x >= lines.getLineLeft(line) && x <= lines.getLineRight(line)) {
                    val offset = lines.getOffsetForHorizontal(line, x)
                    val link = spanned.getSpans(offset, offset, URLSpan::class.java).firstOrNull()
                    if (link != null) { runCatching { link.onClick(this) }; return@setOnTouchListener true }
                }
            }
        }
        false
    }
    includeFontPadding = true
    setTextSize(TypedValue.COMPLEX_UNIT_PX, style.bodyPx)
    setLineSpacing(0f, 1.5f)
    setTextColor(style.text); setLinkTextColor(style.link)
    // The screen owns vertical scroll. Native selection and horizontal widgets still work.
    isVerticalScrollBarEnabled = false
}

private fun bindText(view: TextView, text: CharSequence, style: MarkdownStyle) {
    view.setTextSize(TypedValue.COMPLEX_UNIT_PX, style.bodyPx)
    view.setTextColor(style.text); view.setLinkTextColor(style.link)
    if (view.tag !== text) { view.text = text; view.tag = text }
}

/**
 * A horizontally scrollable native text line. Compose owns the drag so a pager or a swipe
 * container cannot take a horizontal gesture away from an over-wide formula, table or code line.
 * The native view is measured with an unbounded width and keeps its own selection and spans.
 */
@Composable
private fun HorizontalText(text: CharSequence, style: MarkdownStyle, code: Boolean,
    modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState()) {
    AndroidView(
        modifier = modifier.fillMaxWidth().clipToBounds().horizontalScroll(scroll),
        factory = { context -> textView(context, style).apply {
            setHorizontallyScrolling(true)
            if (code) { typeface = Typeface.MONOSPACE; setLineSpacing(0f, 1.4f) }
            bindText(this, text, style)
        } },
        onReset = { view -> view.tag = null },
        update = { bindText(it, text, style) }
    )
}

@Composable
private fun CodeBlockView(block: MarkdownBlock, style: MarkdownStyle, modifier: Modifier) {
    val context = LocalContext.current
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(block.language.ifBlank { "代码" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                AppTextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("代码", block.text))
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("复制") }
            }
            HorizontalText(block.text, style, true, Modifier.padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun TableBlockView(block: MarkdownBlock, style: MarkdownStyle, modifier: Modifier) {
    val header = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f).toArgb()
    val line = MaterialTheme.colorScheme.outlineVariant.toArgb()
    val scroll = rememberScrollState()
    val tableKey = remember(block, style, header, line) { listOf(block, style, header, line) }
    AndroidView(
        modifier = modifier.fillMaxWidth().testTag("markdown-table").clipToBounds().horizontalScroll(scroll),
        factory = { context -> TableLayout(context) },
        onReset = { table -> table.tag = null },
        update = { table ->
            if (table.tag != tableKey) {
                table.removeAllViews()
                block.rows.forEachIndexed { index, row ->
                    val tableRow = TableRow(table.context)
                    if (index == 0) tableRow.setBackgroundColor(header)
                    row.forEachIndexed { column, cell ->
                        tableRow.addView(textView(table.context, style).apply {
                            text = cell
                            setHorizontallyScrolling(true)
                            gravity = block.alignment.getOrElse(column) { android.view.Gravity.LEFT }
                            setPadding((12 * style.density).roundToInt(), (10 * style.density).roundToInt(), (12 * style.density).roundToInt(), (10 * style.density).roundToInt())
                            minWidth = (88 * style.density).roundToInt()
                            if (index == 0) setTypeface(typeface, Typeface.BOLD)
                            background = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); setStroke(style.density.roundToInt().coerceAtLeast(1), line) }
                        }, TableRow.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    }
                    table.addView(tableRow)
                }
                table.tag = tableKey
            }
        }
    )
}
