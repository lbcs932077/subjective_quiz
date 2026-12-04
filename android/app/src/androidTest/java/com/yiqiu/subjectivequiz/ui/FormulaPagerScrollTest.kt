@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.yiqiu.subjectivequiz.ui

import android.graphics.Rect
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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

/** A wide equation inside a knowledge pager must scroll itself instead of flipping the page. */
@RunWith(AndroidJUnit4::class)
class FormulaPagerScrollTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) { node.refresh(); result += node; for (i in 0 until node.childCount) walk(node.getChild(i)) }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun waitNode(description: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12000
        do {
            nodes().firstOrNull { it.isVisibleToUser && predicate(it) }?.let { return it }
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Missing $description")
    }

    private fun tag(name: String) = waitNode(name) { it.viewIdResourceName == name }
    private fun text(label: String) = waitNode(label) { it.text?.toString() == label }
    private fun visible(label: String) = nodes().any { it.isVisibleToUser && it.text?.toString() == label }

    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    private fun formulaTextViews(root: View): List<android.widget.TextView> =
        all(root).filterIsInstance<android.widget.TextView>().filter { view ->
            (view.text as? Spanned)?.getSpans(0, view.text.length, FormulaSpan::class.java)?.isNotEmpty() == true
        }

    private fun swipe(bounds: Rect, distance: Float) {
        val screenWidth = instrumentation.targetContext.resources.displayMetrics.widthPixels
        val down = SystemClock.uptimeMillis()
        val x = minOf(bounds.left + bounds.width() * .8f, screenWidth * .86f)
        val y = bounds.centerY().toFloat()
        fun event(action: Int, ex: Float) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, ex.coerceAtLeast(0f), y, 0)
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(e, true)) } finally { e.recycle() }
        }
        event(MotionEvent.ACTION_DOWN, x)
        for (step in 1..16) { event(MotionEvent.ACTION_MOVE, x - distance * step / 16); SystemClock.sleep(16) }
        event(MotionEvent.ACTION_UP, x - distance)
        instrumentation.waitForIdleSync(); SystemClock.sleep(600)
    }

    @Test fun wideFormulaScrollsInsteadOfTurningTheKnowledgePage() {
        val latex = (1..25).joinToString("+") { "x_{$it}" } + " > 0"
        val source = "第一段正文\n\n\\[\n$latex\n\\]\n\n公式后正文"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                HorizontalPager(state = rememberPagerState { 2 }, modifier = Modifier.fillMaxSize()
                    .semantics { testTagsAsResourceId = true }) { page ->
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("第 ${page + 1} 页", style = MaterialTheme.typography.titleMedium)
                        MarkdownContent(if (page == 0) source else "第二页正文")
                    }
                }
            } } }
            text("第一段正文")
            val formula = tag("markdown-formula")
            val formulaBounds = Rect().also(formula::getBoundsInScreen)
            var captured: android.widget.TextView? = null
            scenario.onActivity { activity -> captured = formulaTextViews(activity.window.decorView).single() }
            val formulaView = requireNotNull(captured)
            assertTrue("The equation must be wider than its viewport", formulaView.width > formulaBounds.width())
            val before = IntArray(2).also { formulaView.getLocationOnScreen(it) }
            swipe(formulaBounds, formulaBounds.width() * .6f)
            val after = IntArray(2).also { formulaView.getLocationOnScreen(it) }
            assertTrue("Swiping the equation scrolls it left", after[0] < before[0])
            assertTrue("Swiping the equation must not turn the page", visible("第 1 页"))
            assertFalse(visible("第 2 页"))
            // Ordinary body text keeps paging: the fix must not disable the pager itself.
            val body = Rect().also { text("第一段正文").getBoundsInScreen(it) }
            swipe(body, body.width() * .7f)
            assertTrue("Swiping ordinary text still turns the page", visible("第 2 页"))
        }
    }
}
