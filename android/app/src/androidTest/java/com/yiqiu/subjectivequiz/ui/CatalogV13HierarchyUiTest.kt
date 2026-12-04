package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.MainActivity
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import com.yiqiu.subjectivequiz.state.StorageNames
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogV13HierarchyUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var repo: QuizRepository
    private lateinit var subject: BasicSubject
    private lateinit var chapter: SubjectChapter
    private lateinit var section: SubjectSection
    private lateinit var secondSection: SubjectSection
    private lateinit var sectionBank: QuizBank
    private lateinit var chapterBank: QuizBank
    private lateinit var comprehensiveBank: QuizBank
    private lateinit var otherBank: QuizBank
    private lateinit var composite: CompositeSubject
    private lateinit var compositeBank: QuizBank
    private lateinit var firstPoint: KnowledgeEntry
    private lateinit var secondPoint: KnowledgeEntry

    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
        subject = repo.createBasicSubject("计组")
        chapter = repo.createSubjectChapter(subject.id, "1", "计算机系统概述")
        section = repo.createSection(chapter.id, "1.2", "计算机系统的层次结构")
        secondSection = repo.createSection(chapter.id, "1.3", "计算机的性能指标")
        sectionBank = readyBank("小节题库", subject.id, chapter.id, section.id)
        chapterBank = readyBank("本章综合习题", subject.id, chapter.id)
        comprehensiveBank = readyBank("科目综合卷", subject.id)
        val otherChapter = repo.createSubjectChapter(subject.id, "2", "数据的表示和运算")
        val otherSection = repo.createSection(otherChapter.id, "2.1", "数制与编码")
        otherBank = readyBank("其他章题库", subject.id, otherChapter.id, otherSection.id)
        composite = repo.createCompositeSubject("计算机综合", listOf(subject.id))
        compositeBank = readyBank("综合科目独立卷", composite.id)
        firstPoint = repo.createKnowledge(chapter.libraryId, "层次结构知识点", "层次结构正文", sectionId = section.id)
        secondPoint = repo.createKnowledge(chapter.libraryId, "性能指标知识点", "性能指标正文", sectionId = secondSection.id)
    }

    private fun readyBank(name: String, subjectId: String, chapterId: String? = null, sectionId: String? = null): QuizBank {
        val bank = repo.createBank(name, subjectId, chapterId, sectionId)
        repo.saveQuestion(bank.id, Question(number = "1", prompt = QuestionContent.Markdown("题目内容"), answer = QuestionContent.Markdown("参考答案")))
        return bank
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) { node.refresh(); result.add(node); for (i in 0 until node.childCount) walk(node.getChild(i)) }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }

    private fun visible(label: String) = nodes().any { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }
    private fun await(label: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 12000
        do { instrumentation.waitForIdleSync(); if (condition()) return; SystemClock.sleep(80) } while (SystemClock.uptimeMillis() < end)
        error("Timed out: $label; visible=" + nodes().filter { it.isVisibleToUser }.map { "${it.text}/${it.contentDescription}" })
    }

    private fun node(label: String): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        await(label) { result = nodes().firstOrNull { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }; result != null }
        return result!!
    }

    private fun click(label: String) {
        if (!visible(label)) {
            for (action in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
                repeat(12) {
                    if (!visible(label)) {
                        nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach { it.performAction(action) }
                        instrumentation.waitForIdleSync(); SystemClock.sleep(100)
                    }
                }
                if (visible(label)) break
            }
        }
        var target = node(label)
        while (!target.isClickable) target = target.parent ?: error("Cannot click $label")
        assertTrue("Action enabled: $label", target.isEnabled)
        assertTrue("Action clicked: $label", target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync(); SystemClock.sleep(350)
    }

    private fun back() {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) instrumentation.uiAutomation.injectInputEvent(KeyEvent(down, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK, 0), true)
        instrumentation.waitForIdleSync(); SystemClock.sleep(350)
    }

    private fun setField(index: Int, text: String) {
        await("editable field $index") { nodes().count { it.isVisibleToUser && it.isEditable } > index }
        val field = nodes().filter { it.isVisibleToUser && it.isEditable }[index]
        assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }))
        instrumentation.waitForIdleSync()
    }

    @Test fun bankBrowseSeparatesSectionAndChapterBanksAndRemembersTheToggle() {
        var opened: String? = null
        var exited = false
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { BankManager(repo, { exited = true }, {}, { opened = it }) } } }
            node("科目管理"); assertFalse(visible("返回"))
            click(subject.name); click(chapter.name); node(section.name); node(secondSection.name)
            assertFalse(visible(chapterBank.name)); assertTrue(visible("返回"))
            click(section.name); node(sectionBank.name); assertFalse(visible(chapterBank.name)); assertTrue(visible("返回"))
            click(sectionBank.name); assertEquals(sectionBank.id, opened)
            back(); node(section.name); click("小节"); node("本章习题"); node(chapterBank.name)
            assertFalse(visible(sectionBank.name)); assertFalse(visible(comprehensiveBank.name))
            back(); node(chapter.name); click(chapter.name); node("本章习题"); node(chapterBank.name)
            click("本章习题"); click(section.name); node(sectionBank.name)
            back(); node(section.name); back(); node(chapter.name); back(); node("科目管理")
            back(); assertTrue(exited)
        }
    }

    @Test fun rangeSelectionAggregatesChapterBanksAndKeepsCompositeBanksIndependent() {
        var selected by mutableStateOf(emptySet<String>())
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { BankTreeSelector(repo, selected) { selected = it } }
            } } }
            click("展开 ${subject.name}"); click("展开 ${chapter.name}")
            node("本章习题"); node(section.name)
            val example1 = repo.exampleBank(section.id)!!.id
            val example2 = repo.exampleBank(secondSection.id)!!.id
            click("选择范围 ${chapter.name}")
            assertEquals(setOf(sectionBank.id, chapterBank.id, example1, example2), selected)
            click("选择范围 ${section.name}")
            assertEquals(setOf(chapterBank.id, example2), selected)
            click("选择范围 ${composite.name}")
            assertEquals(setOf(chapterBank.id, example2, compositeBank.id), selected)
            click("展开 ${composite.name}")
            repeat(10) {
                if (!visible("${compositeBank.name}（1 题）")) {
                    nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach { it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }
                    instrumentation.waitForIdleSync(); SystemClock.sleep(100)
                }
            }
            node("${compositeBank.name}（1 题）")
            assertFalse(comprehensiveBank.id in selected); assertFalse(otherBank.id in selected); assertFalse(sectionBank.id in selected)
        }
    }

    @Test fun numberedFormsStoreRawNumbersAndTitlesWithoutRenumberingSections() {
        var stage by mutableStateOf(0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                if (stage == 0) ChapterEditDialog(repo, chapter.libraryId, chapter) { stage = 1 }
                else if (stage == 1) SectionEditDialog(repo, chapter.id, section) { stage = 2 }
            } } }
            node("管理章节"); setField(0, "7"); setField(1, "系统概述修订"); click("保存")
            node("管理小节"); setField(0, "1.8"); setField(1, "层次结构修订"); click("保存")
            val restored = QuizRepository(context)
            val savedChapter = restored.subjectChapters.first { it.id == chapter.id }
            val savedSection = restored.knowledgeSections.first { it.id == section.id }
            assertEquals("7", savedChapter.number); assertEquals("第7章 系统概述修订", savedChapter.name)
            assertEquals("1.8", savedSection.number); assertEquals("小节 1.8：层次结构修订", savedSection.name)
            assertEquals("1.3", restored.knowledgeSections.first { it.id == secondSection.id }.number)
            assertEquals(chapter.id, savedSection.chapterId)
            assertEquals(section.id, restored.banks.first { it.id == sectionBank.id }.sectionId)
        }
    }

    @Test fun sectionOrderSheetPersistsOrderWithoutChangingNumbersOrBankLinks() {
        var showing by mutableStateOf(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { if (showing) SectionOrderSheet(repo, chapter.id) { showing = false } } } }
            node("调整小节顺序"); click("下移 ${section.name}"); click("完成")
            val restored = QuizRepository(context)
            assertEquals(listOf(secondSection.id, section.id), restored.knowledgeSections.filter { it.chapterId == chapter.id }.sortedBy { it.order }.map { it.id })
            assertEquals("1.2", restored.knowledgeSections.first { it.id == section.id }.number)
            assertEquals(section.id, restored.banks.first { it.id == sectionBank.id }.sectionId)
        }
    }

    @Test fun knowledgeDirectoryTraversesSubjectChapterSectionAndShowsOnlySectionKnowledge() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { KnowledgeDirectory(repo) } } }
            node(subject.name); assertFalse(visible(section.name)); assertFalse(visible(firstPoint.title))
            click(subject.name); node(chapter.name); assertFalse(visible(section.name))
            click(chapter.name); node(section.name); node(secondSection.name); assertFalse(visible(firstPoint.title))
            click(section.name); node(firstPoint.title); assertFalse(visible(secondPoint.title)); node("录入知识点")
            back(); node(secondSection.name); back(); node(chapter.name); back(); node(subject.name)
        }
    }

    @Test fun knowledgeSelectorKeepsCrossSectionSelectionsAndSearchShowsFullPath() {
        var associated = emptyList<KnowledgeEntry>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeDirectory(repo, initialLibraryId = chapter.libraryId, onDismiss = {}, onAdd = { associated = it }, closeOnAdd = false)
            } } }
            click(chapter.name); click(section.name); click("选择知识点 ${firstPoint.title}"); node("关联所选（1）")
            click(firstPoint.title); node("层次结构正文"); back(); node("关联所选（1）")
            back(); click(secondSection.name); click("选择知识点 ${secondPoint.title}"); node("关联所选（2）")
            back(); back(); node(chapter.name)
            setField(0, secondPoint.title)
            await("chapter and section search path") {
                nodes().any { it.isVisibleToUser && it.text?.toString()?.contains(" / ${chapter.name} / ${secondSection.name}") == true }
            }
            click("关联所选（2）")
            assertEquals(setOf(firstPoint.id, secondPoint.id), associated.map { it.id }.toSet())
            node("关联所选（0）")
        }
    }

    @Test fun knowledgeReviewSharesSectionSelectionAcrossCompositeAndBasicWithoutDuplicates() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { KnowledgeReviewScreen(repo, {}, {}) } } }
            click(subject.name); node("选择章节 ${chapter.name}"); click(chapter.name); click("选择小节 ${section.name}")
            node("已选 1 个小节 · 1 个知识点")
            back(); node(chapter.name); back(); node("选择整个科目 ${subject.name}")
            await("partially selected basic subject") {
                node("选择整个科目 ${subject.name}").stateDescription?.toString()?.let { it.contains("部分") || it.contains("Partially", true) } == true
            }
            click("选择整个科目 ${composite.name}"); node("已选 3 个小节 · 2 个知识点")
            click(composite.name); click(subject.name); click(chapter.name)
            assertTrue(node("选择小节 ${section.name}").isChecked); assertTrue(node("选择小节 ${secondSection.name}").isChecked)
            node("已选 3 个小节 · 2 个知识点")
            click("开始复习"); node(firstPoint.title)
            assertEquals(listOf(firstPoint.id, secondPoint.id), QuizRepository(context).knowledgeReview!!.ids)
        }
    }

    @Test fun knowledgePlacementHonorsAllowedChapterEvenWithAForeignInitialPosition() {
        val foreign = repo.createBasicSubject("其他科目")
        val foreignChapter = repo.createSubjectChapter(foreign.id, "9", "其他章节")
        val foreignSection = repo.createSection(foreignChapter.id, "9.1", "其他小节")
        var selected: Pair<String, String>? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgePlacementPicker(repo, foreignChapter.libraryId, foreignSection.id,
                    onSelect = { library, section -> selected = library to section }, onDismiss = {}, allowedChapterId = chapter.id)
            } } }
            node(chapter.name); node(section.name); node(secondSection.name)
            assertFalse(visible(foreignChapter.name)); assertFalse(visible(foreignSection.name))
            click(section.name); click("使用此位置")
            assertEquals(chapter.libraryId to section.id, selected)
        }
    }
}
