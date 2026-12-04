package com.yiqiu.subjectivequiz.model

import org.junit.Assert.*
import org.junit.Test

class KnowledgeReviewScopeTest {
    private val basics = listOf(BasicSubject("math", "数学"), BasicSubject("physics", "物理"))
    private val composites = listOf(CompositeSubject("exam", "综合", listOf("math", "physics")))
    private val chapters = listOf(SubjectChapter("ca", "math", "1", "第一章", 0), SubjectChapter("cb", "math", "2", "第二章", 1), SubjectChapter("cc", "physics", "1", "第一章", 0))
    private val sections = chapters.map { SubjectSection(it.id.removePrefix("c"), it.basicSubjectId, it.id, "${it.number}.1", "第一节", 0) }
    private val points = sections.mapIndexed { i, c -> KnowledgeEntry("p$i", c.basicSubjectId, "知识$i", "正文", libraryId = c.libraryId, sectionId = c.id) }
    private fun descendants(id: String) = KnowledgeReviewScope.sectionsForSubject(id, basics, composites, sections)

    @Test fun wholeBasicAndWholeCompositeResolveToSharedChapters() {
        assertEquals(setOf("a", "b"), descendants("math")); assertEquals(setOf("a", "b", "c"), descendants("exam"))
        assertTrue(descendants("missing").isEmpty())
    }
    @Test fun partialSelectionBecomesFullThenUnselected() {
        val full = KnowledgeReviewScope.toggle(setOf("a"), descendants("math"))
        assertEquals(setOf("a", "b"), full)
        assertTrue(KnowledgeReviewScope.toggle(full, descendants("math")).isEmpty())
    }
    @Test fun crossSubjectSelectionAndCompositeOverlapNeverDuplicateKnowledge() {
        val selected = descendants("math") + descendants("exam")
        assertEquals(listOf("p0", "p1", "p2"), KnowledgeReviewScope.entries(selected, basics, chapters, sections, points + points).map { it.id })
    }
    @Test fun clearingSharedCompositeUpdatesTheSameBasicSelection() {
        assertTrue(KnowledgeReviewScope.toggle(descendants("math") + descendants("exam"), descendants("exam")).isEmpty())
    }
    @Test fun deletedAndInvalidChaptersNeverEnterTheQueue() {
        val result = KnowledgeReviewScope.entries(setOf("a", "missing"), basics, chapters, sections, points + points[0].copy(id = "invalid", subjectId = "physics"))
        assertEquals(listOf("p0"), result.map { it.id })
        assertTrue(KnowledgeReviewScope.entries(emptySet(), basics, chapters, sections, points).isEmpty())
    }
    @Test fun sequentialReviewFollowsSubjectChapterAndPointOrder() {
        val extra = points[0].copy(id = "later", order = 2)
        assertEquals(listOf("p0", "later", "p1", "p2"), KnowledgeReviewScope.entries(descendants("exam"), basics, chapters.reversed(), sections.reversed(), (points + extra).reversed()).map { it.id })
    }
}
