@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.yiqiu.subjectivequiz.ui

import android.content.ClipboardManager
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import io.noties.markwon.core.spans.HeadingSpan
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TitleMarkdownRenderingTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun children(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { children(view.getChildAt(it)) } else emptyList()

    private fun waitFor(scenario: ActivityScenario<MainActivity>, predicate: (List<View>) -> Boolean): List<View> {
        val end = android.os.SystemClock.uptimeMillis() + 12000
        do {
            instrumentation.waitForIdleSync()
            var views = emptyList<View>(); var ready = false
            scenario.onActivity { activity -> views = children(activity.window.decorView); ready = predicate(views) }
            if (ready) return views
            android.os.SystemClock.sleep(60)
        } while (android.os.SystemClock.uptimeMillis() < end)
        error("Title did not finish rendering")
    }
    private fun spans(view: TextView): List<FormulaSpan> =
        (view.text as? Spanned)?.getSpans(0, view.text.length, FormulaSpan::class.java)?.toList().orEmpty()

    private fun swipe(startX: Float, startY: Float, distance: Float) {
        val down = android.os.SystemClock.uptimeMillis()
        for (step in 0..16) {
            val action = when (step) { 0 -> android.view.MotionEvent.ACTION_DOWN
                16 -> android.view.MotionEvent.ACTION_UP
                else -> android.view.MotionEvent.ACTION_MOVE }
            val event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action,
                (startX - distance * step / 16).coerceAtLeast(0f), startY, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            android.os.SystemClock.sleep(16)
        }
        instrumentation.waitForIdleSync(); android.os.SystemClock.sleep(500)
    }

    @Test fun screenshotTitleIsInlineAndConsistentAcrossDetailsCardsAndChips() {
        val source = "**(x,y)\\notin B\\times D** 翻译"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("知识详情")
                    MarkdownTitle(source, style = MaterialTheme.typography.headlineSmall)
                    Text("知识列表")
                    MarkdownTitle(source)
                    Text("题面标签")
                    KnowledgeTagTitle(source)
                    Text("选择知识点")
                    InputChip(selected = true, onClick = {}, label = { KnowledgeTagTitle(source) })
                }
            } } }
            val views = waitFor(scenario) { all -> all.filterIsInstance<TextView>().count { spans(it).isNotEmpty() } == 4 }
            scenario.onActivity {
                val titles = views.filterIsInstance<TextView>().filter { spans(it).isNotEmpty() }
                assertEquals(4, titles.size)
                titles.forEach { title ->
                    assertEquals(listOf("(x,y)\\notin B\\times D"), spans(title).map { it.source })
                    assertTrue(title.text.toString().endsWith(" 翻译"))
                    assertFalse(title.text.toString().contains("**"))
                    assertTrue(title.isTextSelectable)
                    val text = title.text as Spanned
                    assertTrue(text.getSpans(0, text.length, HeadingSpan::class.java).isEmpty())
                }
                assertTrue(views.none { it.tag == "markdown-formula" })
            }
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            if (bitmap != null) {
                val context = instrumentation.targetContext
                File(context.getExternalFilesDir(null), "qa-title-bare-tex.png").outputStream().use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
        }
    }

    @Test fun wideTitleScrollsLocallyAndCopiesTheAuthoredSource() {
        val source = "# **(" + (1..35).joinToString("+") { "x_{$it}" } + ")\\notin A** 翻译"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxSize().padding(top = 160.dp)) {
                    Box(Modifier.width(140.dp).padding(4.dp)) { MarkdownTitle(source) }
                }
            } } }
            val views = waitFor(scenario) { all -> all.filterIsInstance<TextView>().any {
                it.width > 0 && spans(it).isNotEmpty() && it.text.toString().endsWith("翻译")
            } }
            var captured: TextView? = null
            var start = IntArray(2)
            scenario.onActivity {
                val density = it.resources.displayMetrics.density
                val title = views.filterIsInstance<TextView>().single { text ->
                    spans(text).isNotEmpty() && text.text.toString().endsWith("翻译")
                }
                captured = title
                assertTrue(title.isTextSelectable)
                assertTrue("The title keeps its intrinsic width", title.width > (140 * density).toInt())
                assertFalse(title.text.toString().contains("**"))
                assertFalse(title.text.toString().startsWith("#"))
                start = IntArray(2).also { position -> title.getLocationOnScreen(position) }
            }
            val title = requireNotNull(captured)
            val location = IntArray(2).also { title.getLocationOnScreen(it) }
            val density = instrumentation.targetContext.resources.displayMetrics.density
            swipe((4 + 140 * .85f) * density, location[1] + title.height * .5f, 60 * density)
            val end = IntArray(2)
            scenario.onActivity { title.getLocationOnScreen(end) }
            assertTrue("The wide title must scroll inside its own viewport", end[0] < start[0])
            scenario.onActivity {
                val menu = PopupMenu(it, title).menu
                val callback = requireNotNull(title.customSelectionActionModeCallback)
                assertTrue(callback.onCreateActionMode(null, menu))
                val copy = (0 until menu.size()).map { i -> menu.getItem(i) }.single { item -> item.title == "复制标题源码" }
                assertTrue(callback.onActionItemClicked(null, copy))
                val copied = it.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
                assertEquals(source, copied)
            }
        }
    }

    @Test fun unknownCommandIsReadableInsteadOfBecomingAnInferredFormula() {
        val source = "x\\unknown A 翻译"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { MarkdownTitle(source) } } }
            val views = waitFor(scenario) { all -> all.filterIsInstance<TextView>().any { it.text.toString() == source } }
            scenario.onActivity { assertTrue(views.filterIsInstance<TextView>().filter { it.text.toString() == source }.all { spans(it).isEmpty() }) }
        }
    }

    @Test fun nativeTitleRebindsAsyncMarkdownAndKeepsTheLatestSourceCopy() {
        var source by mutableStateOf("**定义**")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { MarkdownTitle(source) } } }
            waitFor(scenario) { all -> all.filterIsInstance<TextView>().any { it.text.toString() == "定义" } }
            scenario.onActivity { source = "# **新定义**" }
            val views = waitFor(scenario) { all -> all.filterIsInstance<TextView>().any { it.text.toString() == "新定义" } }
            scenario.onActivity { activity ->
                val title = views.filterIsInstance<TextView>().single { it.text.toString() == "新定义" }
                val menu = PopupMenu(activity, title).menu
                val callback = requireNotNull(title.customSelectionActionModeCallback)
                callback.onCreateActionMode(null, menu)
                val copy = (0 until menu.size()).map { menu.getItem(it) }.single { it.title == "复制标题源码" }
                callback.onActionItemClicked(null, copy)
                assertEquals(source, activity.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString())
            }
        }
    }

    @Test fun angleBracketsBlankFormulaAndConcurrentFourSizesNeverRenderBlank() {
        val angleOnly = "<stdio.h> "
        val angleMixed = "vector<int> 与 **<T>**"
        val blankMath = "\$ \$"
        val concurrentMath = "**\\alpha + \\beta \\in \\mathbb{R}**"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MarkdownTitle(angleOnly, identity = "a1")
                    MarkdownTitle(angleMixed, identity = "a2")
                    MarkdownTitle(blankMath, identity = "a3")
                    MarkdownTitle(concurrentMath, style = MaterialTheme.typography.headlineSmall, identity = "c1")
                    MarkdownTitle(concurrentMath, style = MaterialTheme.typography.titleMedium, identity = "c2")
                    MarkdownTitle(concurrentMath, style = MaterialTheme.typography.titleSmall, identity = "c3")
                    MarkdownTitle(concurrentMath, style = MaterialTheme.typography.labelMedium, identity = "c4")
                }
            } } }
            val views = waitFor(scenario) { all ->
                val tvs = all.filterIsInstance<TextView>()
                tvs.any { it.text.toString().contains("<stdio.h>") && it.height > 0 } &&
                    tvs.any { it.text.toString().contains("vector<int>") && it.text.toString().contains("<T>") && it.height > 0 } &&
                    tvs.any { it.text.toString().isNotBlank() && it.text.toString().contains("$") && it.height > 0 } &&
                    tvs.count { spans(it).isNotEmpty() && it.height > 0 } == 4
            }
            scenario.onActivity {
                val rendered = views.filterIsInstance<TextView>().filter { it.height > 0 }
                assertTrue(rendered.any { it.text.toString().contains("<stdio.h>") })
                assertTrue(rendered.any { it.text.toString().contains("vector<int>") && it.text.toString().contains("<T>") })
                assertEquals(4, rendered.count { spans(it).isNotEmpty() })
            }
        }
    }
}
