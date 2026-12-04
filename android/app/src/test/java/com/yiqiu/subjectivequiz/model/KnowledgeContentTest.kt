package com.yiqiu.subjectivequiz.model
import org.junit.Test
import org.junit.Assert.*
import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import com.yiqiu.subjectivequiz.state.DraftNoteCodec
class KnowledgeContentTest {
    private fun content() = listOf(KnowledgeContentBlock("a", text = "定义"), KnowledgeContentBlock("b", NoteBlockKind.IMAGES, images = listOf(QuestionImage(localPath = "/tmp/example.png"))), KnowledgeContentBlock("c", text = "推导"))
    @Test fun mixedBlocksRoundTripInOrderAndKeepSharedBaseline() {
        val entry = KnowledgeEntry(title = "混合知识", markdown = "").withContent(content())
        assertEquals(entry, KnowledgeCodec.decode(KnowledgeCodec.encode(listOf(entry))).single())
        val note = QuestionNote("question", listOf(entry.toBlock()))
        assertEquals(note.blocks.single().contentBlocks, QuestionJsonCodec.parseNotes(QuestionJsonCodec.notesToJson(listOf(note))).single().blocks.single().contentBlocks)
        assertEquals(note, DraftNoteCodec.decode(DraftNoteCodec.encode(note)))
        assertEquals("定义\n\n推导", entry.markdown); assertEquals(1, entry.images.size)
    }
    @Test fun nestedChangeConflictsAndIndependentCopyKeepsBlocks() {
        val entry = KnowledgeEntry(title = "混合知识", markdown = "").withContent(content())
        val local = entry.toBlock().withContent(entry.contentBlocks.reversed())
        assertFalse(entry.baseline().matches(local))
        assertEquals(entry.contentBlocks.reversed(), KnowledgeChanges.independent(local).contentBlocks)
        val remote = entry.copy(revision = 2).withContent(content().map { it.copy(text = it.text + "更新") })
        assertTrue(KnowledgeDraftSync.reconcile(QuestionNote("q", listOf(local)), listOf(remote)).conflicts.isNotEmpty())
    }
    @Test fun legacyKnowledgeBecomesSingleEditableBlockWithoutLosingContent() {
        val old = KnowledgeEntry(title = "旧知识", markdown = "旧正文")
        assertEquals("旧正文", old.content().single().text)
        assertEquals(old, KnowledgeCodec.decode(KnowledgeCodec.encode(listOf(old))).single())
    }
    @Test fun switchingModeRetainsBothSources() {
        val initial = KnowledgeContentBlock(text = "暂存 Markdown", images = content()[1].images)
        val image = initial.copy(kind = NoteBlockKind.IMAGES)
        assertEquals(initial, KnowledgeContentCodec.decode(KnowledgeContentCodec.encode(listOf(image))).single().copy(kind = NoteBlockKind.MARKDOWN))
    }
}
