package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
class ExampleUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var repo: QuizRepository
    private lateinit var subject: BasicSubject
    private lateinit var chapter: SubjectChapter
    private lateinit var section: SubjectSection
    private lateinit var knowledge: KnowledgeEntry

    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
        subject = repo.createBasicSubject("数学")
        chapter = repo.createSubjectChapter(subject.id, "1", "函数")
        section = repo.createSection(chapter.id, "1.1", "定义域")
        knowledge = repo.createKnowledge(section.libraryId, "定义域", "定义域正文", sectionId = section.id)
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        if (android.os.Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.clearCache()
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node != null) { node.refresh(); result += node; for (i in 0 until node.childCount) walk(node.getChild(i)) }
        }
        walk(instrumentation.uiAutomation.rootInActiveWindow)
        return result
    }
    private fun visible(label: String) = nodes().any {
        it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
    }
    private fun visibleContaining(fragment: String) = nodes().any {
        it.isVisibleToUser && (it.text?.toString()?.contains(fragment) == true || it.contentDescription?.toString()?.contains(fragment) == true)
    }
    private fun await(label: String) {
        val end = SystemClock.uptimeMillis() + 12000
        do { instrumentation.waitForIdleSync(); if (visible(label)) return; SystemClock.sleep(80) } while (SystemClock.uptimeMillis() < end)
        error("Timed out: $label")
    }
    private fun awaitContaining(fragment: String) {
        val end = SystemClock.uptimeMillis() + 12000
        do { instrumentation.waitForIdleSync(); if (visibleContaining(fragment)) return; SystemClock.sleep(80) } while (SystemClock.uptimeMillis() < end)
        error("Timed out containing: $fragment; visible=" + nodes().filter { it.isVisibleToUser }.map { "${it.text}/${it.contentDescription}" })
    }
    private fun scrollToLabel(label: String) {
        if (visible(label)) return
        for (action in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            repeat(12) {
                if (!visible(label)) {
                    nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach { it.performAction(action) }
                    instrumentation.waitForIdleSync(); SystemClock.sleep(100)
                }
            }
            if (visible(label)) return
        }
    }
    private fun scrollToContaining(fragment: String) {
        if (visibleContaining(fragment)) return
        for (action in listOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) {
            repeat(12) {
                if (!visibleContaining(fragment)) {
                    nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach { it.performAction(action) }
                    instrumentation.waitForIdleSync(); SystemClock.sleep(100)
                }
            }
            if (visibleContaining(fragment)) return
        }
    }
    private fun click(label: String) {
        scrollToLabel(label)
        await(label)
        var target = nodes().first { it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label) }
        while (!target.isClickable) target = target.parent ?: error("Cannot click $label")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync(); SystemClock.sleep(250)
    }
    private fun clickContaining(fragment: String) {
        scrollToContaining(fragment)
        awaitContaining(fragment)
        var target = nodes().first {
            it.isVisibleToUser && (it.text?.toString()?.contains(fragment) == true || it.contentDescription?.toString()?.contains(fragment) == true)
        }
        while (!target.isClickable) target = target.parent ?: error("Cannot click containing $fragment")
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync(); SystemClock.sleep(250)
    }
    private fun fillNextBlankMarkdownField(anchorLabel: String, text: String) {
        scrollToLabel(anchorLabel)
        await(anchorLabel)
        val end = SystemClock.uptimeMillis() + 10000
        while (SystemClock.uptimeMillis() < end) {
            val editable = nodes().firstOrNull {
                it.isVisibleToUser && it.isEditable && it.text.isNullOrBlank()
            }
            if (editable != null) {
                assertTrue(editable.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }))
                instrumentation.waitForIdleSync(); SystemClock.sleep(150)
                return
            }
            nodes().filter { it.isVisibleToUser && it.isScrollable }.forEach {
                it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            instrumentation.waitForIdleSync(); SystemClock.sleep(100)
        }
        error("Timed out finding blank editable field after $anchorLabel")
    }

    @Test fun bankManagerPinsTheExampleBankForItsSection() {
        var opened: String? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme { BankManager(repo, {}, {}, { opened = it }) } } }
            click(subject.name); click(chapter.name); await(section.name)
            click(section.name); await("例题")
            click("例题")
            assertEquals(repo.exampleBank(section.id)?.id, opened)
        }
    }

    @Test fun knowledgeSectionOffersSetExampleForBoundQuestion() {
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val ordinary = Question(number = "2", prompt = QuestionContent.Markdown("普通题面"), answer = QuestionContent.Markdown("普通答案"))
        repo.saveQuestionWithNote(ordinaryBank.id, ordinary, QuestionNote(ordinary.id, listOf(knowledge.toBlock())), true)
        var picked: QuestionRef? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxSize()) {
                    KnowledgeQuestionSection(repo, knowledge, onOpen = {}, onImage = {}, onRecordExample = {},
                        onSetExample = { picked = it })
                }
            } } }
            await("关联题目 (1)"); await("设为例题")
            click("设为例题")
            assertEquals(ordinary.id, picked?.question?.id)
        }
    }

    @Test fun questionViewOffersSetExampleCardAndCopiesTheQuestion() {
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val ordinary = Question(number = "3", prompt = QuestionContent.Markdown("待设为例题的题面"), answer = QuestionContent.Markdown("待设为例题的答案"))
        repo.saveQuestionWithNote(ordinaryBank.id, ordinary, QuestionNote(ordinary.id, listOf(knowledge.toBlock())), true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                QuestionEditor(repo, ordinaryBank.id, ordinary, onBack = {}, onDone = {}, onImage = {})
            } } }
            await("第 3 题"); await("把本题设为例题"); click("设为例题")
            await("已设为例题")
            val example = repo.exampleBank(section.id)?.questions?.firstOrNull { it.id != ordinary.id }
            assertNotNull(example)
            assertEquals(ordinary.prompt.markdownText(), example!!.prompt.markdownText())
            assertEquals(listOf(knowledge.id), repo.noteFor(example.id).blocks.map { it.knowledgeId })
            click("管理")
            await("移除例题副本"); click("移除例题副本")
            await("确认移除"); click("确认移除")
            await("把本题设为例题")
            assertTrue(repo.exampleBank(section.id)?.questions?.isEmpty() == true)
            assertEquals(1, repo.banks.first { it.id == ordinaryBank.id }.questions.size)
        }
    }

    @Test fun recordingEditorStagesIncompleteExampleAndAllowsToggle() {
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val draftId = java.util.UUID.randomUUID().toString()
        val prompt = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "只有题面，还没填答案")))
        val emptyAnswer = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "")))
        val block = NoteBlock(kind = NoteBlockKind.MARKDOWN, text = "", title = "待补全知识点",
            destinationLibraryId = section.libraryId, destinationSectionId = section.id)
        com.yiqiu.subjectivequiz.state.EditorDraftStore(context).write(
            com.yiqiu.subjectivequiz.state.EditorDraft(ordinaryBank.id,
                Question(id = draftId, number = "4", prompt = prompt, answer = emptyAnswer),
                QuestionNote(draftId, listOf(block)), dirty = true, origin = "BANK", newQuestion = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                QuestionEditor(repo, ordinaryBank.id, existing = null, onBack = {}, onDone = {}, onImage = {})
            } } }
            await("记录刚做完的题"); await("把本题设为例题"); click("设为例题")
            await("已标记为例题"); await("待保存生成")
            assertTrue(repo.exampleBank(section.id)?.questions?.isEmpty() == true)
            click("已标记")
            await("把本题设为例题")
        }
    }

    @Test fun recordingEditorOffersSetExampleCardAndCopiesTheQuestion() {
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val draftId = java.util.UUID.randomUUID().toString()
        val prompt = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "记录中的题面")))
        val answer = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "记录中的答案")))
        val block = NoteBlock(kind = NoteBlockKind.MARKDOWN, text = "记录中的知识点", title = "记录中的知识点",
            destinationLibraryId = section.libraryId, destinationSectionId = section.id)
        com.yiqiu.subjectivequiz.state.EditorDraftStore(context).write(
            com.yiqiu.subjectivequiz.state.EditorDraft(ordinaryBank.id,
                Question(id = draftId, number = "4", prompt = prompt, answer = answer),
                QuestionNote(draftId, listOf(block)), dirty = true, origin = "BANK", newQuestion = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                QuestionEditor(repo, ordinaryBank.id, existing = null, onBack = {}, onDone = {}, onImage = {})
            } } }
            await("记录刚做完的题"); await("把本题设为例题"); click("设为例题")
            await("已标记为例题"); await("待保存生成")
            assertTrue(repo.exampleBank(section.id)?.questions?.isEmpty() == true)
            click("保存")
            await("已设为例题")
            val example = repo.exampleBank(section.id)?.questions?.firstOrNull()
            assertNotNull(example)
            assertEquals("记录中的题面", example!!.prompt.markdownText())
            val saved = repo.knowledge.firstOrNull { it.title == "记录中的知识点" }
            assertNotNull(saved)
            assertEquals(listOf(saved!!.id), repo.noteFor(example.id).blocks.map { it.knowledgeId })
        }
    }

    @Test fun knowledgeDetailSetExampleDialogCopiesBoundQuestion() {
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val ordinary = Question(number = "5", prompt = QuestionContent.Markdown("详情页题面"), answer = QuestionContent.Markdown("详情页答案"))
        repo.saveQuestionWithNote(ordinaryBank.id, ordinary, QuestionNote(ordinary.id, listOf(knowledge.toBlock())), true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeBrowser(repo, null, {}, initialDetailId = knowledge.id, allLibraries = true, detailOnly = true)
            } } }
            await("关联题目 (1)"); await("设为例题")
            click("设为例题")
            await("设为知识点例题？")
            click("设为例题")
            val example = repo.exampleBank(section.id)?.questions?.firstOrNull { it.id != ordinary.id }
            assertNotNull(example)
            assertEquals("详情页题面", example!!.prompt.markdownText())
            assertEquals(listOf(knowledge.id), repo.noteFor(example.id).blocks.map { it.knowledgeId })
        }
    }

    @Test fun knowledgeSectionShowsTheExampleFirstAndOffersRecording() {
        val exampleBank = repo.exampleBank(section.id)!!
        val question = Question(number = "1", prompt = QuestionContent.Markdown("例题题面"), answer = QuestionContent.Markdown("例题答案"))
        repo.saveQuestionWithNote(exampleBank.id, question, QuestionNote(question.id, listOf(knowledge.toBlock())), true)
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val ordinary = Question(number = "2", prompt = QuestionContent.Markdown("普通题面"), answer = QuestionContent.Markdown("普通答案"))
        repo.saveQuestionWithNote(ordinaryBank.id, ordinary, QuestionNote(ordinary.id, listOf(knowledge.toBlock())), true)
        var record by mutableStateOf(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                Column(Modifier.fillMaxSize()) {
                    KnowledgeQuestionSection(repo, knowledge, onOpen = {}, onImage = {}, onRecordExample = { record = true })
                }
            } } }
            await("关联题目 (2)"); await("例题"); await("第 1 题"); await("其他关联题目"); await("课后题 · 第 2 题")
            val labels = nodes().filter { it.isVisibleToUser }.mapNotNull { it.text?.toString() }
            val exampleAt = labels.indexOf("第 1 题")
            val ordinaryAt = labels.indexOf("课后题 · 第 2 题")
            assertTrue(exampleAt >= 0 && ordinaryAt >= 0 && exampleAt < ordinaryAt)
            click("录入例题")
            assertTrue(record)
        }
    }

    @Test fun knowledgeWorkflowSyncsExampleStatusAfterRecordingAndRemoval() {
        val draftStore = com.yiqiu.subjectivequiz.state.KnowledgeDraftStore(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeWorkflow(
                    repo = repo,
                    libraryId = section.libraryId,
                    sectionId = section.id,
                    origin = "LIBRARY:${section.libraryId}",
                    existingKnowledgeId = knowledge.id,
                    onDismiss = {},
                    onSaved = {}
                )
            } } }
            scrollToLabel("录入例题")
            await("为这个知识点录一道例题")
            assertEquals("KNOWLEDGE", draftStore.activeType())
            click("录入例题")

            await("记录一道例题")
            assertEquals("KNOWLEDGE", draftStore.activeType())
            fillNextBlankMarkdownField("题面", "求函数的定义域示例")
            fillNextBlankMarkdownField("参考答案", "定义域为 x > 0")
            click("保存并返回")

            scrollToLabel("继续录入")
            await("已录入 1 道例题")
            await("已关联")
            scrollToContaining("求函数的定义域示例")
            awaitContaining("例题 1")
            awaitContaining("求函数的定义域示例")
            assertEquals("KNOWLEDGE", draftStore.activeType())
            assertEquals(1, repo.knowledgeReferences(knowledge.id).count { repo.isExampleBank(it.bankId) })

            clickContaining("求函数的定义域示例")
            await("移除例题副本")
            click("移除例题副本")
            await("确认移除")
            click("确认移除")

            scrollToLabel("为这个知识点录一道例题")
            await("为这个知识点录一道例题")
            await("录入例题")
            assertEquals(0, repo.knowledgeReferences(knowledge.id).count { repo.isExampleBank(it.bankId) })
        }
    }

    @Test fun knowledgeDetailSyncsExampleStatusAfterRecordingAndAllowsManagement() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeBrowser(repo, null, {}, initialDetailId = knowledge.id, allLibraries = true, detailOnly = true)
            } } }
            scrollToLabel("录入例题")
            await("还没有关联题目")
            click("录入例题")

            await("记录一道例题")
            fillNextBlankMarkdownField("题面", "详情页新录例题题面")
            fillNextBlankMarkdownField("参考答案", "详情页新录例题答案")
            click("保存并返回")

            scrollToLabel("关联题目 (1)")
            await("关联题目 (1)")
            scrollToLabel("管理例题")
            await("管理例题")
            assertEquals(1, repo.knowledgeReferences(knowledge.id).count { repo.isExampleBank(it.bankId) })

            click("管理例题")
            await("移除例题副本")
            click("移除例题副本")
            await("确认移除")
            click("确认移除")

            scrollToLabel("还没有关联题目")
            await("关联题目 (0)")
            await("还没有关联题目")
            assertEquals(0, repo.knowledgeReferences(knowledge.id).count { repo.isExampleBank(it.bankId) })
        }
    }

    @Test fun bindingKnowledgeInQuestionShowsAssociatedExamplePromptAndAnswerDirectly() {
        val exampleBank = repo.exampleBank(section.id)!!
        val example = Question(
            number = "1",
            prompt = QuestionContent.Markdown("经典定义域例题题面"),
            answer = QuestionContent.Markdown("经典定义域例题完整答案")
        )
        repo.saveQuestionWithNote(exampleBank.id, example, QuestionNote(example.id, listOf(knowledge.toBlock())), true)
        val ordinaryBank = repo.createBank("课后题", subject.id, chapter.id, section.id)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                QuestionEditor(repo, ordinaryBank.id, existing = null, onBack = {}, onDone = {}, onImage = {})
            } } }
            await("记录刚做完的题")
            click("知识库")

            // Inside the knowledge picker, expanding the example pill reveals both prompt and answer directly
            click("展开 1 道例题")
            scrollToContaining("经典定义域例题题面")
            awaitContaining("经典定义域例题题面")
            scrollToContaining("经典定义域例题完整答案")
            awaitContaining("经典定义域例题完整答案")

            // Bind the knowledge point to the question -> opens NoteScreen ("本题知识") directly
            click("选择知识点 ${knowledge.title}")
            click("关联所选（1）")

            // On NoteScreen ("本题知识"), associated example prompt AND answer are directly visible inline
            scrollToContaining("本知识点例题 (1)")
            awaitContaining("本知识点例题 (1)")
            scrollToContaining("经典定义域例题题面")
            awaitContaining("经典定义域例题题面")
            scrollToContaining("经典定义域例题完整答案")
            awaitContaining("经典定义域例题完整答案")
            assertFalse(visible("查看参考答案"))

            // Return to QuestionEditor -> associated example prompt AND answer are directly visible inline
            click("返回")
            scrollToContaining("关联知识例题 (1)")
            awaitContaining("关联知识例题 (1)")
            scrollToContaining("经典定义域例题题面")
            awaitContaining("经典定义域例题题面")
            scrollToContaining("经典定义域例题完整答案")
            awaitContaining("经典定义域例题完整答案")
            assertFalse(visible("查看参考答案"))
        }
    }

    @Test fun viewingKnowledgeInDetailAndReviewDirectlyDisplaysExamplePromptAndAnswerWithoutPracticeMode() {
        val exampleBank = repo.exampleBank(section.id)!!
        val example = Question(
            number = "1",
            prompt = QuestionContent.Markdown("复习直显例题题面"),
            answer = QuestionContent.Markdown("复习直显例题完整答案")
        )
        repo.saveQuestionWithNote(exampleBank.id, example, QuestionNote(example.id, listOf(knowledge.toBlock())), true)

        // 1. KnowledgeDetail: prompt + answer directly inline, and "查看例题" opens read-only viewer (not practice mode)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeBrowser(repo, null, {}, initialDetailId = knowledge.id, allLibraries = true, detailOnly = true)
            } } }
            scrollToContaining("复习直显例题题面")
            awaitContaining("复习直显例题题面")
            scrollToContaining("复习直显例题完整答案")
            awaitContaining("复习直显例题完整答案")
            assertFalse(visible("查看参考答案"))
            assertFalse(visible("我答对了"))

            click("查看例题")
            await("查看例题")
            await("编辑例题")
            scrollToContaining("复习直显例题题面")
            awaitContaining("复习直显例题题面")
            scrollToContaining("复习直显例题完整答案")
            awaitContaining("复习直显例题完整答案")
            assertFalse(visible("查看参考答案"))
            assertFalse(visible("我答对了"))
        }

        // 2. KnowledgeReviewScreen: prompt + answer directly inline, and "查看例题" opens read-only viewer (not practice mode)
        assertTrue(repo.startKnowledgeReview(listOf(knowledge.id), false, "测试复习"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { AppTheme {
                KnowledgeReviewScreen(repo, onBack = {}, onImage = {})
            } } }
            scrollToContaining("复习直显例题题面")
            awaitContaining("复习直显例题题面")
            scrollToContaining("复习直显例题完整答案")
            awaitContaining("复习直显例题完整答案")
            assertFalse(visible("查看参考答案"))
            assertFalse(visible("我答对了"))

            click("查看例题")
            await("查看例题")
            await("编辑例题")
            scrollToContaining("复习直显例题题面")
            awaitContaining("复习直显例题题面")
            scrollToContaining("复习直显例题完整答案")
            awaitContaining("复习直显例题完整答案")
            assertFalse(visible("查看参考答案"))
            assertFalse(visible("我答对了"))
        }
    }
}
