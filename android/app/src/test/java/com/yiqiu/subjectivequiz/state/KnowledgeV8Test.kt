package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import org.junit.Assert.*
import org.junit.Test

class KnowledgeV8Test {
    private val image = QuestionImage(id = "image", localPath = "/private/image.png", order = 0)
    @Test fun imageKnowledgeRequiresNameAndRoundTripsWithoutLosingMetadata() {
        val block = NoteBlock(id = "block", kind = NoteBlockKind.IMAGES, images = listOf(image))
        assertThrows(IllegalArgumentException::class.java) { KnowledgeChanges.prepare(QuestionNote("q", listOf(block)), emptyList(), null) }
        val named = KnowledgeChanges.prepare(QuestionNote("q", listOf(block.copy(title = "手写证明"))), emptyList(), null)
        assertEquals(NoteBlockKind.IMAGES, named.entries.single().kind)
        assertEquals(listOf(image), named.entries.single().images)
        assertEquals(named.entries, KnowledgeCodec.decode(KnowledgeCodec.encode(named.entries)))
        assertEquals(named.note.blocks.single(), named.entries.single().toBlock("block"))
    }
    @Test fun imageUpdatesPropagateAndRejectStaleRevision() {
        val entry = KnowledgeEntry(id = "e", title = "证明", markdown = "", kind = NoteBlockKind.IMAGES, images = listOf(image))
        val block = entry.toBlock("block")
        val updated = KnowledgeChanges.prepare(QuestionNote("q", listOf(block.copy(images = listOf(image.copy(localPath = "/new.png"))))), listOf(entry), null)
        assertEquals(2, updated.entries.single().revision)
        assertEquals("/new.png", KnowledgeChanges.resolve(block, updated.entries).images.single().localPath)
        assertThrows(KnowledgeConflict::class.java) { KnowledgeChanges.prepare(QuestionNote("q", listOf(block)), updated.entries, null) }
    }
    @Test fun deletedReferencesCannotSilentlyRecreateKnowledgeEvenInLegacySave() {
        val block = KnowledgeEntry(id = "gone", title = "已删除", markdown = "旧文").toBlock()
        for (legacy in listOf(false, true)) assertThrows(KnowledgeConflict::class.java) {
            KnowledgeChanges.prepare(QuestionNote("q", listOf(block)), emptyList(), null, legacy)
        }
        assertEquals(1, KnowledgeChanges.prepare(QuestionNote("q", listOf(KnowledgeChanges.independent(block))), emptyList(), null).entries.size)
    }
    @Test fun legacyImagesMigrateIdempotentlyAndNeedManualNameForPublication() {
        val original = QuestionNote("q", listOf(NoteBlock(id = "image-block", kind = NoteBlockKind.IMAGES, images = listOf(image))))
        val first = KnowledgeChanges.prepare(original, emptyList(), null, true)
        assertEquals(first, KnowledgeChanges.prepare(first.note, first.entries, null, true))
        assertTrue(first.entries.single().needsNaming)
        assertEquals(original.blocks.single().images, first.note.blocks.single().images)
        assertThrows(IllegalArgumentException::class.java) { KnowledgeChanges.prepare(first.note, first.entries, null) }
        val named = first.note.copy(blocks = first.note.blocks.map { it.copy(title = "证明图", needsNaming = false) })
        assertFalse(KnowledgeChanges.prepare(named, first.entries, null).entries.single().needsNaming)
    }
}
