@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.ActionMode
import android.widget.EditText
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/** Keep the real text view as the origin of Android's floating edit menu. */
internal class KnowledgeNameInput(context: Context) : EditText(context) {
    var applyingState = false
    var onCaretRectangle: ((android.graphics.Rect) -> Unit)? = null
    private var caretGeneration = 0

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        if (isFocused) requestCaretVisibility()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) requestCaretVisibility()
    }

    fun requestCaretVisibility() {
        if (!isFocused || applyingState) return
        val generation = ++caretGeneration
        postOnAnimation {
            if (generation != caretGeneration || !isFocused || !isAttachedToWindow) return@postOnAnimation
            val at = selectionEnd.coerceIn(0, text.length)
            // Keep the native four-line viewport in sync before translating its
            // cursor into the surrounding Compose scroll container.
            bringPointIntoView(at)
            postOnAnimation publish@ {
                if (generation != caretGeneration || !isFocused || !isAttachedToWindow) return@publish
                val measured = layout ?: return@publish
                val caret = selectionEnd.coerceIn(0, text.length)
                val line = measured.getLineForOffset(caret)
                val x = measured.getPrimaryHorizontal(caret) + totalPaddingLeft - scrollX
                val top = measured.getLineTop(line) + totalPaddingTop - scrollY
                val bottom = measured.getLineBottom(line) + totalPaddingTop - scrollY
                val margin = (12 * resources.displayMetrics.density).toInt()
                onCaretRectangle?.invoke(android.graphics.Rect(x.toInt(), top - margin, x.toInt() + 2, bottom + margin))
            }
        }
    }
    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? {
        val decor = rootView as? android.view.ViewGroup
        if (type == ActionMode.TYPE_FLOATING && decor != null && decor !== this.parent) {
            return decor.startActionModeForChild(this, callback, type) ?: super.startActionMode(callback, type)
        }
        return super.startActionMode(callback, type)
    }
}

@Composable
internal fun KnowledgeTitleEditor(value: String, onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier, isError: Boolean = false, supportingText: String? = null) {
    val onChange by rememberUpdatedState(onValueChange)
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val textPx = with(density) { 16.sp.toPx() }
    val caretRequester = remember { BringIntoViewRequester() }
    var nativeInput by remember { mutableStateOf<KnowledgeNameInput?>(null) }
    var caretRectangle by remember { mutableStateOf<android.graphics.Rect?>(null) }
    var caretRevision by remember { mutableIntStateOf(0) }
    val imeBottom = WindowInsets.ime.getBottom(density)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, imeBottom, density.fontScale) {
        if (focused) { withFrameNanos { }; nativeInput?.requestCaretVisibility() }
    }
    LaunchedEffect(focused, caretRevision, imeBottom) {
        if (focused) {
            withFrameNanos { }
            caretRectangle?.let { rect -> caretRequester.bringIntoView(androidx.compose.ui.geometry.Rect(
                rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())) }
        }
    }
    DisposableEffect(Unit) {
        // The AndroidView is created during apply. Re-keying this effect when
        // factory publishes it can dispose the first effect after the callback
        // was installed, silently disconnecting all later caret updates.
        onDispose { nativeInput?.onCaretRectangle = null }
    }
    val border by androidx.compose.animation.animateColorAsState(
        if (isError) scheme.error else if (focused) scheme.primary else scheme.outlineVariant,
        androidx.compose.animation.core.tween(LocalEffects.current.duration(AppMotion.state)), label = "标题边框"
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("知识点名称", style = MaterialTheme.typography.labelMedium, color = if (isError) scheme.error else if (focused) scheme.primary else scheme.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(16.dp), color = scheme.surface,
            border = BorderStroke(if (focused) 1.8.dp else 1.dp, border)) {
            AndroidView(modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 4.dp).bringIntoViewRequester(caretRequester),
                factory = { context -> KnowledgeNameInput(context).apply {
                    nativeInput = this
                    onCaretRectangle = { rect -> caretRectangle = rect; caretRevision++ }
                    // The persisted Compose/repository draft owns text restoration.
                    isSaveEnabled = false
                    background = null
                    val caretPadding = (12 * resources.displayMetrics.density).toInt()
                    setPadding(0, caretPadding, 0, caretPadding)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    minLines = 1; maxLines = 4
                    hint = "填写名称，支持 Markdown"
                    contentDescription = "知识点名称"
                    setOnFocusChangeListener { _, hasFocus -> focused = hasFocus; if (hasFocus) requestCaretVisibility() }
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                            if (!applyingState) { onChange(s?.toString().orEmpty()); requestCaretVisibility() }
                        }
                        override fun afterTextChanged(s: Editable?) {}
                    })
                } }, update = { view ->
                    view.setTextColor(scheme.onSurface.toArgb())
                    view.setHintTextColor(scheme.onSurfaceVariant.toArgb())
                    view.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx)
                    if (view.text.toString() != value) {
                        val selection = view.selectionStart.coerceAtLeast(0).coerceAtMost(value.length)
                        view.applyingState = true
                        try { view.setText(value); view.setSelection(selection) }
                        finally { view.applyingState = false }
                        view.requestCaretVisibility()
                    }
                })
        }
        supportingText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (isError) scheme.error else scheme.onSurfaceVariant) }
    }
}
