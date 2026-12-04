@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import com.yiqiu.subjectivequiz.model.KnowledgeEntry
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.state.StorageNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KnowledgeReviewSwipeUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private lateinit var repo: QuizRepository
    private lateinit var first: KnowledgeEntry
    private lateinit var second: KnowledgeEntry

    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
        val subject = repo.createBasicSubject("滑动复习")
        val chapter = repo.createSubjectChapter(subject.id, "1", "基础")
        val section = repo.createSection(chapter.id, "1.1", "概念")
        first = repo.createKnowledge(section.libraryId, "第一条知识", "第一条正文", sectionId = section.id)
        second = repo.createKnowledge(section.libraryId, "第二条知识", "第二条正文", sectionId = section.id)
    }

    @Composable private fun Scene() {
        AppTheme {
            GlassScene(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                KnowledgeReviewScreen(repo, {}, {})
            }
        }
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) {
                node.refresh(); result += node
                for (i in 0 until node.childCount) walk(node.getChild(i))
            }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun node(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 12000
        do {
            nodes().firstOrNull {
                it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label || it.viewIdResourceName == label)
            }?.let { return it }
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Missing $label")
    }

    private fun visible(label: String) = nodes().any { it.isVisibleToUser && it.text?.toString() == label }

    private fun click(label: String) {
        var target = node(label)
        while (!target.isClickable) target = target.parent ?: error("Not clickable: $label")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync(); SystemClock.sleep(350)
    }

    private fun swipe(bounds: Rect, left: Boolean, fraction: Float = .7f) {
        val startX = if (left) bounds.left + bounds.width() * .82f else bounds.left + bounds.width() * .18f
        val distance = bounds.width() * fraction * if (left) -1f else 1f
        val y = bounds.centerY().toFloat()
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, x: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.coerceIn(0f, context.resources.displayMetrics.widthPixels.toFloat()), y, 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        event(MotionEvent.ACTION_DOWN, startX)
        for (step in 1..18) {
            event(MotionEvent.ACTION_MOVE, startX + distance * step / 18)
            SystemClock.sleep(16)
        }
        event(MotionEvent.ACTION_UP, startX + distance)
        instrumentation.waitForIdleSync(); SystemClock.sleep(650)
    }

    private fun swipe(label: String, left: Boolean) = swipe(Rect().also(node(label)::getBoundsInScreen), left)

    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    @Test fun ordinaryReviewSwipesBothWaysAndKeepsSavedProgress() {
        repo.startKnowledgeReview(listOf(first.id, second.id), false, "滑动测试")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { Scene() } }
            node(first.title)
            swipe(first.title, left = false)
            assertEquals(0, repo.knowledgeReview!!.index)

            swipe(first.title, left = true)
            node(second.title)
            assertEquals(1, repo.knowledgeReview!!.index)
            assertEquals(1, repo.dailyActivityBreakdown().values.sumOf { it.knowledgeReviewed })
        }
        assertEquals(1, QuizRepository(context).knowledgeReview!!.index)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { Scene() } }
            node(second.title)
            assertEquals(1, repo.knowledgeReview!!.index)
            swipe(second.title, left = false)
            node(first.title)
            assertEquals(0, repo.knowledgeReview!!.index)

            click("下一条")
            node(second.title)
            assertEquals(1, repo.dailyActivityBreakdown().values.sumOf { it.knowledgeReviewed })
            click("完成复习")
            node("知识复习完成")
        }
    }

    @Test fun formulaKeepsItsOwnHorizontalScrollWhileBodySwipesTheReview() {
        val latex = (1..25).joinToString("+") { "x_{$it}" }
        val formula = repo.createKnowledge(first.libraryId, "公式知识", "公式前正文\n\n\\[\n$latex\n\\]\n\n公式后正文", sectionId = first.sectionId)
        repo.startKnowledgeReview(listOf(formula.id, second.id), false, "公式滑动")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { Scene() } }
            node(formula.title)
            val formulaBounds = Rect().also(node("markdown-formula")::getBoundsInScreen)
            var captured: android.widget.TextView? = null
            scenario.onActivity { activity ->
                captured = all(activity.window.decorView).filterIsInstance<android.widget.TextView>().single { view ->
                    (view.text as? Spanned)?.getSpans(0, view.text.length, FormulaSpan::class.java)?.isNotEmpty() == true
                }
            }
            val view = requireNotNull(captured)
            val before = IntArray(2).also(view::getLocationOnScreen)
            swipe(formulaBounds, left = true, fraction = .55f)
            val after = IntArray(2).also(view::getLocationOnScreen)
            assertTrue(after[0] < before[0])
            assertEquals(0, repo.knowledgeReview!!.index)
            assertFalse(visible(second.title))

            swipe(formula.title, left = true)
            node(second.title)
            assertEquals(1, repo.knowledgeReview!!.index)
        }
    }

    @Test fun endlessReviewOnlyAdvancesOnLeftSwipe() {
        repo.startKnowledgeReview(listOf(first.id, second.id), false, "无尽滑动", endless = true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { Scene() } }
            val before = repo.knowledgeReview!!.let { it.ids[it.index] }
            swipe(repo.knowledge.first { it.id == before }.title, left = true)
            assertEquals(1, repo.knowledgeReview!!.reviewedCount)
            val after = repo.knowledgeReview!!.let { it.ids[it.index] }
            assertNotEquals(before, after)
            swipe(repo.knowledge.first { it.id == after }.title, left = false)
            assertEquals(1, repo.knowledgeReview!!.reviewedCount)
        }
    }
}
