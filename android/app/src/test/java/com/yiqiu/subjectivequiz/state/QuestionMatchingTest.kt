package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuestionMatchingTest {
    private fun entry(id: String, library: String = "root") = KnowledgeEntry(id = id, libraryId = library, title = "知识$id", markdown = "知识正文$id")
    private fun question() = Question(id = "q", prompt = QuestionContent.Markdown("求极限"), answer = QuestionContent.Markdown("使用极限性质"))
    private fun reply(ids: List<String>) = JSONObject().put("matches", JSONArray().apply { ids.forEach {
        put(JSONObject().put("id", it).put("reason", "题目考查此性质")) } }).toString()

    @Test fun snapshotsInvalidateOnQuestionBodyScopeRevisionOrMembershipChanges() {
        val libs = listOf(KnowledgeLibrary("root", "库", subjectId = "math"))
        val original = QuestionKnowledgeMatching.request(question(), "math", libs, listOf(entry("a")))
        assertNotEquals(original, original.copy(question = question().copy(id = "new")))
        assertNotEquals(original, original.copy(question = question().copy(prompt = QuestionContent.Markdown("新题面"))))
        assertNotEquals(original, original.copy(subjectId = "other"))
        assertNotEquals(original, original.copy(candidates = listOf(entry("a").copy(revision = 2))))
        assertNotEquals(original, original.copy(candidates = emptyList()))
    }
    @Test fun everyBatchParticipatesEvenWhenFirstBatchReturnsTenThenResultsAreRanked() = runBlocking {
        val visited = mutableSetOf<String>(); val sizes = mutableListOf<Int>()
        val entries = (1..53).map { entry("e$it") }
        val ai = KnowledgeAi(AiTextModel { system, user ->
            assertTrue(system.contains("实际考查")); assertFalse(system.startsWith("将用户"))
            val input = JSONObject(user); assertEquals("题面", input.getString("prompt")); assertEquals("答案", input.getString("answer"))
            val batch = input.getJSONArray("entries"); sizes += batch.length()
            val ids = (0 until batch.length()).map { batch.getJSONObject(it).getString("id") }
            visited.addAll(ids); reply(ids.sortedByDescending { it.removePrefix("e").toInt() }.take(10))
        })
        val result = ai.matchQuestion("题面", "答案", entries + entries)
        assertEquals(entries.map { it.id }.toSet(), visited); assertTrue(sizes.take(4).all { it <= 16 }); assertTrue(sizes.all { it <= 32 }); assertTrue(sizes.size <= 7)
        assertTrue(result.size <= 10); assertEquals(result.size, result.map { it.id }.distinct().size)
        assertEquals("e53", result.first().id)
    }
    @Test fun modelReceivesTextOnlyAndImageKnowledgeUsesOnlyItsName() = runBlocking {
        val image = entry("image").copy(kind = NoteBlockKind.IMAGES, markdown = "旧正文不得发送", images = listOf(QuestionImage(localPath = "private/image.jpg")))
        val text = entry("text").copy(markdown = "x".repeat(1200))
        var called = 0
        val ai = KnowledgeAi(AiTextModel { _, user ->
            called++; assertFalse(user.contains("private/image.jpg")); assertFalse(user.contains("旧正文不得发送"))
            val body = JSONObject(user); assertEquals("", body.getString("answer"))
            val corpus = body.getJSONArray("entries")
            assertEquals("", corpus.getJSONObject(0).getString("text")); assertTrue(corpus.getJSONObject(0).getBoolean("titleOnly"))
            assertEquals(600, corpus.getJSONObject(1).getString("text").length)
            reply(listOf("invented", "image", "image", "text"))
        })
        assertEquals(listOf("image", "text"), ai.matchQuestion("文字说明", "", listOf(image, text)).map { it.id }); assertEquals(1, called)
        val q = question().copy(prompt = QuestionContent.Images(image.images), answer = QuestionContent.Images(image.images))
        val input = QuestionKnowledgeMatching.request(q, "math", listOf(KnowledgeLibrary("root", "库", subjectId = "math")), listOf(image), "图片的题目说明")
        assertEquals("图片的题目说明", input.promptText); assertEquals("", input.answerText)
    }
    @Test fun emptyInputAndEmptyCorpusNeverCallModel() = runBlocking {
        val ai = KnowledgeAi(AiTextModel { _, _ -> error("must not call") })
        assertTrue(ai.matchQuestion("题面", "", emptyList()).isEmpty())
        assertTrue(runCatching { ai.matchQuestion(" ", "", listOf(entry("a"))) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(ai.matchQuestion("题面", "", listOf(entry("a").copy(needsNaming = true))).isEmpty())
    }
    @Test fun malformedResponseFailsInsteadOfAssociatingAnything() = runBlocking {
        for (raw in listOf("not json", "{}", "{\"matches\":[5]}", "{\"matches\":[{\"id\":\"a\"}]}")) {
            assertNotNull(runCatching { KnowledgeAi(AiTextModel { _, _ -> raw }).matchQuestion("题面", "", listOf(entry("a"))) }.exceptionOrNull())
        }
    }
    @Test fun cancellationAlsoRejectsUncooperativeLateResponses() = runBlocking {
        var calls = 0
        val job = async { KnowledgeAi(AiTextModel { _, _ ->
            calls++; withContext(NonCancellable) { delay(80) }; reply(listOf("a"))
        }).matchQuestion("题面", "", listOf(entry("a"))) }
        delay(10); job.cancel()
        assertTrue(runCatching { job.await() }.exceptionOrNull() is CancellationException); assertEquals(1, calls)
    }
}
