package com.yiqiu.subjectivequiz.model

import com.yiqiu.subjectivequiz.state.DraftNoteCodec
import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import org.junit.Assert.*
import org.junit.Test

class SubjectCatalogTest {
    private val math = BasicSubject("math", "数学")
    private val physics = BasicSubject("physics", "物理")
    private val composite = CompositeSubject("exam", "综合", listOf("math", "physics"))
    private val chapter = SubjectChapter("chapter", math.id, "1", "第一章", 0)
    private val section = SubjectSection("section", math.id, chapter.id, "1.1", "第一节", 0)
    private val entry = KnowledgeEntry("point", math.id, "定义", "知识正文", libraryId = subjectKnowledgeLibraryId(math.id), sectionId = section.id)
    private val question = Question("q", prompt = QuestionContent.Markdown("题目"), answer = QuestionContent.Markdown("答案"))
    private fun invalid(block: () -> Unit) { assertTrue(runCatching(block).isFailure) }

    @Test fun typedSubjectsRoundTripAndOnlyBasicSubjectsOwnLibraries() {
        assertEquals(listOf(math, physics), SubjectCatalog.basics(SubjectCatalog.basics(listOf(math, physics))))
        assertEquals(listOf(composite), SubjectCatalog.composites(SubjectCatalog.composites(listOf(composite))))
        assertEquals(listOf("math", "physics"), SubjectCatalog.libraries(listOf(math, physics)).map { it.subjectId })
        assertEquals(listOf(chapter), KnowledgeLearningCodec.chapters(KnowledgeLearningCodec.chapters(listOf(chapter))))
    }

    @Test fun compositeCannotBeEmptyContainItselfOrContainAnotherComposite() {
        listOf(emptyList(), listOf("exam"), listOf("unknown"), listOf("math", "math")).forEach { ids ->
            invalid { SubjectCatalog.validate(listOf(math), listOf(composite.copy(basicSubjectIds = ids)), emptyList(), emptyList(), emptyList()) }
        }
    }

    @Test fun chapterIsSharedAndCompositeBankCannotOwnChapter() {
        val bank = QuizBank("bank", "课后习题", subjectId = math.id, questions = listOf(question), chapterId = chapter.id, sectionId = section.id)
        SubjectCatalog.validate(listOf(math, physics), listOf(composite), listOf(chapter), listOf(bank), listOf(entry), listOf(QuestionNote(question.id, listOf(entry.toBlock()))), sections = listOf(section))
        invalid { SubjectCatalog.validate(listOf(math, physics), listOf(composite), listOf(chapter), listOf(bank.copy(subjectId = composite.id)), listOf(entry), sections = listOf(section)) }
        invalid { SubjectCatalog.validate(listOf(math, physics), emptyList(), listOf(chapter), listOf(bank.copy(subjectId = physics.id)), listOf(entry), sections = listOf(section)) }
        assertEquals(chapter.id, QuestionJsonCodec.parseBanks(QuestionJsonCodec.banksToJson(listOf(bank))).value.single().chapterId)
    }

    @Test fun knowledgeRequiresAnExistingBasicSubjectChapter() {
        invalid { SubjectCatalog.validate(listOf(math), emptyList(), listOf(chapter), emptyList(), listOf(entry.copy(sectionId = null)), sections = listOf(section)) }
        invalid { SubjectCatalog.validate(listOf(math), emptyList(), listOf(chapter), emptyList(), listOf(entry.copy(subjectId = "unknown")), sections = listOf(section)) }
        invalid { SubjectCatalog.validate(listOf(math), emptyList(), listOf(chapter), emptyList(), listOf(entry.copy(sectionId = "missing")), sections = listOf(section)) }
    }

    @Test fun eachDraftBlockKeepsItsOwnDestinationAcrossSerialization() {
        val draft = QuestionNote("new-q", listOf(
            NoteBlock(id = "a", kind = NoteBlockKind.MARKDOWN, title = "定义", text = "正文", destinationLibraryId = "subject:math", destinationSectionId = "chapter-a"),
            NoteBlock(id = "b", kind = NoteBlockKind.MARKDOWN, title = "公式", text = "内容", destinationLibraryId = "subject:physics", destinationSectionId = "chapter-b")))
        assertEquals(draft, DraftNoteCodec.decode(DraftNoteCodec.encode(draft)))
    }

    @Test fun compositeAiScopeUsesAllMembersWithoutDuplicatingKnowledge() {
        val libraries = SubjectCatalog.libraries(listOf(math, physics))
        val other = entry.copy(id = "physics-point", subjectId = physics.id, libraryId = subjectKnowledgeLibraryId(physics.id))
        val request = QuestionKnowledgeMatching.request(question, composite.id, libraries, listOf(entry, other), basicSubjectIds = composite.basicSubjectIds.toSet())
        assertEquals(listOf(entry.id, other.id), request.candidates.map { it.id })
        assertEquals(listOf(entry.id), QuestionKnowledgeMatching.request(question, math.id, libraries, listOf(entry, other)).candidates.map { it.id })
    }
}
