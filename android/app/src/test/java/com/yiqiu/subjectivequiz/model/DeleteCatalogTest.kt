package com.yiqiu.subjectivequiz.model

import org.junit.Assert.*
import org.junit.Test

class DeleteCatalogTest {
    @Test fun impactHasContentDetectsNonEmptyCascade() {
        val empty = DeleteImpact(targetTitle = "空章节", targetKindLabel = "章节")
        assertFalse(empty.hasContent)
        assertFalse(empty.requiresExtraConfirm)

        val occupied = DeleteImpact(
            targetTitle = "高数",
            targetKindLabel = "基础科目",
            chapterCount = 2,
            sectionCount = 4,
            regularBankCount = 3,
            questionCount = 12,
            knowledgeCount = 8,
            requiresExtraConfirm = true
        )
        assertTrue(occupied.hasContent)
        assertTrue(occupied.requiresExtraConfirm)
    }

    @Test fun compositeUpdateImpactTracksUnlinks() {
        assertFalse(CompositeUpdateImpact().hasUnlinks)
        assertTrue(CompositeUpdateImpact(removedSubjectNames = listOf("线代"), unlinkedQuestionCount = 2).hasUnlinks)
        assertTrue(CompositeUpdateImpact(removedSubjectNames = listOf("线代"), affectedDraftCount = 1).hasUnlinks)
    }
}
