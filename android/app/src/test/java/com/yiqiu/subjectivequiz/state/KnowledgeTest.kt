package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeTest {
    @Test fun blocksRoundTripKeepIdsOrderAndExactText() {
        val content = QuestionContent.Markdown(listOf(MarkdownSection("a", "首段\n\n\$2^n\$\$A\$"), MarkdownSection("b", "第二段\n```\n\$price\n```")))
        assertEquals(content, QuestionJsonCodec.parseContent(QuestionJsonCodec.contentToJson(content)))
        val old = JSONObject().put("kind", "markdown").put("text", "# 标题\n\n正文")
        val once = QuestionJsonCodec.parseContent(old) as QuestionContent.Markdown
        assertEquals(1, once.blocks.size); assertEquals("# 标题\n\n正文", once.text)
        assertEquals(once, QuestionJsonCodec.parseContent(old))
    }
    @Test fun newUnnamedKnowledgeFailsWithoutChangingInput() {
        val note = QuestionNote("q", listOf(NoteBlock(id = "b", kind = NoteBlockKind.MARKDOWN, text = "保留原文")))
        assertThrows(IllegalArgumentException::class.java) { KnowledgeChanges.prepare(note, emptyList(), "course") }
        assertNull(note.blocks.single().knowledgeId); assertEquals("保留原文", note.blocks.single().text)
    }
    @Test fun legacyMigrationIsIdempotentAndDoesNotMergeEqualBlocks() {
        val original = QuestionNote("q", listOf(NoteBlock(id = "a", kind = NoteBlockKind.MARKDOWN, text = "# 路径\n原文"), NoteBlock(id = "b", kind = NoteBlockKind.MARKDOWN, text = "# 路径\n原文")))
        val first = KnowledgeChanges.prepare(original, emptyList(), "course", true)
        val second = KnowledgeChanges.prepare(first.note, first.entries, "course", true)
        assertEquals(first, second); assertEquals(2, first.entries.size)
        assertEquals(original.blocks.map { it.id }, first.note.blocks.map { it.id })
        assertEquals(original.blocks.map { it.text }, first.note.blocks.map { it.text })
        assertEquals("路径", first.note.blocks.first().title)
    }
    @Test fun sharedRevisionPropagatesAndStaleDraftCannotOverwriteIt() {
        val e = KnowledgeEntry(id = "entry", title = "树", markdown = "原文")
        val block = NoteBlock(id = "block", kind = NoteBlockKind.MARKDOWN, title = "树", text = "新文", knowledgeId = e.id, knowledgeRevision = 1)
        val saved = KnowledgeChanges.prepare(QuestionNote("q", listOf(block)), listOf(e), null)
        assertEquals(2, saved.entries.single().revision)
        assertEquals("新文", KnowledgeChanges.resolve(block.copy(text = "旧缓存"), saved.entries).text)
        assertThrows(KnowledgeConflict::class.java) { KnowledgeChanges.prepare(QuestionNote("q", listOf(block.copy(text = "冲突正文"))), saved.entries, null) }
        val independent = KnowledgeChanges.prepare(QuestionNote("q", listOf(KnowledgeChanges.independent(block).copy(title = "树的独立副本"))), saved.entries, null)
        assertEquals(2, independent.entries.size); assertEquals(saved.entries.single(), independent.entries.first())
    }
    @Test fun clearingReferencePreservesCanonicalKnowledge() {
        val e = KnowledgeEntry(id = "entry", title = "树", markdown = "必须保留")
        val b = NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "树", text = "", knowledgeId = e.id, knowledgeRevision = 1)
        assertThrows(IllegalArgumentException::class.java) { KnowledgeChanges.prepare(QuestionNote("q", listOf(b)), listOf(e), null) }
        val result = KnowledgeChanges.prepare(QuestionNote("q", emptyList()), listOf(e), null)
        assertEquals(listOf(e), result.entries); assertTrue(result.note.blocks.isEmpty())
    }
    @Test fun aiVisitsAllBatchesAndDiscardsInventedIds() = runBlocking {
        val visited = mutableSetOf<String>()
        val entries = (1..53).map { KnowledgeEntry(id = "e$it", title = "条目$it", markdown = "其他正文$it") }
        val ai = KnowledgeAi(AiTextModel { system, user ->
            if (system.startsWith("将用户")) "{\"keywords\":[\"完全不匹配\"]}" else {
                val corpus = JSONObject(user).getJSONArray("entries")
                (0 until corpus.length()).forEach { visited += corpus.getJSONObject(it).getString("id") }
                "{\"matches\":[{\"id\":\"invented\",\"reason\":\"错误\"}]}"
            }
        })
        assertTrue(ai.search("模糊描述", entries).isEmpty())
        assertEquals(entries.map { it.id }.toSet(), visited)
    }
    @Test fun cancellationStopsAiAndConfigurationExcludesCredentials() = runBlocking {
        val ai = KnowledgeAi(AiTextModel { _, _ -> delay(10_000); "{}" })
        assertTrue(runCatching { withTimeout(30) { ai.search("测试", listOf(KnowledgeEntry(title = "树", markdown = "内容"))) } }.exceptionOrNull() is TimeoutCancellationException)
        val config = AiPreferences(true, "https://example.test/custom/v1/chat/completions", "model").validated()
        assertEquals("https://example.test/custom/v1/", config.baseUrl)
        assertFalse(config.json().has("apiKey"))
        assertThrows(IllegalArgumentException::class.java) { config.copy(baseUrl = "http://example.test/").validated() }
        Unit
    }
    @Test fun aDraftFromAnotherSubjectKeepsItsCanonicalKnowledgeId() {
        val original = KnowledgeEntry(id="point", subjectId="old", title="树", markdown="原知识", revision=3)
        val block = NoteBlock(kind=NoteBlockKind.MARKDOWN,title="树的特例",text="移动后的草稿",knowledgeId=original.id,knowledgeRevision=3)
        val prepared = KnowledgeChanges.prepare(QuestionNote("q",listOf(block)),listOf(original),"new")
        assertEquals(1,prepared.entries.size)
        assertEquals("old",prepared.entries.single().subjectId); assertEquals(original.id,prepared.note.blocks.single().knowledgeId)
        assertEquals(original.libraryId,prepared.entries.single().libraryId)
        assertEquals(4,prepared.entries.single().revision); assertEquals("移动后的草稿",prepared.entries.single().markdown)
    }

    @Test fun editingLegacyBodyDoesNotSilentlyRemoveTheNeedsNamingBadge() {
        val migration = KnowledgeChanges.prepare(QuestionNote("q",listOf(NoteBlock(id="legacy",kind=NoteBlockKind.MARKDOWN,text="无标题正文"))),emptyList(),null,true)
        val original = migration.note.blocks.single(); assertTrue(original.needsNaming)
        val bodyEdit = KnowledgeChanges.prepare(migration.note.copy(blocks=listOf(original.copy(text="仅更新正文"))),migration.entries,null)
        assertTrue(bodyEdit.entries.single().needsNaming)
        val named = KnowledgeChanges.prepare(bodyEdit.note.copy(blocks=bodyEdit.note.blocks.map { it.copy(title="树的定义",needsNaming=false) }),bodyEdit.entries,null)
        assertFalse(named.entries.single().needsNaming)
    }

}
