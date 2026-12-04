package com.yiqiu.subjectivequiz.ui

import androidx.compose.runtime.*
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.*
import kotlinx.coroutines.*

internal data class KnowledgeSearchSnapshot(val query: String, val entries: List<KnowledgeEntry>,
    val scope: String, val libraries: List<KnowledgeLibrary>, val configuration: String) {
    fun deletionOnly(previous: KnowledgeSearchSnapshot) = entries.size < previous.entries.size &&
        copy(entries = previous.entries) == previous && entries.all { entry -> previous.entries.any { it == entry } }
}
@Stable
internal class KnowledgeSearchState {
    var matches by mutableStateOf<List<KnowledgeMatch>?>(null); private set
    var running by mutableStateOf(false); private set
    var message by mutableStateOf(""); private set
    var snapshot: KnowledgeSearchSnapshot? = null; private set
    private var generation = 0
    private var job: Job? = null
    fun cancel() { generation++; job?.cancel(); job = null; running = false }
    fun changed(current: KnowledgeSearchSnapshot) {
        val old = snapshot ?: return
        if (old == current) return
        if (!running && matches != null && current.deletionOnly(old)) {
            matches = matches?.filter { match -> current.entries.any { it.id == match.id } }
            snapshot = current; message = "已移除删除项，可重新匹配补充推荐"
        } else { cancel(); matches = null; snapshot = null; message = "描述、范围或知识已变化，请重新查找" }
    }
    fun start(scope: CoroutineScope, current: KnowledgeSearchSnapshot, preferences: AiPreferences, key: String) {
        cancel(); matches = null; snapshot = current; running = true; message = "正在查找知识…"
        val token = generation
        job = scope.launch {
            var client: OpenAiTextModel? = null
            try {
                client = OpenAiTextModel(preferences, key)
                val result = KnowledgeAi(client, current.configuration + current.scope + KnowledgeLibraryCodec.encode(current.libraries)).search(current.query, current.entries) {
                    if (token == generation) message = it
                }
                ensureActive()
                if (token == generation) { matches = result; message = if (result.isEmpty()) "没有找到匹配知识" else "找到 ${result.size} 个知识点" }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException && token == generation) message = aiError(e) else throw e
            } catch (e: Exception) { if (token == generation) message = aiError(e) }
            finally { client?.close(); if (token == generation) running = false }
        }
    }
}
