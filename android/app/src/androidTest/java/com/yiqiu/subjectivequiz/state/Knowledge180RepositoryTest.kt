package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.testfixture.*

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yiqiu.subjectivequiz.model.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.json.JSONObject
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class Knowledge180RepositoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var repo: QuizRepository
    @Before fun setup() { check(context.packageName.endsWith(".qa")); context.getSharedPreferences("subjective_quiz_native_v13", 0).edit().clear().commit(); repo = QuizRepository(context) }
    private fun question(id: String = "q") = Question(id = id, number = "2", prompt = QuestionContent.Markdown("题面"), answer = QuestionContent.Markdown("答案"))
    private fun fixture(): Triple<QuizBank, Question, KnowledgeEntry> {
        val lib = repo.fixtureLibrary("计组"); val bank = repo.fixtureBank("1.2.7"); val q = question()
        val entry = repo.fixtureKnowledge(lib.id, "数据流驱动方式", "完整定义和适用条件")
        repo.saveQuestionWithNote(bank.id, q, QuestionNote(q.id, listOf(entry.toBlock("block"))), true)
        return Triple(bank, q, entry)
    }
    @Test fun repeatedSubmissionAndReloadKeepSingleIdentityAndCurrentReference() {
        val lib = repo.fixtureLibrary("教材"); val bank = repo.fixtureBank("题库"); val q = question()
        val old = QuestionNote(q.id, listOf(NoteBlock(id = "stable", kind = NoteBlockKind.MARKDOWN, title = "知识", text = "正文")))
        repo.saveQuestionWithNote(bank.id, q, old, true, lib.id)
        val id = repo.knowledge.single().id
        repo.publishNote(old, lib.id); repo.publishNote(old, lib.id)
        assertEquals(1, repo.knowledge.size); assertEquals(id, repo.noteFor(q.id).blocks.single().knowledgeId)
        assertEquals(1, QuizRepository(context).knowledgeReferences(id).size)
    }
    @Test fun independentDraftIdIsIdempotentButDoesNotOverwriteDifferentContent() {
        val lib = repo.fixtureLibrary("教材")
        val first = repo.fixtureKnowledge(lib.id, "独立", "内容", id = "draft-id")
        assertEquals(first, repo.fixtureKnowledge(lib.id, "独立", "内容", id = "draft-id"))
        assertTrue(runCatching { repo.fixtureKnowledge(lib.id, "独立", "其他内容", id = "draft-id") }.exceptionOrNull() is KnowledgeConflict)
        assertEquals(1, repo.knowledge.size); assertTrue(repo.knowledgeReferences(first.id).isEmpty())
    }
    @Test fun deletingLibraryKnowledgePreservesDirtyDraftAsConflictAndRemovesCleanDraft() {
        val (_, q, entry) = fixture(); val store = NoteDraftStore(context)
        val changed = repo.noteFor(q.id).copy(blocks = listOf(entry.toBlock("block").copy(text = "仅在草稿的新推导")))
        store.write(changed); repo.deleteKnowledge(entry.id)
        val pending = store.read(q.id)!!.blocks.single()
        assertEquals("仅在草稿的新推导", pending.text); assertTrue(pending.syncConflict)
        assertTrue(repo.knowledgeTags(q.id).isEmpty()); assertTrue(repo.knowledgeReferences(entry.id).isEmpty())
        assertTrue(runCatching { repo.publishNote(store.read(q.id)!!) }.isFailure)
        assertEquals(pending, NoteDraftStore(context).read(q.id)!!.blocks.single())
    }
    @Test fun staleMemoryCannotWriteBackCleanDeletedReference() {
        val (_, q, entry) = fixture(); val original = repo.noteFor(q.id)
        repo.deleteKnowledge(entry.id); NoteDraftStore(context).write(original)
        assertTrue(NoteDraftStore(context).read(q.id)!!.blocks.isEmpty())
    }
    @Test fun editedKnowledgeUpdatesAllReferencesWithoutChangingIdentityOrLibrary() {
        val (bank, q, entry) = fixture(); val second = question("q2")
        repo.saveQuestionWithNote(bank.id, second, QuestionNote(second.id, listOf(entry.toBlock())), true)
        val n = repo.noteFor(q.id).copy(blocks = repo.noteFor(q.id).blocks.map { it.copy(title = "数据就绪驱动", text = "新正文") })
        repo.publishNote(n)
        assertEquals(1, repo.knowledge.size); assertEquals(entry.id, repo.knowledge.single().id)
        assertEquals(entry.libraryId, repo.knowledge.single().libraryId); assertEquals(2, repo.knowledgeReferences(entry.id).size)
        assertEquals("新正文", repo.noteFor(second.id).blocks.single().text)
        assertEquals("数据就绪驱动", repo.knowledgeTags(second.id).single().title)
    }
    @Test fun sameLibraryRejectsNameConflictAndFailedSaveKeepsBothQuestions() {
        val (bank, q, entry) = fixture(); val other = repo.fixtureKnowledge(entry.libraryId, "其他", "正文")
        assertTrue(runCatching { repo.saveKnowledge(other.copy(title = entry.title)) }.isFailure)
        assertTrue(runCatching { repo.publishNote(repo.noteFor(q.id).copy(blocks = listOf(entry.toBlock().copy(title = "其他")))) }.isFailure)
        assertEquals(2, repo.knowledge.size); assertEquals(entry.title, repo.noteFor(q.id).blocks.single().title)
        assertEquals(q.id, repo.banks.first { it.id == bank.id }.questions.single().id)
        repo.fixtureKnowledge(repo.fixtureLibrary("另一个库").id, entry.title, "另一个适用条件")
    }
    @Test fun redirectedIdsHaveSameReferencesAndDraftDeduplicates() {
        val (_, q, entry) = fixture(); val extra = repo.fixtureKnowledge(entry.libraryId, "合并来源", entry.markdown)
        val old = QuestionNote(q.id, listOf(extra.toBlock("old"), entry.toBlock("direct")))
        repo.mergeKnowledge(extra.id, entry.id)
        assertEquals(repo.knowledgeReferences(entry.id), repo.knowledgeReferences(extra.id))
        assertEquals(listOf("direct"), repo.reconcileKnowledge(old).note.blocks.map { it.id })
    }
}
