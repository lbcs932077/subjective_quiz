@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.yiqiu.subjectivequiz.ui

import android.graphics.Rect
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownQuoteLayoutTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo?) {
            if (node != null) { node.refresh(); result += node; for (i in 0 until node.childCount) visit(node.getChild(i)) }
        }
        visit(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun waitForText(text: String) {
        val deadline = SystemClock.uptimeMillis() + 12000
        do {
            if (nodes().any { it.text?.toString() == text }) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Missing rendered text: $text")
    }

    private fun bounds(tag: String): Rect = Rect().also { rect ->
        val node = nodes().firstOrNull { it.viewIdResourceName == tag } ?: error("Missing Markdown tag: $tag")
        node.getBoundsInScreen(rect)
    }

    private fun nativeViews(root: View): List<View> = buildList {
        add(root)
        if (root is ViewGroup) for (index in 0 until root.childCount) addAll(nativeViews(root.getChildAt(index)))
    }

    private fun formulaTextView(root: View): TextView = nativeViews(root).filterIsInstance<TextView>().single {
        (it.text as? Spanned)?.getSpans(0, it.text.length, FormulaSpan::class.java)?.isNotEmpty() == true
    }

    private fun swipe(bounds: Rect, distance: Float) {
        val screenWidth = instrumentation.targetContext.resources.displayMetrics.widthPixels
        val start = SystemClock.uptimeMillis()
        val x = minOf(bounds.left + bounds.width() * .8f, screenWidth * .86f)
        val y = bounds.centerY().toFloat()
        fun event(action: Int, ex: Float) {
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, ex.coerceAtLeast(0f), y, 0)
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(e, true)) } finally { e.recycle() }
        }
        event(MotionEvent.ACTION_DOWN, x)
        for (step in 1..16) { event(MotionEvent.ACTION_MOVE, x - distance * step / 16); SystemClock.sleep(16) }
        event(MotionEvent.ACTION_UP, x - distance)
        instrumentation.waitForIdleSync(); SystemClock.sleep(500)
    }

    @Test fun wideEquationScrollsLocallyInsideContinuousQuote() {
        val latex = (1..25).joinToString("+") { "x_{$it}" } + " > 0"
        val source = "> 前文\n> \\[\n> $latex\n> \\]\n> 后文\n\n引用外"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                AppTheme { Box(Modifier.width(300.dp).semantics { testTagsAsResourceId = true }) { MarkdownContent(source) } }
            } }
            waitForText("引用外")
            instrumentation.waitForIdleSync()
            val quote = bounds("markdown-quote")
            val formula = bounds("markdown-formula")
            assertTrue("The complete equation must remain inside the quote surface", quote.contains(formula))
            val before = Rect().also { nodes().first { it.text?.toString() == "前文" }.getBoundsInScreen(it) }
            val after = Rect().also { nodes().first { it.text?.toString() == "后文" }.getBoundsInScreen(it) }
            assertTrue(quote.contains(before))
            assertTrue(quote.contains(after))
            assertTrue(before.bottom <= formula.top)
            assertTrue(formula.bottom <= after.top)
            var captured: TextView? = null
            scenario.onActivity { activity ->
                val view = formulaTextView(activity.window.decorView)
                captured = view
                assertEquals("Block boundaries must not add empty lines below a standalone equation", 1, view.layout.lineCount)
                val span = (view.text as Spanned).getSpans(0, view.text.length, FormulaSpan::class.java).single()
                assertEquals(latex, span.source.trim())
                assertTrue("The full formula width must be preserved", view.width > formula.width())
            }
            val text = requireNotNull(captured)
            val originalSize = text.textSize
            val beforeScroll = IntArray(2).also { text.getLocationOnScreen(it) }
            swipe(formula, formula.width() * .6f)
            val afterScroll = IntArray(2).also { text.getLocationOnScreen(it) }
            assertTrue("Only the equation should scroll horizontally", afterScroll[0] < beforeScroll[0])
            assertEquals(originalSize, text.textSize, 0f)
            assertEquals(quote, bounds("markdown-quote"))
        }
    }
}
