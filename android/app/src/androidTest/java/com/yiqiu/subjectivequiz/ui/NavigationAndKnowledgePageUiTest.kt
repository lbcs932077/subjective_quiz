package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.state.StorageNames
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAndKnowledgePageUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private lateinit var repo: QuizRepository

    @Before
    fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
        val subject = repo.createBasicSubject("数据结构")
        val chapter = repo.createSubjectChapter(subject.id, "3", "栈与队列")
        val section = repo.createSection(chapter.id, "3.2", "循环队列")
        val prereq = repo.createKnowledge(chapter.libraryId, "顺序存储基础", "利用一组地址连续的存储单元依次存放元素。", sectionId = section.id)
        for (i in 1..14) {
            repo.createKnowledge(
                libraryId = chapter.libraryId,
                title = "循环队列要点 $i",
                markdown = "队空条件 front == rear；队满条件 (rear + 1) % MAXSIZE == front。",
                sectionId = section.id,
                prerequisiteIds = if (i == 1) listOf(prereq.id) else emptyList()
            )
        }
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) {
                node.refresh()
                result += node
                for (i in 0 until node.childCount) walk(node.getChild(i))
            }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun visible(label: String) = nodes().any {
        it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
    }

    private fun await(label: String) {
        val end = SystemClock.uptimeMillis() + 12000
        do {
            instrumentation.waitForIdleSync()
            if (visible(label)) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < end)
        error("Timed out waiting for '$label'; visible=" + nodes().filter { it.isVisibleToUser }.map { "${it.text}/${it.contentDescription}" })
    }

    private fun findNode(label: String): AccessibilityNodeInfo {
        await(label)
        return nodes().first {
            it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
        }
    }

    private fun click(label: String) {
        var target = findNode(label)
        while (!target.isClickable) target = target.parent ?: error("Cannot click $label")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
        SystemClock.sleep(300)
    }

    private fun verticalDrag(startX: Float, startY: Float, deltaY: Float) {
        val downTime = SystemClock.uptimeMillis()
        val maxH = context.resources.displayMetrics.heightPixels.toFloat() - 2f
        fun inject(action: Int, y: Float) {
            val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, startX, y.coerceIn(2f, maxH), 0)
            ev.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                instrumentation.uiAutomation.injectInputEvent(ev, true)
            } finally {
                ev.recycle()
            }
        }
        inject(MotionEvent.ACTION_DOWN, startY)
        for (step in 1..14) {
            inject(MotionEvent.ACTION_MOVE, startY + deltaY * step / 14f)
            SystemClock.sleep(16)
        }
        inject(MotionEvent.ACTION_UP, startY + deltaY)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(400)
    }

    @Test
    fun bottomBarCollapsesOnDownSwipeOrScrollAndKnowledgeOpensAsFullPage() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme { QuizApp(repo) }
                }
            }
            await("首页")
            await("知识库")

            // 1. Direct downward swipe on bottom navigation bar collapses it into compact capsule
            val navBounds = Rect().also(findNode("知识库")::getBoundsInScreen)
            verticalDrag(navBounds.centerX().toFloat(), navBounds.top + 8f, deltaY = 120f)
            await("展开底部导航栏")
            assertFalse("Expanded tab text should retract when collapsed", visible("题库"))

            // 2. Upward swipe on the collapsed capsule releases the full bottom navigation bar
            val pillBounds = Rect().also(findNode("展开底部导航栏")::getBoundsInScreen)
            verticalDrag(pillBounds.centerX().toFloat(), pillBounds.centerY().toFloat(), deltaY = -110f)
            await("知识库")
            await("题库")

            // 3. Navigate into Knowledge Directory -> Section -> Scroll list down/up to auto-collapse & release
            click("知识库")
            click("数据结构")
            click("第3章 栈与队列")
            click("小节 3.2：循环队列")
            await("循环队列要点 1")

            val midX = context.resources.displayMetrics.widthPixels * 0.5f
            val midY = context.resources.displayMetrics.heightPixels * 0.55f
            // Scroll content downward (finger moves up) -> auto-collapses bottom bar
            verticalDrag(midX, midY, deltaY = -260f)
            await("展开底部导航栏")

            // Scroll content upward (finger moves down) -> auto-releases bottom bar
            verticalDrag(midX, midY * 0.7f, deltaY = 260f)
            await("首页")

            // 4. Open knowledge entry -> opens directly as a full-screen page (NO bottom-sheet drag bar!)
            click("循环队列要点 1")
            await("知识详情")
            assertFalse("Must NOT render bottom-sheet drag handle", visible("拖动关闭知识面板"))

            // Drill into prerequisite knowledge point directly as a full-screen page and pop back
            click("顺序存储基础")
            await("利用一组地址连续的存储单元依次存放元素。")
            assertFalse("Prerequisite detail must NOT render bottom-sheet drag handle", visible("拖动关闭知识面板"))
            click("返回上一知识点")
            await("循环队列要点 1")
            click("关闭")
            await("小节 3.2：循环队列")
        }
    }
}
