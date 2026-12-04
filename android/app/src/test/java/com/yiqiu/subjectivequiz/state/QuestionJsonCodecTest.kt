package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import org.junit.Assert.*
import org.junit.Test

class QuestionJsonCodecTest {
    @Test fun rejectsMalformedBankEntriesAndUnknownContentKinds() {
        assertTrue(runCatching { QuestionJsonCodec.parseBanks("[42]") }.isFailure)
        assertTrue(runCatching { QuestionJsonCodec.parseContent(org.json.JSONObject().put("kind", "unsupported")) }.isFailure)
    }
    @Test fun searchIncludesTextPastPreviewLimit() {
        val content = QuestionContent.Markdown("a".repeat(120) + "搜索关键字")
        assertFalse(content.summary().contains("搜索关键字"))
        assertTrue(content.searchText().contains("搜索关键字"))
    }
    @Test fun markdownAndImagesRoundTripInAllCombinations() {
        val md = QuestionContent.Markdown("# 题目\n\n\$x^2\$")
        val images = QuestionContent.Images(listOf(
            QuestionImage(localPath="/tmp/a.webp",order=0),
            QuestionImage(localPath="/tmp/b.webp",order=1,scanFilter=ScanFilter.BLACK_WHITE)
        ))
        listOf(md to md, md to images, images to md, images to images).forEachIndexed { i, pair ->
            val bank=QuizBank(name="测试",questions=listOf(Question(number="${i+1}",prompt=pair.first,answer=pair.second)))
            val json=QuestionJsonCodec.banksToJson(listOf(bank))
            assertFalse(json.contains("\"type\""));assertFalse(json.contains("options"));assertFalse(json.contains("analysis"))
            val restored=QuestionJsonCodec.parseBanks(json).value.single().questions.single()
            assertEquals(pair.first,restored.prompt);assertEquals(pair.second,restored.answer)
        }
    }

    @Test fun emptyAnswerIsNotReady() {
        val question=Question(number="1",prompt=QuestionContent.Markdown("题面"),answer=QuestionContent.Markdown(""),status=QuestionStatus.NEEDS_ANSWER)
        assertFalse(question.isReady())
    }

    @Test fun bankSubjectIdRoundTrips() {
        val bank = QuizBank(name = "线代", subjectId = "s-1", questions = listOf(
            Question(number = "1", prompt = QuestionContent.Markdown("题"), answer = QuestionContent.Markdown("答"))
        ))
        val restored = QuestionJsonCodec.parseBanks(QuestionJsonCodec.banksToJson(listOf(bank))).value.single()
        assertEquals("s-1", restored.subjectId)
    }

    @Test fun notesRoundTripMixedBlocks() {
        val note = QuestionNote("q-1", listOf(
            NoteBlock(id = "b1", kind = NoteBlockKind.MARKDOWN, text = "思路：先证存在性"),
            NoteBlock(id = "b2", kind = NoteBlockKind.IMAGES, images = listOf(QuestionImage(id = "i1", localPath = "/tmp/a.webp", order = 0)))
        ))
        val restored = QuestionJsonCodec.parseNotes(QuestionJsonCodec.notesToJson(listOf(note))).single()
        assertEquals("q-1", restored.questionId)
        assertEquals(2, restored.blocks.size)
        assertEquals(NoteBlockKind.MARKDOWN, restored.blocks[0].kind)
        assertEquals("思路：先证存在性", restored.blocks[0].text)
        assertEquals(NoteBlockKind.IMAGES, restored.blocks[1].kind)
        assertEquals("/tmp/a.webp", restored.blocks[1].images.single().localPath)
    }
}
