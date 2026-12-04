package com.yiqiu.subjectivequiz.model

import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChapterSectionV13Test {
    private val subject = BasicSubject("computer", "计组")
    private val chapter = SubjectChapter("chapter", subject.id, "1", "系统概述", 0)
    private val section = SubjectSection("old-leaf-id", subject.id, chapter.id, "1.2", "层次结构", 0)
    private val point = KnowledgeEntry("point", subject.id, "概念", "正文", sectionId = section.id)
    private fun validate(chapters: List<SubjectChapter> = listOf(chapter), sections: List<SubjectSection> = listOf(section), banks: List<QuizBank> = emptyList(), points: List<KnowledgeEntry> = listOf(point)) =
        SubjectCatalog.validate(listOf(subject), emptyList(), chapters, banks, points, sections = sections)

    @Test fun branchAndLeafRoundTripKeepIndependentNumbersAndPreservedLeafId() {
        assertEquals("第1章 系统概述", chapter.name)
        assertEquals("小节 1.2：层次结构", section.name)
        assertEquals("1.2", section.copy(chapterId = chapter.copy(number = "9").id).number)
        assertEquals(listOf(section), KnowledgeLearningCodec.sections(KnowledgeLearningCodec.sections(listOf(section))))
        val json = JSONObject(KnowledgeCodec.encode(listOf(point)).removePrefix("[").removeSuffix("]"))
        assertEquals(section.id, json.getString("sectionId")); assertFalse(json.has("chapterId"))
    }
    @Test fun branchAndLeafBanksHaveDifferentValidLocations() {
        val branch = QuizBank("branch-bank", "本章习题", subjectId = subject.id, chapterId = chapter.id)
        val leaf = QuizBank("leaf-bank", "小节习题", subjectId = subject.id, chapterId = chapter.id, sectionId = section.id)
        val comprehensive = QuizBank("comprehensive", "综合卷", subjectId = subject.id)
        validate(banks = listOf(branch, leaf, comprehensive))
        assertEquals(leaf, QuestionJsonCodec.parseBanks(QuestionJsonCodec.banksToJson(listOf(leaf))).value.single())
        assertTrue(runCatching { validate(banks = listOf(leaf.copy(chapterId = null))) }.isFailure)
        assertTrue(runCatching { validate(banks = listOf(leaf.copy(chapterId = "missing"))) }.isFailure)
    }
    @Test fun graphRejectsCrossSubjectSectionMissingParentAndBranchAsKnowledgeLeaf() {
        assertTrue(runCatching { validate(sections = listOf(section.copy(basicSubjectId = "other"))) }.isFailure)
        assertTrue(runCatching { validate(sections = listOf(section.copy(chapterId = "missing"))) }.isFailure)
        assertTrue(runCatching { validate(points = listOf(point.copy(sectionId = chapter.id))) }.isFailure)
    }
    @Test fun siblingNumbersMustBeUniqueWhileSortOrderIsIndependent() {
        validate(chapters = listOf(chapter.copy(number = "10", order = 1), chapter.copy(id = "zero", number = "0", order = 0)))
        assertTrue(runCatching { validate(chapters = listOf(chapter, chapter.copy(id = "duplicate", order = 1))) }.isFailure)
        assertTrue(runCatching { validate(sections = listOf(section, section.copy(id = "duplicate", order = 1))) }.isFailure)
        validate(sections = listOf(section.copy(number = "19.3")))
    }
}
