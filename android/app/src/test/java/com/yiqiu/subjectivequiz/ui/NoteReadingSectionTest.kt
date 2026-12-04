package com.yiqiu.subjectivequiz.ui

import com.yiqiu.subjectivequiz.model.NoteBlock
import com.yiqiu.subjectivequiz.model.NoteBlockKind
import org.junit.Assert.*
import org.junit.Test

class NoteReadingSectionTest {
    @Test fun headingsRemainInsideTheirOriginalPassage() {
        val block = NoteBlock(id = "passage", kind = NoteBlockKind.MARKDOWN, text = "# 标题一\n正文\n## 标题二")
        val parts = noteReadingSection(block, listOf(MarkdownBlock(MarkdownKind.HEADING, "标题一"),
            MarkdownBlock(MarkdownKind.BODY, "正文"), MarkdownBlock(MarkdownKind.HEADING, "标题二")))
        assertEquals(listOf("passage", "passage", "passage"), parts.map { it.sectionId })
        assertEquals(listOf(true, false, false), parts.map { it.isFirst })
        assertEquals(listOf(false, false, true), parts.map { it.isLast })
        assertEquals(listOf("passage:0", "passage:1", "passage:2"), parts.map { it.key })
        assertEquals("# 标题一\n正文\n## 标题二", block.text)
    }
    @Test fun eachPassageHasIndependentBoundariesAndStableKeys() {
        val markdown = listOf(MarkdownBlock(MarkdownKind.BODY, "正文"))
        val first = NoteBlock(id = "one", kind = NoteBlockKind.MARKDOWN)
        val image = NoteBlock(id = "photo", kind = NoteBlockKind.IMAGES)
        val last = NoteBlock(id = "two", kind = NoteBlockKind.MARKDOWN)
        val parts = noteReadingSection(first, markdown) + noteReadingSection(image) + noteReadingSection(last, markdown)
        assertEquals(listOf("one", "photo", "two"), parts.map { it.sectionId })
        assertTrue(parts.all { it.isFirst && it.isLast })
        assertEquals(image, parts[1].images)
        assertEquals(parts[2], noteReadingSection(last, markdown).single())
        assertEquals(3, parts.map { it.key }.distinct().size)
    }
    @Test fun emptyPassageStillHasOneCompleteCard() {
        val part = noteReadingSection(NoteBlock(id = "empty", kind = NoteBlockKind.MARKDOWN)).single()
        assertEquals("empty:empty", part.key)
        assertTrue(part.isFirst && part.isLast)
        assertNull(part.markdown)
        assertNull(part.images)
    }
    @Test fun largePassageRetainsVirtualizableParts() {
        val parts = noteReadingSection(NoteBlock(id = "long", kind = NoteBlockKind.MARKDOWN),
            (1..500).map { MarkdownBlock(MarkdownKind.BODY, "第 $it 段") })
        assertEquals(500, parts.size)
        assertEquals(1, parts.count { it.isFirst })
        assertEquals(1, parts.count { it.isLast })
        assertEquals("第 500 段", parts.last().markdown!!.text)
    }
}
