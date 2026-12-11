package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.model.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class Learning220RepositoryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var day = LocalDate.of(2026, 10, 27)
    private lateinit var repo: QuizRepository
    private lateinit var section: SubjectSection
    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context) { day }
        val subject = repo.createBasicSubject("计算机")
        val chapter = repo.createSubjectChapter(subject.id, "1", "概述")
        section = repo.createSection(chapter.id, "1.1", "概念")
    }
    private fun point(title: String) = repo.createKnowledge(section.libraryId, title, "正文 $title", sectionId = section.id)
    private fun question(id: String) = Question(id = id, number = id, prompt = QuestionContent.Markdown("题面"), answer = QuestionContent.Markdown("答案"))
    private fun restored() = QuizRepository(context) { day }

    @Test fun sectionSamplingUsesSelectedPoolsAndPersistsTheExactDraw() {
        val other = repo.createSection(section.chapterId, "1.2", "运算")
        val a = repo.createBank("习题一", section.basicSubjectId, section.chapterId, section.id)
        val b = repo.createBank("习题二", section.basicSubjectId, section.chapterId, section.id)
        val c = repo.createBank("少量习题", section.basicSubjectId, other.chapterId, other.id)
        repeat(5) { repo.saveQuestion(a.id, question("a$it")); repo.saveQuestion(b.id, question("b$it")) }
        repo.saveQuestion(c.id, question("c"))
        assertTrue(repo.startPractice(setOf(a.id, b.id, c.id), 3, true, perSection = true))
        val draw = repo.practiceSession!!.questions
        assertEquals(4, draw.size); assertEquals(3, draw.count { it.bankId in setOf(a.id, b.id) })
        assertEquals(draw, restored().practiceSession!!.questions)
    }
    @Test fun independentAndQuestionKnowledgeCountOnlySuccessfulCreations() {
        val a = point("独立知识")
        repo.createKnowledge(section.libraryId, a.title, a.markdown, sectionId = section.id, id = a.id)
        repo.saveKnowledge(a.copy(markdown = "修订正文"))
        val bank = repo.createBank("题库", section.basicSubjectId, section.chapterId, section.id)
        val q = question("one")
        repo.saveQuestionWithNote(bank.id, q, QuestionNote(q.id, listOf(NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "题中新知识", text = "新内容"))), true)
        repo.saveQuestionWithNote(bank.id, q, repo.noteFor(q.id), true)
        val stats = restored().dailyActivityBreakdown()[day]!!
        assertEquals(2, stats.knowledgeEntered); assertEquals(1, stats.entered); assertEquals(3, stats.total)
        val extra = NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "再次添加新知识", text = "独立正文")
        repo.publishNote(repo.noteFor(q.id).copy(blocks = repo.noteFor(q.id).blocks + extra))
        assertEquals(3, restored().dailyActivityBreakdown()[day]!!.knowledgeEntered)
    }
    @Test fun ordinaryReviewCreditsEachPointOnceAndTheLastPointOnCompletionAcrossDays() {
        val a = point("甲"); val b = point("乙")
        repo.startKnowledgeReview(listOf(a.id, b.id), false, "范围")
        assertEquals(0, repo.dailyActivityBreakdown()[day]!!.knowledgeReviewed)
        repo.nextKnowledgeReview(); repo.moveKnowledgeReview(0); repo.nextKnowledgeReview()
        assertEquals(1, repo.dailyActivityBreakdown()[day]!!.knowledgeReviewed)
        day = day.plusDays(1)
        repo.completeKnowledgeReview(); repo.completeKnowledgeReview()
        assertEquals(1, restored().dailyActivityBreakdown()[day]!!.knowledgeReviewed)
        assertTrue(restored().knowledgeReview!!.completed)
    }
    @Test fun endlessDrawsStayInsideThePoolAvoidImmediateRepeatsAndSurviveBackup() {
        val a = point("甲"); val b = point("乙"); point("不在范围")
        repo.startKnowledgeReview(listOf(a.id, b.id), false, "范围", endless = true)
        repeat(12) {
            val before = repo.knowledgeReview!!
            repo.nextKnowledgeReview()
            val after = restored().knowledgeReview!!
            assertTrue(after.endless); assertFalse(after.completed)
            assertNotEquals(before.ids[before.index], after.ids[after.index])
            assertEquals(setOf(a.id, b.id), after.ids.toSet())
        }
        assertEquals(12, repo.dailyActivityBreakdown()[day]!!.knowledgeReviewed)
        assertEquals(12L, repo.knowledgeReview!!.reviewedCount)
        val backup = ByteArrayOutputStream().also(repo::exportBackup).toByteArray()
        val expected = repo.knowledgeReview
        repo.importBackup(backup.inputStream())
        assertEquals(expected, restored().knowledgeReview)
        assertEquals(12, restored().dailyActivityBreakdown()[day]!!.knowledgeReviewed)
    }
    @Test fun aSinglePointCanRepeatAndDeletingTheCurrentPointDoesNotCreditIt() {
        val a = point("唯一知识")
        repo.startKnowledgeReview(listOf(a.id), false, "范围", endless = true)
        repeat(3) { repo.nextKnowledgeReview() }
        assertEquals(3L, repo.knowledgeReview!!.reviewedCount)
        repo.deleteKnowledge(a.id)
        assertNull(repo.knowledgeReview)
        assertEquals(3, restored().dailyActivityBreakdown()[day]!!.knowledgeReviewed)
    }
    @Test fun oldReviewJsonKeepsItsNormalModeAndInvalidNewFieldsAreRejected() {
        val a = point("旧知识")
        val raw = JSONObject(KnowledgeLearningCodec.review(KnowledgeReview(ids = listOf(a.id))))
        raw.remove("endless"); raw.remove("reviewedCount")
        assertFalse(KnowledgeLearningCodec.review(raw.toString())!!.endless)
        raw.put("reviewedCount", -1)
        assertTrue(runCatching { KnowledgeLearningCodec.review(raw.toString()) }.isFailure)
    }
    @Test fun failedWritesPreserveKnowledgeProgressAndContributionUntilRetry() {
        val a = point("甲"); val b = point("乙")
        repo.startKnowledgeReview(listOf(a.id, b.id), false, "范围", endless = true)
        var fail = false
        val delegate = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
        val preferences = object : SharedPreferences by delegate {
            override fun edit(): SharedPreferences.Editor {
                val editor = delegate.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun putString(key: String?, value: String?): SharedPreferences.Editor { editor.putString(key, value); return this }
                    override fun commit(): Boolean = if (fail) { fail = false; false } else editor.commit()
                }
            }
        }
        val wrapped = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) = if (name == StorageNames.PREFS) preferences else super.getSharedPreferences(name, mode)
        }
        val failing = QuizRepository(wrapped) { day }
        val before = failing.knowledgeReview; val activities = failing.activities.toList()
        failing.dbStore.failNextCommitForTest = true
        assertTrue(runCatching { failing.nextKnowledgeReview() }.isFailure)
        assertEquals(before, failing.knowledgeReview); assertEquals(before, restored().knowledgeReview)
        assertEquals(activities, restored().activities.toList())
        failing.nextKnowledgeReview()
        assertEquals(1L, restored().knowledgeReview!!.reviewedCount)
        val count = failing.knowledge.size
        failing.dbStore.failNextCommitForTest = true
        assertTrue(runCatching { failing.createKnowledge(section.libraryId, "失败录入", "正文", sectionId = section.id) }.isFailure)
        assertEquals(count, failing.knowledge.size); assertEquals(count, restored().knowledge.size)
        assertEquals(2, restored().dailyActivityBreakdown()[day]!!.knowledgeEntered)
    }
}
