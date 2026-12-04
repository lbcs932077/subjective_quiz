package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.text.style.LeadingMarginSpan
import android.text.style.ParagraphStyle
import android.util.LruCache
import io.noties.markwon.*
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.core.spans.BlockQuoteSpan
import io.noties.markwon.ext.latex.JLatexMathBlock
import io.noties.markwon.ext.latex.JLatexMathNode
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tasklist.TaskListPlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import org.commonmark.node.*
import org.commonmark.ext.gfm.tables.*
import ru.noties.jlatexmath.JLatexMathDrawable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class MarkdownKind { BODY, HEADING, LIST, QUOTE, FORMULA, TABLE, CODE, DIVIDER }
internal data class MarkdownMargin(val widthPx: Int, val quote: Boolean = false)
internal data class MarkdownBlock(
    val kind: MarkdownKind,
    val text: CharSequence = "",
    val language: String = "",
    val rows: List<List<CharSequence>> = emptyList(),
    val alignment: List<Int> = emptyList(),
    val children: List<MarkdownBlock> = emptyList(),
    val margins: List<MarkdownMargin> = emptyList()
)
internal data class MarkdownDocument(val blocks: List<MarkdownBlock>, val source: String)
internal data class MarkdownStyle(val bodyPx: Float, val density: Float, val text: Int, val link: Int, val subtle: Int)

/** Immutable render spans have no async callbacks or view references and can be rebound safely. */
internal class FormulaSpan(val formula: Drawable, val source: String, val display: Boolean = false) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            val font = paint.fontMetricsInt
            val height = max(formula.intrinsicHeight, font.descent - font.ascent)
            val center = (font.ascent + font.descent) / 2
            fm.ascent = center - height / 2; fm.descent = fm.ascent + height
            fm.top = fm.ascent; fm.bottom = fm.descent
        }
        return formula.intrinsicWidth
    }
    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val font = paint.fontMetricsInt
        val dy = y + (font.ascent + font.descent - formula.intrinsicHeight) / 2f
        canvas.save(); canvas.translate(x, dy); formula.draw(canvas); canvas.restore()
    }
}

/** A bounded renderer cache. Theme/font changes replace the renderer and release its drawables. */
internal class MarkdownRenderer(context: Context, val style: MarkdownStyle) {
    companion object {
        // JLatexMath uses unsynchronized static symbol/font caches; serialize across all font-size variants.
        private val texMutex = Mutex()
    }
    private val variants = LruCache<MarkdownStyle, MarkdownRenderer>(12)
    fun withStyle(context: Context, requested: MarkdownStyle): MarkdownRenderer =
        if (requested == style) this else synchronized(variants) {
            variants.get(requested)
                ?: MarkdownRenderer(context, requested).also { variants.put(requested, it) }
        }

    private val formulaCache = object : LruCache<String, Drawable>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Drawable) = (value.intrinsicWidth.toLong() * value.intrinsicHeight * 4).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
    }
    private val documents = object : LruCache<String, MarkdownDocument>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: MarkdownDocument): Int {
            fun texts(block: MarkdownBlock): List<CharSequence> = listOf(block.text) + block.rows.flatten() + block.children.flatMap(::texts)
            val texts = value.blocks.flatMap(::texts)
            val formulas = texts.flatMap { text -> (text as? Spanned)?.getSpans(0, text.length, FormulaSpan::class.java)?.map { it.formula }.orEmpty() }.distinct()
            val bytes = value.source.length * 4L + texts.sumOf { it.length * 2L } + formulas.sumOf { it.intrinsicWidth.toLong() * it.intrinsicHeight * 4L }
            return bytes.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        }
    }
    internal var parseCount = 0
        private set

    private fun formula(latex: String, display: Boolean): Drawable {
        require(latex.isNotBlank()) { "Formula is blank" }
        require(latex.length <= 12000) { "Formula is too large to render safely" }
        val key = "$display:$latex"
        // Unicode micro glyphs are unsupported or mapped to the wrong font slot.
        // Use the named math symbol, including when a unit is wrapped in \text{}.
        // Stored Markdown, FormulaSpan.source and copied source stay intact.
        return formulaCache.get(key) ?: JLatexMathDrawable.builder(formulaDrawingSource(latex))
            .textSize(style.bodyPx * if (display) 1.18f else 1.10f).color(style.text)
            .align(JLatexMathDrawable.ALIGN_LEFT).fitCanvas(false).build().also { built ->
                require(built.intrinsicWidth > 0 && built.intrinsicHeight > 0) { "Formula rendered empty" }
                formulaCache.put(key, built)
            }
    }
    private var renderingSource = ""
    private fun originalMath(latex: String, display: Boolean): String {
        val candidates = if (display) listOf("\\[$latex\\]", "$$\n$latex\n$$", "$$$latex$$")
            else listOf("\$$latex\$", "$$$latex$$", "\\($latex\\)")
        return candidates.firstOrNull { renderingSource.contains(it) } ?: candidates.first()
    }
    private val markwon: Markwon = Markwon.builder(context.applicationContext)
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(JLatexMathPlugin.create(style.bodyPx) { it.inlinesEnabled(true) })
        .usePlugin(TablePlugin.create(context.applicationContext))
        .usePlugin(TaskListPlugin.create(context.applicationContext))
        .usePlugin(StrikethroughPlugin.create())
        .usePlugin(object : AbstractMarkwonPlugin() {
            override fun configureTheme(builder: MarkwonTheme.Builder) {
                builder.blockMargin((style.bodyPx * 1.5f).roundToInt()).bulletWidth((4 * style.density).roundToInt())
                    .headingTextSizeMultipliers(floatArrayOf(26f / 16, 22f / 16, 20f / 16, 18f / 16, 1f, 1f))
                    .headingBreakHeight(0).linkColor(style.link).listItemColor(style.link)
                    .blockQuoteColor(style.link).blockQuoteWidth((3 * style.density).roundToInt())
                    .codeTextColor(style.text).codeBackgroundColor(style.subtle)
            }
            override fun configureVisitor(builder: MarkwonVisitor.Builder) {
                builder.on(SoftLineBreak::class.java) { visitor, _ -> visitor.forceNewLine() }
                // Preserve literal angle-bracket tokens like <int>, <stdio.h>, <T> instead of dropping them as raw HTML.
                builder.on(HtmlInline::class.java) { visitor, node -> visitor.builder().append(node.literal) }
                builder.on(HtmlBlock::class.java) { visitor, node ->
                    visitor.blockStart(node)
                    visitor.builder().append(node.literal.trimEnd('\n'))
                    visitor.blockEnd(node)
                }
                builder.on(JLatexMathNode::class.java) { visitor, node -> appendMath(visitor, node.latex(), false) }
                builder.on(JLatexMathBlock::class.java) { visitor, node ->
                    visitor.blockStart(node)
                    appendMath(visitor, node.latex(), true)
                    visitor.blockEnd(node)
                }
            }
            private fun appendMath(visitor: MarkwonVisitor, latex: String, display: Boolean) {
                // Invalid formulas remain readable; the visitor continues with the following nodes.
                val drawable = runCatching { formula(latex, display) }.getOrNull()
                if (drawable == null) visitor.builder().append(originalMath(latex, display))
                else visitor.builder().append(latex.replace('\n', ' '), FormulaSpan(drawable, latex, display))
            }
        }).build()

    // LruCache.get is synchronized; a title can reuse a finished render before its first frame.
    fun cachedDocument(source: String, availableWidth: Int): MarkdownDocument? = documents.get("$availableWidth:$source")

    suspend fun document(source: String, availableWidth: Int): MarkdownDocument = texMutex.withLock {
        val key = "$availableWidth:$source"
        documents.get(key)?.let { return@withLock it }
        coroutineContext.ensureActive()
        renderingSource = source
        try {
        val strong = StrongMarkdown.prepare(MathMarkdown.normalize(source))
        val root = markwon.parse(strong.source)
        strong.applyTo(root)
        parseCount++
        val blocks = renderChildren(root, availableWidth)
        coroutineContext.ensureActive()
        MarkdownDocument(blocks, source).also { documents.put(key, it) }
        } finally { renderingSource = "" }
    }

    private suspend fun renderChildren(parent: Node, width: Int): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        var node = parent.firstChild
        while (node != null) {
            coroutineContext.ensureActive()
            val current = node
            when (current) {
                is FencedCodeBlock -> blocks += MarkdownBlock(MarkdownKind.CODE, current.literal.removeSuffix("\n"), current.info.trim().substringBefore(' '))
                is IndentedCodeBlock -> blocks += MarkdownBlock(MarkdownKind.CODE, current.literal.removeSuffix("\n"))
                is ThematicBreak -> blocks += MarkdownBlock(MarkdownKind.DIVIDER)
                is TableBlock -> blocks += table(current)
                // Visitor block boundaries separate adjacent Markdown nodes, but should not
                // become empty lines inside a standalone equation's native TextView.
                is JLatexMathBlock -> addText(blocks, MarkdownKind.FORMULA, markwon.render(current))
                is BlockQuote -> {
                    // Keep the quote as an actual container. Wide equations scroll inside its
                    // continuous background/rule instead of becoming unrelated top-level cards.
                    val inset = (24 * style.density + style.bodyPx * 1.5f).roundToInt()
                    blocks += MarkdownBlock(MarkdownKind.QUOTE, children = renderChildren(current, (width - inset).coerceAtLeast(1)))
                }
                else -> {
                    val kind = when (current) { is Heading -> MarkdownKind.HEADING; is ListBlock -> MarkdownKind.LIST; else -> MarkdownKind.BODY }
                    val parts = splitMath(markwon.render(current), kind, width)
                    if (kind == MarkdownKind.LIST && parts.size > 1) blocks += MarkdownBlock(kind, children = parts)
                    else blocks += parts
                }
            }
            node = current.next
        }
        return blocks
    }

    private fun splitMath(rendered: Spanned, kind: MarkdownKind, width: Int): List<MarkdownBlock> {
        val blocks = mutableListOf<MarkdownBlock>()
        val promoted = rendered.getSpans(0, rendered.length, FormulaSpan::class.java)
            .filter { span ->
                val a = rendered.getSpanStart(span); val b = rendered.getSpanEnd(span)
                val indent = rendered.getSpans(a, b, LeadingMarginSpan::class.java).sumOf { it.getLeadingMargin(true) }
                span.display || span.formula.intrinsicWidth > (width - indent).coerceAtLeast(1)
            }.sortedBy { rendered.getSpanStart(it) }
        var start = 0
        promoted.forEach { span ->
            val a = rendered.getSpanStart(span); val b = rendered.getSpanEnd(span)
            if (a > start) addRenderedText(blocks, kind, rendered, start, a)
            val formulaText = SpannableStringBuilder(rendered.subSequence(a, b))
            val margins = rendered.getSpans(a, b, LeadingMarginSpan::class.java)
                .map { MarkdownMargin(it.getLeadingMargin(true), it is BlockQuoteSpan) }
            // Paragraph decorations belong to the container, not the horizontally moving text.
            formulaText.getSpans(0, formulaText.length, ParagraphStyle::class.java).forEach(formulaText::removeSpan)
            blocks += MarkdownBlock(MarkdownKind.FORMULA, formulaText, margins = margins)
            start = b
        }
        if (start < rendered.length) addRenderedText(blocks, kind, rendered, start, rendered.length)
        return blocks
    }

    private fun addRenderedText(blocks: MutableList<MarkdownBlock>, kind: MarkdownKind, rendered: Spanned, from: Int, until: Int) {
        val text = SpannableStringBuilder(rendered.subSequence(from, until))
        // A continuation after an extracted formula keeps its indentation without redrawing
        // the item's bullet/number/checkbox. New items beginning inside this slice keep theirs.
        text.getSpans(0, text.length, LeadingMarginSpan::class.java).forEach { span ->
            if (span !is BlockQuoteSpan && rendered.getSpanStart(span) < from) {
                val a = text.getSpanStart(span); val b = text.getSpanEnd(span); val flags = text.getSpanFlags(span)
                text.removeSpan(span)
                text.setSpan(LeadingMarginSpan.Standard(span.getLeadingMargin(false)), a, b, flags)
            }
        }
        addText(blocks, kind, text)
    }

    private fun addText(blocks: MutableList<MarkdownBlock>, kind: MarkdownKind, value: CharSequence) {
        var start = 0; var end = value.length
        while (start < end && value[start] == '\n') start++
        while (end > start && value[end - 1] == '\n') end--
        if (end > start) blocks += MarkdownBlock(kind, value.subSequence(start, end))
    }

    private fun table(node: TableBlock): MarkdownBlock {
        val rows = mutableListOf<List<CharSequence>>()
        val alignments = mutableListOf<Int>()
        fun visit(parent: Node) {
            var child = parent.firstChild
            while (child != null) {
                if (child is TableRow) {
                    val cells = mutableListOf<CharSequence>()
                    var cell = child.firstChild
                    while (cell != null) {
                        val content = SpannableStringBuilder()
                        var inline = cell.firstChild
                        while (inline != null) { content.append(markwon.render(inline)); inline = inline.next }
                        cells += content
                        if (rows.isEmpty()) alignments += when ((cell as? TableCell)?.alignment) {
                            TableCell.Alignment.CENTER -> android.view.Gravity.CENTER_HORIZONTAL
                            TableCell.Alignment.RIGHT -> android.view.Gravity.RIGHT
                            else -> android.view.Gravity.LEFT
                        }
                        cell = cell.next
                    }
                    rows += cells
                } else visit(child)
                child = child.next
            }
        }
        visit(node)
        return MarkdownBlock(MarkdownKind.TABLE, rows = rows, alignment = alignments)
    }
}
