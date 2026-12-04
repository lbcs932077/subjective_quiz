package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class Knowledge180Test {
    private fun entry(id: String = "a", title: String = "知识$id", library: String = "lib") = KnowledgeEntry(id = id, title = title, markdown = "正文$id", libraryId = library)
    private fun note(block: NoteBlock) = QuestionNote("q", listOf(block))
    private fun reply(ids: List<String>) = JSONObject().put("matches", JSONArray().apply { ids.forEach { put(JSONObject().put("id", it).put("reason", "实际所需知识")) } }).toString()
    private fun ids(user: String): List<String> = JSONObject(user).getJSONArray("entries").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("id") } }

    @Test fun clearAndRewriteKeepsOriginalIdentityAndMetadata() {
        val e = entry().copy(sectionId = "chapter", order = 4, originKind = KnowledgeOriginKind.INDEPENDENT)
        val original = e.toBlock("block")
        val rewritten = original.copy(text = "").copy(text = "改写正文")
        val prepared = KnowledgeChanges.prepare(note(rewritten), listOf(e), null, libraryId = "lib")
        assertEquals(1, prepared.entries.size); assertEquals(e.id, prepared.note.blocks.single().knowledgeId)
        assertEquals("chapter", prepared.entries.single().sectionId); assertEquals(4, prepared.entries.single().order)
        assertEquals("改写正文", prepared.entries.single().markdown)
        assertTrue(runCatching { KnowledgeChanges.prepare(note(original.copy(text = "")), listOf(e), null) }.isFailure)
    }
    @Test fun repeatedUnboundSubmissionIsIdempotentAndExplicitCopyHasNewIdentity() {
        val block = NoteBlock(id = "stable-block", kind = NoteBlockKind.MARKDOWN, text = "正文", title = "名称")
        val first = KnowledgeChanges.prepare(note(block), emptyList(), null, libraryId = "lib")
        val repeat = KnowledgeChanges.prepare(note(block), first.entries, null, libraryId = "lib")
        assertEquals(first.entries, repeat.entries); assertEquals(first.note.blocks.single().knowledgeId, repeat.note.blocks.single().knowledgeId)
        val independent = KnowledgeChanges.independent(first.note.blocks.single()).copy(title = "新副本")
        val second = KnowledgeChanges.prepare(note(independent), first.entries, null, libraryId = "lib")
        assertEquals(2, second.entries.size); assertNotEquals(first.entries.single().id, second.note.blocks.single().knowledgeId)
    }
    @Test fun syncRefreshesCleanBlocksPreservesOtherDraftEditsAndNewBlocks() {
        val a = entry(); val b = entry("b"); val new = NoteBlock(kind = NoteBlockKind.MARKDOWN, text = "未提交", title = "新知识")
        val draft = QuestionNote("q", listOf(a.toBlock("a"), b.toBlock("b").copy(text = "本地修改"), new))
        val current = listOf(a.copy(title = "更新名称", revision = 2), b)
        val result = KnowledgeDraftSync.reconcile(draft, current)
        assertEquals("更新名称", result.note.blocks[0].title); assertEquals("本地修改", result.note.blocks[1].text)
        assertEquals(new, result.note.blocks[2]); assertTrue(result.conflicts.isEmpty())
    }
    @Test fun deletedDirtyContentIsQuarantinedAndCleanContentIsRemoved() {
        val e = entry(); val clean = e.toBlock("a")
        assertTrue(KnowledgeDraftSync.reconcile(note(clean), emptyList()).note.blocks.isEmpty())
        val result = KnowledgeDraftSync.reconcile(note(clean.copy(text = "独有修改")), emptyList())
        assertEquals("独有修改", result.note.blocks.single().text); assertTrue(result.note.blocks.single().syncConflict)
        assertTrue(runCatching { KnowledgeChanges.prepare(result.note, emptyList(), null) }.isFailure)
    }
    @Test fun remoteChangeConflictsAndRevisionOnlyMoveDoesNot() {
        val e = entry(); val local = note(e.toBlock().copy(text = "本地修改"))
        assertTrue(KnowledgeDraftSync.reconcile(local, listOf(e.copy(markdown = "其他位置修改", revision = 2))).conflicts.isNotEmpty())
        val moved = KnowledgeDraftSync.reconcile(local, listOf(e.copy(order = 3, revision = 2))).note.blocks.single()
        assertFalse(moved.syncConflict); assertEquals(2, moved.knowledgeRevision); assertEquals("本地修改", moved.text)
    }
    @Test fun redirectionDeduplicatesWithoutMovingExistingDirectTarget() {
        val a = entry(); val b = entry("b"); val standalone = NoteBlock(kind = NoteBlockKind.MARKDOWN, text = "独立", title = "独立")
        val n = QuestionNote("q", listOf(a.toBlock("a"), standalone, b.toBlock("b")))
        val result = KnowledgeDraftSync.reconcile(n, listOf(b), mapOf(a.id to b.id)).note
        assertEquals(listOf(standalone.id, "b"), result.blocks.map { it.id }); assertEquals(b.id, result.blocks.last().knowledgeId)
    }
    @Test fun oldUnknownBaselineIsConservativeAndFreshBaselineRoundTripsOnlyInDraftCodec() {
        val a = entry(); val block = a.toBlock().copy(text = "本地", syncBaseline = null, knowledgeRevision = 0)
        assertTrue(KnowledgeDraftSync.reconcile(note(block), listOf(a)).conflicts.isNotEmpty())
        val n = note(a.toBlock().copy(text = "本地", syncConflict = true))
        assertEquals(n, DraftNoteCodec.decode(DraftNoteCodec.encode(n)))
        assertFalse(QuestionJsonCodec.notesToJson(listOf(n)).contains("syncBaseline"))
        assertFalse(QuestionJsonCodec.notesToJson(listOf(n)).contains("syncConflict"))
    }
    @Test fun sameLibraryNamesAreUniqueAndCrossLibraryNamesAreAllowed() {
        assertTrue(runCatching { KnowledgeNames.validate(listOf(entry("a", "名称"), entry("b", " 名称 "))) }.isFailure)
        KnowledgeNames.validate(listOf(entry("a", "名称"), entry("b", "名称", "other")))
        val blocks = listOf(NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "重复", text = "一"), NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "重复", text = "二"))
        assertTrue(runCatching { KnowledgeChanges.prepare(QuestionNote("q", blocks), emptyList(), null, libraryId = "lib") }.isFailure)
    }
    @Test fun oldNameRepairPreservesIdsBodiesAndAvoidsSuffixCollisions() {
        val entries = listOf(entry("a", "名称"), entry("b", "名称"), entry("c", "名称（库）"), entry("d", "名称"))
        val libraries = listOf(KnowledgeLibrary("lib", "库"))
        val (next, changes) = KnowledgeNames.repair(entries, libraries)
        assertEquals(listOf("名称", "名称（库·2）", "名称（库）", "名称（库·3）"), next.map { it.title })
        assertEquals(entries.map { it.id }, next.map { it.id }); assertEquals(entries.map { it.markdown }, next.map { it.markdown })
        assertEquals(2, changes.size); KnowledgeNames.validate(next)
        assertEquals(next, KnowledgeNames.repair(next, libraries).first)
    }
    @Test fun boundedConcurrent53CandidatePipelineUsesAtMostSevenCalls() = runBlocking {
        val active = AtomicInteger(); val peak = AtomicInteger(); val calls = AtomicInteger()
        val visited = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val ai = KnowledgeAi(AiTextModel { _, user ->
            calls.incrementAndGet(); val current = active.incrementAndGet(); peak.updateAndGet { maxOf(it, current) }
            val batch = ids(user); visited.addAll(batch); delay(if (batch.first() == "a1") 35 else 10)
            active.decrementAndGet(); reply(batch.take(10))
        })
        val result = ai.matchQuestion("题面", "答案", (1..53).map { entry("a$it") })
        assertEquals(53, visited.size); assertEquals(2, peak.get()); assertTrue(calls.get() <= 7); assertTrue(result.size <= 10)
    }
    @Test fun descriptionCoversAllCandidatesWithoutKeywordExpansion() = runBlocking {
        val visited = mutableSetOf<String>(); var calls = 0
        val ai = KnowledgeAi(AiTextModel { system, user ->
            assertFalse(system.startsWith("将用户")); calls++; val batch = ids(user); visited.addAll(batch); reply(batch.take(10))
        })
        ai.search("正文", (1..33).map { entry("a$it") }); assertEquals(33, visited.size); assertTrue(calls <= 6)
    }
    @Test fun successfulCacheInvalidatesContentConfigurationAndExpiration() = runBlocking {
        var now = 0L; val cache = KnowledgeMatchCache { now }; var calls = 0
        val model = AiTextModel { _, user -> calls++; reply(ids(user)) }; val e = entry()
        KnowledgeAi(model, "model-key1", cache).matchQuestion("题", "", listOf(e))
        KnowledgeAi(model, "model-key1", cache).matchQuestion("题", "", listOf(e)); assertEquals(1, calls)
        KnowledgeAi(model, "model-key2", cache).matchQuestion("题", "", listOf(e)); assertEquals(2, calls)
        KnowledgeAi(model, "model-key1", cache).matchQuestion("题", "", listOf(e.copy(markdown = "变更", revision = 2))); assertEquals(3, calls)
        now = 600_001; KnowledgeAi(model, "model-key1", cache).matchQuestion("题", "", listOf(e)); assertEquals(4, calls)
    }
    @Test fun malformedAndUnknownResponsesCannotCreateKnowledge() = runBlocking {
        assertEquals(listOf("a"), KnowledgeAi(AiTextModel { _, _ -> reply(listOf("unknown", "a", "a")) }).matchQuestion("题", "", listOf(entry())).map { it.id })
        for (response in listOf("{}", "{\"matches\":[7]}", "{\"matches\":[{\"id\":\"a\"}]}")) {
            assertTrue(runCatching { KnowledgeAi(AiTextModel { _, _ -> response }).search("描述", listOf(entry())) }.isFailure)
        }
    }

    @Test fun failedBatchExplicitRetryReusesOnlySuccessfulCache() = runBlocking {
        val cache = KnowledgeMatchCache(); val calls = mutableMapOf<String, Int>(); var failing = true
        val ai = KnowledgeAi(AiTextModel { _, user ->
            val group = ids(user); val id = group.first() + ":" + group.size; calls[id] = (calls[id] ?: 0) + 1
            if (group.size == 16 && id == "a17:16" && failing) { delay(40); throw IllegalStateException("429 rate limit") }
            delay(10); reply(group.take(10))
        }, "partial-retry", cache)
        val candidates = (1..32).map { entry("a$it") }
        assertTrue(runCatching { ai.matchQuestion("题", "", candidates) }.isFailure)
        val before = calls["a1:16"]
        failing = false
        val result = ai.matchQuestion("题", "", candidates)
        assertEquals(before, calls["a1:16"]); assertEquals(2, calls["a17:16"]); assertEquals(10, result.size)
    }

    @Test fun rateLimitedRetryUsesOneRequestAtATimeAndNoAutomaticRetry() = runBlocking {
        val active = AtomicInteger(); val peak = AtomicInteger(); val calls = AtomicInteger(); var failing = true
        val ai = KnowledgeAi(AiTextModel { _, user ->
            calls.incrementAndGet()
            if (failing) throw IllegalStateException("429")
            val count = active.incrementAndGet(); peak.updateAndGet { maxOf(it, count) }
            try { delay(20); reply(ids(user).take(10)) } finally { active.decrementAndGet() }
        }, "rate-limited-180", KnowledgeMatchCache())
        val candidates = (1..33).map { entry("a$it") }
        assertTrue(runCatching { ai.search("描述", candidates) }.isFailure)
        assertTrue(calls.get() <= 2)
        failing = false; ai.search("描述", candidates)
        assertEquals(1, peak.get())
    }

    @Test fun cancellationCannotCacheLateResponseAndCacheIsBounded() = runBlocking {
        val cache = KnowledgeMatchCache(); val entered = CompletableDeferred<Unit>(); var calls = 0
        val model = AiTextModel { _, user ->
            calls++; entered.complete(Unit)
            withContext(NonCancellable) { delay(80) }; reply(ids(user))
        }
        val ai = KnowledgeAi(model, "cancel-180", cache)
        val job = launch { ai.matchQuestion("题", "", listOf(entry())) }
        entered.await(); job.cancelAndJoin()
        ai.matchQuestion("题", "", listOf(entry())); assertEquals(2, calls)
        repeat(257) { cache.put("bounded-$it", emptyList()) }
        assertNull(cache.get("bounded-0")); assertNotNull(cache.get("bounded-256"))
    }

    @Test fun oversizedRankingCannotLoopWithoutReducingCandidates() = runBlocking {
        var calls = 0
        val ai = KnowledgeAi(AiTextModel { _, user -> calls++; reply(ids(user).take(10)) })
        val points = (1..17).map { entry("a$it", "长".repeat(12_000) + it) }
        val failure = runCatching { ai.matchQuestion("题", "", points) }.exceptionOrNull()!!
        assertTrue(aiError(failure).startsWith("知识名称过长")); assertTrue(calls <= 13)
    }
}
