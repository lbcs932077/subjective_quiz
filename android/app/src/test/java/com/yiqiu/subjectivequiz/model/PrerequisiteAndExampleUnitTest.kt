package com.yiqiu.subjectivequiz.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrerequisiteAndExampleUnitTest {
    private val libraryId = "subject:math"

    private fun entry(id: String, title: String, prerequisites: List<String> = emptyList(), revision: Int = 1) =
        KnowledgeEntry(
            id = id,
            subjectId = "math",
            libraryId = libraryId,
            sectionId = "sec-1",
            title = title,
            markdown = "$title 正文",
            revision = revision,
            prerequisiteIds = prerequisites
        )

    @Test
    fun semanticEqualsMatchesEquivalentMarkdownAndBlocks() {
        val markdown = QuestionContent.Markdown("求函数 \$f(x)=\\sqrt{x}\$ 的定义域")
        val blocks = QuestionContent.Blocks(
            listOf(
                KnowledgeContentBlock(id = "custom-1", kind = NoteBlockKind.MARKDOWN, text = "求函数 \$f(x)=\\sqrt{x}\$ 的定义域"),
                KnowledgeContentBlock(id = "empty-2", kind = NoteBlockKind.MARKDOWN, text = "   ")
            )
        )
        assertTrue(markdown.semanticEquals(blocks))
        assertTrue(blocks.semanticEquals(markdown))

        val changed = QuestionContent.Blocks(listOf(KnowledgeContentBlock(id = "custom-1", text = "求值域")))
        assertFalse(markdown.semanticEquals(changed))
    }

    @Test
    fun semanticEqualsDistinguishesImageDifferences() {
        val a = QuestionContent.Images(listOf(QuestionImage(id = "1", localPath = "/a.png", order = 0)))
        val b = QuestionContent.Blocks(
            listOf(KnowledgeContentBlock(kind = NoteBlockKind.IMAGES, images = listOf(QuestionImage(id = "2", localPath = "/a.png", order = 0))))
        )
        val c = QuestionContent.Images(listOf(QuestionImage(id = "1", localPath = "/b.png", order = 0)))
        assertTrue(a.semanticEquals(b))
        assertFalse(a.semanticEquals(c))
    }

    @Test
    fun knowledgeBaselineDetectsPrerequisiteChanges() {
        val base = entry("k1", "导数", prerequisites = listOf("k0"))
        val unchanged = base.toBlock("b1")
        assertTrue(base.baseline().matches(unchanged))

        val added = unchanged.copy(prerequisiteIds = listOf("k0", "k2"))
        assertFalse(base.baseline().matches(added))

        val duplicateOnly = unchanged.copy(prerequisiteIds = listOf("k0", "k0"))
        assertTrue(base.baseline().matches(duplicateOnly))
    }

    @Test
    fun knowledgeChangesPreparePersistsPrerequisitesAndRejectsCycles() {
        val a = entry("a", "集合")
        val b = entry("b", "函数", prerequisites = listOf("a"))
        val newBlock = NoteBlock(
            id = "nb",
            kind = NoteBlockKind.MARKDOWN,
            title = "单调性",
            text = "单调性定义",
            prerequisiteIds = listOf("b", "b")
        )
        val prepared = KnowledgeChanges.prepare(QuestionNote("q1", listOf(newBlock)), listOf(a, b), "math", libraryId = libraryId)
        val created = prepared.entries.first { it.title == "单调性" }
        assertEquals(listOf("b"), created.prerequisiteIds)
        assertEquals(listOf("b"), prepared.note.blocks.single().prerequisiteIds)

        val cycleBlock = a.toBlock("ba").copy(prerequisiteIds = listOf("b"))
        assertTrue(runCatching {
            KnowledgeChanges.prepare(QuestionNote("q1", listOf(cycleBlock)), listOf(a, b), "math", libraryId = libraryId)
        }.isFailure)
    }

    @Test
    fun reconcileRemapsRedirectedAndDropsDeletedDraftPrerequisites() {
        val kept = entry("kept", "极限")
        val mergedTarget = entry("target", "连续")
        val otherLib = entry("other", "力学").copy(subjectId = "phy", libraryId = "subject:phy")
        val draftBlock = NoteBlock(
            id = "draft-1",
            kind = NoteBlockKind.MARKDOWN,
            title = "可导",
            text = "正文",
            destinationLibraryId = libraryId,
            prerequisiteIds = listOf("kept", "merged-old", "deleted", "other", "kept")
        )
        val result = KnowledgeDraftSync.reconcile(
            note = QuestionNote("q1", listOf(draftBlock)),
            entries = listOf(kept, mergedTarget, otherLib),
            redirects = mapOf("merged-old" to "target")
        )
        assertEquals(listOf("kept", "target"), result.note.blocks.single().prerequisiteIds)
    }

    @Test
    fun reconcileDoesNotConflictWhenDeletedPrerequisiteIsPrunedOnDirtyBlock() {
        val target = entry("parent", "导数应用", prerequisites = emptyList(), revision = 2)
        val oldBase = KnowledgeBaseline(
            knowledgeId = "parent",
            revision = 1,
            title = "导数应用",
            text = "导数应用 正文",
            kind = NoteBlockKind.MARKDOWN,
            images = emptyList(),
            prerequisiteIds = listOf("deleted-prereq")
        )
        val dirtyBlock = NoteBlock(
            id = "b-parent",
            kind = NoteBlockKind.MARKDOWN,
            title = "导数应用（修订）",
            text = "导数应用 正文",
            knowledgeId = "parent",
            knowledgeRevision = 1,
            syncBaseline = oldBase,
            prerequisiteIds = listOf("deleted-prereq")
        )
        val reconciled = KnowledgeDraftSync.reconcile(QuestionNote("q1", listOf(dirtyBlock)), listOf(target)).note.blocks.single()
        assertFalse(reconciled.syncConflict)
        assertEquals(2, reconciled.knowledgeRevision)
        assertEquals(emptyList<String>(), reconciled.prerequisiteIds)
    }

    @Test
    fun examplePromptSummaryExtractsCleanMarkdownOrImageFallback() {
        val md = QuestionContent.Markdown("\n### **求极限** \$\\lim_{x\\to 0}\\frac{\\sin x}{x}\$\n第二行")
        assertEquals("求极限 \$\\lim_{x\\to 0}\\frac{\\sin x}{x}\$", com.yiqiu.subjectivequiz.ui.examplePromptSummary(md))

        val quote = QuestionContent.Blocks(listOf(KnowledgeContentBlock(text = "> 已知连续函数满足条件")))
        assertEquals("已知连续函数满足条件", com.yiqiu.subjectivequiz.ui.examplePromptSummary(quote))

        val images = QuestionContent.Images(
            listOf(
                QuestionImage(id = "1", localPath = "/a.png", order = 0),
                QuestionImage(id = "2", localPath = "/b.png", order = 1)
            )
        )
        assertEquals("图片题面（共 2 张）", com.yiqiu.subjectivequiz.ui.examplePromptSummary(images))
    }
}
