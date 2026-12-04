package com.yiqiu.subjectivequiz.ui

import com.yiqiu.subjectivequiz.model.*
import org.junit.Assert.*
import org.junit.Test

class KnowledgeImportTest {
    @Test fun appendRetainsDraftTextOrderAndSourceIdsAndDeduplicatesSelections() {
        val existing = KnowledgeEntry(id = "existing", title = "已引用", markdown = "正文")
        val local = NoteBlock(id = "local", kind = NoteBlockKind.MARKDOWN, text = "未命名草稿")
        val note = QuestionNote("q", listOf(existing.toBlock("original"), local))
        val incoming = KnowledgeEntry(id = "source", title = "图片知识", markdown = "", libraryId = "source-library",
            kind = NoteBlockKind.IMAGES, images = listOf(QuestionImage(id = "image", localPath = "image.jpg")))
        val result = appendKnowledge(note, listOf(existing, incoming, incoming))
        assertEquals(note.blocks, result.blocks.take(2))
        assertEquals(3, result.blocks.size)
        assertEquals(incoming.id, result.blocks.last().knowledgeId)
        assertEquals(incoming.images, result.blocks.last().images)
        assertEquals(listOf(existing.toBlock("original"), local), note.blocks)
        assertSame(result, appendKnowledge(result, listOf(existing, incoming)))
    }
}
