package com.yiqiu.subjectivequiz.state

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.model.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExampleBankRepositoryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var repo: QuizRepository
    private lateinit var subject: BasicSubject
    private lateinit var chapter: SubjectChapter
    private lateinit var section: SubjectSection

    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context)
        subject = repo.createBasicSubject("数学")
        chapter = repo.createSubjectChapter(subject.id, "1", "函数")
        section = repo.createSection(chapter.id, "1.1", "定义域")
    }

    private fun question(number: String) = Question(
        number = number,
        prompt = QuestionContent.Markdown("第 $number 题的题面"),
        answer = QuestionContent.Markdown("第 $number 题的答案")
    )

    @Test fun creatingSectionCreatesOnePinnedExampleBankAndPersistsIt() {
        val example = repo.exampleBank(section.id)
        assertNotNull(example)
        assertEquals(BankKind.EXAMPLE, example!!.kind)
        assertEquals(ExampleBanks.idFor(section.id), example.id)
        assertEquals(subject.id, example.subjectId)
        assertEquals(chapter.id, example.chapterId)
        assertEquals(section.id, example.sectionId)
        assertEquals(1, repo.banks.count { it.kind == BankKind.EXAMPLE && it.sectionId == section.id })
        val restored = QuizRepository(context)
        assertEquals(example.id, restored.exampleBank(section.id)?.id)
        assertEquals(1, restored.banks.count { it.kind == BankKind.EXAMPLE })
    }

    @Test fun loadingOldDataAddsTheMissingExampleBankExactlyOnce() {
        val prefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
        val withoutExample = QuestionJsonCodec.parseBanks(prefs.getString("banks", null)).value
            .filterNot { it.kind == BankKind.EXAMPLE }
        prefs.edit().putString("banks", QuestionJsonCodec.banksToJson(withoutExample)).commit()
        val restored = QuizRepository(context)
        assertEquals(ExampleBanks.idFor(section.id), restored.exampleBank(section.id)?.id)
        val again = QuizRepository(context)
        assertEquals(1, again.banks.count { it.kind == BankKind.EXAMPLE && it.sectionId == section.id })
    }

    @Test fun exampleBankCannotBeRenamedMovedOrDeletedSeparately() {
        val example = repo.exampleBank(section.id)!!
        assertTrue(runCatching { repo.renameBank(example.id, "改名") }.isFailure)
        assertTrue(runCatching { repo.moveBank(example.id, subject.id, chapter.id, null) }.isFailure)
        assertTrue(runCatching { repo.deleteBank(example.id) }.isFailure)
        assertEquals(ExampleBanks.NAME, repo.exampleBank(section.id)?.name)
    }

    @Test fun deletingSectionRemovesItsExampleBankAndQuestions() {
        val example = repo.exampleBank(section.id)!!
        val q = question("1")
        repo.saveQuestion(example.id, q)
        assertEquals(1, repo.exampleBank(section.id)?.questions?.size)
        repo.deleteSection(section.id)
        assertNull(repo.exampleBank(section.id))
        assertTrue(repo.banks.none { it.id == example.id })
        assertTrue(repo.noteFor(q.id).blocks.isEmpty())
    }

    @Test fun deletingSectionCascadesOrdinaryBanksExampleBankAndKnowledge() {
        val regular = repo.createBank("普通题库", subject.id, chapter.id, section.id)
        val k = repo.createKnowledge(section.libraryId, "定义", "正文", sectionId = section.id)
        val q = question("1")
        repo.saveQuestionWithNote(regular.id, q, QuestionNote(q.id, listOf(k.toBlock())), true)
        val ex = repo.setQuestionAsExample(k.id, q.prompt, q.answer)!!
        val impact = repo.previewDelete(DeleteTarget.Section(section.id))!!
        assertEquals(1, impact.regularBankCount)
        assertEquals(1, impact.exampleBankCount)
        assertEquals(2, impact.questionCount)
        assertEquals(1, impact.exampleQuestionCount)
        assertEquals(1, impact.knowledgeCount)

        repo.deleteSection(section.id)
        assertTrue(repo.knowledgeSections.none { it.id == section.id })
        assertTrue(repo.banks.none { it.id == regular.id || it.id == ex.bankId })
        assertTrue(repo.knowledge.none { it.id == k.id })
        assertTrue(repo.noteFor(q.id).blocks.isEmpty())
    }

    @Test fun ordinaryQuestionCanBeCopiedAsExampleFromItsKnowledgePage() {
        val knowledge = repo.createKnowledge(section.libraryId, "定义域", "定义域正文", sectionId = section.id)
        val regularBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val original = question("3")
        repo.saveQuestionWithNote(regularBank.id, original, QuestionNote(original.id, listOf(knowledge.toBlock())), true)

        val example = repo.setQuestionAsExample(knowledge.id, original.prompt, original.answer)
        assertNotNull(example)
        assertEquals(repo.exampleBank(section.id)?.id, example!!.bankId)
        assertEquals(original.prompt, example.question.prompt)
        assertEquals(original.answer, example.question.answer)
        assertEquals(listOf(knowledge.id), repo.noteFor(example.question.id).blocks.map { it.knowledgeId })
        assertEquals(2, repo.knowledgeReferences(knowledge.id).size)
        assertEquals(1, repo.banks.first { it.id == regularBank.id }.questions.size)

        assertNull(repo.setQuestionAsExample(knowledge.id, original.prompt, original.answer))
        assertEquals(1, repo.exampleBank(section.id)?.questions?.size)
    }

    @Test fun setExampleRejectsIncompleteQuestion() {
        val knowledge = repo.createKnowledge(section.libraryId, "值域", "值域正文", sectionId = section.id)
        val empty = QuestionContent.Blocks(emptyList())
        assertTrue(runCatching { repo.setQuestionAsExample(knowledge.id, empty, QuestionContent.Markdown("答案")) }.isFailure)
        assertEquals(0, repo.exampleBank(section.id)?.questions?.size)
    }

    @Test fun boundQuestionCanBeSetAsExampleFromKnowledgeReferences() {
        val knowledge = repo.createKnowledge(section.libraryId, "对应关系", "对应关系正文", sectionId = section.id)
        val other = repo.createKnowledge(section.libraryId, "反函数", "反函数正文", sectionId = section.id)
        val regularBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val original = question("4")
        repo.saveQuestionWithNote(regularBank.id, original, QuestionNote(original.id, listOf(knowledge.toBlock())), true)
        val ref = repo.knowledgeReferences(knowledge.id).single()

        val example = repo.setQuestionAsExample(knowledge.id, ref)
        assertNotNull(example)
        assertEquals(original.prompt, example!!.question.prompt)
        assertEquals(listOf(knowledge.id), repo.noteFor(example.question.id).blocks.map { it.knowledgeId })
        assertTrue(runCatching { repo.setQuestionAsExample(other.id, ref) }.isFailure)
    }

    @Test fun examplesSortFirstAndStayLinkedFromBothSides() {
        val knowledge = repo.createKnowledge(section.libraryId, "定义域", "定义域正文", sectionId = section.id)
        val other = repo.createKnowledge(section.libraryId, "值域", "值域正文", sectionId = section.id)
        val exampleBank = repo.exampleBank(section.id)!!
        val example = question("1")
        repo.saveQuestionWithNote(exampleBank.id, example, QuestionNote(example.id, listOf(knowledge.toBlock(), other.toBlock())), true)
        val regularBank = repo.createBank("课后题", subject.id, chapter.id, section.id)
        val ordinary = question("2")
        repo.saveQuestionWithNote(regularBank.id, ordinary, QuestionNote(ordinary.id, listOf(knowledge.toBlock())), true)

        assertEquals(listOf(example.id, ordinary.id), repo.knowledgeReferences(knowledge.id).map { it.question.id })
        assertEquals(listOf(example.id), repo.knowledgeReferences(other.id).map { it.question.id })
        assertTrue(repo.knowledgeTags(example.id).map { it.id }.containsAll(listOf(knowledge.id, other.id)))
        assertTrue(repo.isExampleBank(repo.knowledgeReferences(knowledge.id).first().bankId))
    }

    @Test fun saveQuestionWithNoteAndExamplesCommitsAtomicallyWithSequentialNumbersAndRemoval() {
        val first = repo.createKnowledge(section.libraryId, "单调性", "单调性正文", sectionId = section.id)
        val regularBank = repo.createBank("同步练习", subject.id, chapter.id, section.id)
        val firstBlock = first.toBlock("blk-1")
        val secondBlock = NoteBlock(
            id = "blk-2",
            kind = NoteBlockKind.MARKDOWN,
            title = "奇偶性",
            text = "奇偶性正文",
            destinationLibraryId = section.libraryId,
            destinationSectionId = section.id
        )
        val q = Question(
            number = "7",
            prompt = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "综合题面"))),
            answer = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "综合答案")))
        )
        val result = repo.saveQuestionWithNoteAndExamples(
            bankId = regularBank.id,
            question = q,
            note = QuestionNote(q.id, listOf(firstBlock, secondBlock)),
            exampleBlockIds = setOf("blk-1", "blk-2"),
            requireTitles = true
        )
        assertEquals(2, result.createdExamples)
        assertEquals(0, result.alreadyExampleCount)
        val exampleQuestions = repo.exampleBank(section.id)!!.questions
        assertEquals(listOf("1", "2"), exampleQuestions.map { it.number })

        val foundViaMarkdown = repo.findExampleQuestion(first.id, QuestionContent.Markdown("综合题面"), QuestionContent.Markdown("综合答案"))
        assertNotNull(foundViaMarkdown)

        val repeat = repo.saveQuestionWithNoteAndExamples(
            bankId = regularBank.id,
            question = q,
            note = repo.noteFor(q.id),
            exampleBlockIds = setOf(repo.noteFor(q.id).blocks.first().id),
            requireTitles = true
        )
        assertEquals(0, repeat.createdExamples)
        assertEquals(1, repeat.alreadyExampleCount)

        repo.removeExampleQuestion(foundViaMarkdown!!.bankId, foundViaMarkdown.question.id)
        assertNull(repo.findExampleQuestion(first.id, q.prompt, q.answer))
        assertEquals(1, repo.banks.first { it.id == regularBank.id }.questions.size)
        assertEquals(2, repo.noteFor(q.id).blocks.size)
    }

    @Test fun modalExampleDraftStorePreservesActiveKnowledgeAndQuestionEditors() {
        val knowledge = repo.createKnowledge(section.libraryId, "例题草稿隔离", "正文", sectionId = section.id)
        val exampleBank = repo.exampleBank(section.id)!!
        val regularBank = repo.createBank("练习题库", subject.id, chapter.id, section.id)
        val knowledgeStore = KnowledgeDraftStore(context)
        val editorStore = EditorDraftStore(context)

        val kDraft = KnowledgeEditorDraft.from(knowledge)
        assertTrue(knowledgeStore.openRoot(kDraft))
        assertEquals("KNOWLEDGE", knowledgeStore.activeType())

        val exQuestion = question("1")
        val exDraft = EditorDraft(
            bankId = exampleBank.id,
            question = exQuestion,
            note = QuestionNote(exQuestion.id, listOf(knowledge.toBlock())),
            dirty = true,
            origin = "EXAMPLE:${knowledge.id}",
            newQuestion = true
        )
        assertTrue(editorStore.write(exDraft, flush = true))
        assertEquals("KNOWLEDGE", knowledgeStore.activeType())
        assertEquals(exQuestion.id, editorStore.read(exampleBank.id, null, "EXAMPLE:${knowledge.id}")?.question?.id)

        editorStore.clear(exampleBank.id, exQuestion.id)
        assertEquals("KNOWLEDGE", knowledgeStore.activeType())
        assertNull(editorStore.read(exampleBank.id, exQuestion.id, "EXAMPLE:${knowledge.id}"))

        // Also ensure EXAMPLE_VIEW does not clobber an active regular question editor.
        val normalQ = question("9")
        assertTrue(
            editorStore.write(
                EditorDraft(regularBank.id, normalQ, QuestionNote(normalQ.id), dirty = true, origin = "BANK", newQuestion = true),
                flush = true
            )
        )
        assertEquals("QUESTION", knowledgeStore.activeType())
        val viewQ = question("2")
        assertTrue(
            editorStore.write(
                EditorDraft(exampleBank.id, viewQ, QuestionNote(viewQ.id), dirty = true, origin = "EXAMPLE_VIEW:${viewQ.id}", newQuestion = false),
                flush = true
            )
        )
        assertEquals("QUESTION", knowledgeStore.activeType())
        assertEquals(normalQ.id, editorStore.read()?.question?.id)
        editorStore.clear(exampleBank.id, viewQ.id)
        assertEquals("QUESTION", knowledgeStore.activeType())
        assertEquals(normalQ.id, editorStore.read()?.question?.id)
    }
}
