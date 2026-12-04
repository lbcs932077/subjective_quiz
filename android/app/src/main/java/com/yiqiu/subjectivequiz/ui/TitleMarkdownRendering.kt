package com.yiqiu.subjectivequiz.ui

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.SpannedString
import android.text.style.ParagraphStyle
import android.text.style.TypefaceSpan
import io.noties.markwon.core.spans.HeadingSpan

/** Keep the title itself as the origin of floating native selection inside knowledge sheets. */
internal class KnowledgeTitleTextView(context: android.content.Context) : android.widget.TextView(context) {
    private var titleBinding: List<Any?>? = null

    fun resetForReuse() {
        titleBinding = null
        scrollTo(0, 0)
    }

    /** Reflow the selectable layout as one transaction, including font and viewport changes. */
    fun bindTitle(rendered: CharSequence, style: MarkdownStyle, weight: Int, viewport: Int?, source: String, fillWidth: Boolean = viewport != null) {
        val desiredWidth = if (fillWidth && viewport != null) android.view.ViewGroup.LayoutParams.MATCH_PARENT else android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        val currentLp = layoutParams
        if (currentLp == null || currentLp.width != desiredWidth || currentLp.height != android.view.ViewGroup.LayoutParams.WRAP_CONTENT) {
            layoutParams = android.view.ViewGroup.LayoutParams(desiredWidth, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val binding = listOf(rendered, style, weight, viewport, source, fillWidth)
        if (titleBinding == binding && !text.isNullOrEmpty()) {
            if (scrollX != 0 || scrollY != 0) scrollTo(0, 0)
            return
        }
        titleBinding = binding
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, style.bodyPx)
        setTextColor(style.text)
        setLinkTextColor(style.link)
        typeface = if (android.os.Build.VERSION.SDK_INT >= 28)
            android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, weight, false)
        else android.graphics.Typeface.create(if (weight >= 500) "sans-serif-medium" else "sans-serif",
            if (weight >= 700) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
        maxLines = Int.MAX_VALUE
        maxWidth = viewport?.coerceAtLeast(1) ?: Int.MAX_VALUE
        setHorizontallyScrolling(viewport == null)
        // TextView owns a private, freshly laid out buffer. Renderer cache spans must never
        // become the mutable layout/selection buffer of more than one native title view.
        setText(if (rendered is Spanned) SpannedString(rendered) else rendered.toString(), BufferType.SPANNABLE)
        scrollTo(0, 0)
        requestLayout()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!text.isNullOrEmpty()) {
            scrollTo(0, 0)
            invalidate()
            if (layout == null || width == 0 || height == 0) {
                post { if (isAttachedToWindow) { requestLayout(); invalidate() } }
            }
        }
    }

    override fun onDetachedFromWindow() {
        titleBinding = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && !text.isNullOrEmpty()) invalidate()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == android.view.View.VISIBLE && !text.isNullOrEmpty()) invalidate()
    }

    override fun startActionMode(callback: android.view.ActionMode.Callback, type: Int): android.view.ActionMode? {
        val decor = rootView as? android.view.ViewGroup
        if (type == android.view.ActionMode.TYPE_FLOATING && decor != null && decor !== parent) {
            return decor.startActionModeForChild(this, callback, type) ?: super.startActionMode(callback, type)
        }
        return super.startActionMode(callback, type)
    }
}

/** Titles share body parsing, but have one inline native selection/layout instead of body cards. */
internal fun titleSpans(document: MarkdownDocument, prepared: TitleMarkdown.Prepared): CharSequence {
    val result = SpannableStringBuilder()
    fun appendBlock(block: MarkdownBlock) {
        when {
            block.children.isNotEmpty() -> block.children.forEach(::appendBlock)
            block.rows.isNotEmpty() -> block.rows.forEach { row -> row.forEach { cell ->
                if (result.isNotEmpty()) result.append(' ')
                result.append(cell)
            } }
            block.text.isNotEmpty() -> {
                if (result.isNotEmpty()) result.append(' ')
                val start = result.length
                result.append(block.text)
                if (block.kind == MarkdownKind.CODE) result.setSpan(TypefaceSpan("monospace"), start, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }
    document.blocks.forEach(::appendBlock)
    if (result.isBlank() && prepared.source.isNotBlank()) {
        result.clear()
        result.append(prepared.source)
    }
    result.getSpans(0, result.length, ParagraphStyle::class.java).forEach(result::removeSpan)
    result.getSpans(0, result.length, HeadingSpan::class.java).forEach(result::removeSpan)
    // If a guessed legacy formula fails TeX rendering, show its actual source, without
    // the display adapter's synthetic delimiters. Successful FormulaSpans remain intact.
    prepared.inferred.forEach { latex ->
        listOf("\\($latex\\)", "$$$latex$$", "\$$latex\$").forEach { fallback ->
            var at = result.indexOf(fallback)
            while (at >= 0) {
                val end = at + fallback.length
                val nextFrom = if (result.getSpans(at, end, FormulaSpan::class.java).isEmpty()) {
                    result.replace(at, end, latex)
                    at + latex.length
                } else end
                at = result.indexOf(fallback, nextFrom)
            }
        }
    }
    return SpannedString(result)
}

internal fun titleHasWideFormula(text: CharSequence, width: Int): Boolean =
    (text as? Spanned)?.getSpans(0, text.length, FormulaSpan::class.java)
        ?.any { it.formula.intrinsicWidth > width } == true
