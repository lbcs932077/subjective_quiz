package com.yiqiu.subjectivequiz.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import com.yiqiu.subjectivequiz.state.QuestionJsonCodec

const val PUBLIC_KNOWLEDGE_LIBRARY_ID = "public"
const val KNOWLEDGE_PRACTICE_SESSION_ID = "__knowledge_practice__"
fun subjectKnowledgeLibraryId(subjectId: String) = "subject:$subjectId"

/** A read-only projection of a basic subject; libraries cannot be created or moved separately. */
data class KnowledgeLibrary(val id: String, val name: String, val subjectId: String? = null, val order: Int = 0)
data class KnowledgeTag(val id: String, val title: String, val libraryId: String = "")

object KnowledgeLibraryGraph {
    fun validate(libraries: List<KnowledgeLibrary>, subjects: List<Subject> = emptyList()) {
        require(libraries.map { it.id }.distinct().size == libraries.size && libraries.all { it.id.isNotBlank() && it.name.isNotBlank() }) { "知识库投影无效" }
        if (subjects.isNotEmpty()) require(libraries.all { lib -> subjects.any { it.id == lib.subjectId } }) { "知识库科目不存在" }
    }
    fun includedIds(libraries: List<KnowledgeLibrary>, id: String): Set<String> {
        require(libraries.any { it.id == id }) { "基础科目知识库不存在" }; return setOf(id)
    }
}
object KnowledgeLibraryCodec {
    fun encode(libraries: List<KnowledgeLibrary>): String = JSONArray().apply { libraries.forEach {
        put(JSONObject().put("id", it.id).put("name", it.name).put("subjectId", it.subjectId).put("order", it.order))
    } }.toString()
    fun decode(raw: String?): List<KnowledgeLibrary> = JSONArray(raw ?: "[]").let { a -> (0 until a.length()).map {
        a.getJSONObject(it).let { j -> KnowledgeLibrary(j.getString("id"), j.getString("name"), j.getString("subjectId"), j.getInt("order")) }
    } }
}

data class KnowledgeEntry(
    val id: String = UUID.randomUUID().toString(), val subjectId: String? = null,
    val title: String, val markdown: String, val revision: Int = 1,
    val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = createdAt,
    val archived: Boolean = false, val needsNaming: Boolean = false,
    val kind: NoteBlockKind = NoteBlockKind.MARKDOWN, val images: List<QuestionImage> = emptyList(),
    val libraryId: String = subjectId?.let(::subjectKnowledgeLibraryId) ?: PUBLIC_KNOWLEDGE_LIBRARY_ID,
    val sectionId: String? = null, val order: Int = 0,
    val originKind: KnowledgeOriginKind = KnowledgeOriginKind.UNKNOWN,
    val origins: List<KnowledgeOrigin> = emptyList(),
    val contentBlocks: List<KnowledgeContentBlock> = emptyList(),
    val prerequisiteIds: List<String> = emptyList()
)

fun KnowledgeEntry.toBlock(id: String = UUID.randomUUID().toString()) = NoteBlock(id = id, kind = kind,
    text = markdown, images = images, title = title, knowledgeId = this.id, knowledgeRevision = revision, needsNaming = needsNaming, syncBaseline = baseline(), contentBlocks = contentBlocks, prerequisiteIds = prerequisiteIds)
fun NoteBlock.hasContent() = if (contentBlocks.isNotEmpty()) contentBlocks.any { it.hasContent() } else if (kind == NoteBlockKind.IMAGES) images.isNotEmpty() else text.isNotBlank()

object KnowledgeCodec {
    fun encode(entries: List<KnowledgeEntry>): String = JSONArray().apply { entries.forEach { e ->
        put(JSONObject().put("id", e.id).put("subjectId", e.subjectId ?: JSONObject.NULL).put("libraryId", e.libraryId)
            .put("title", e.title).put("markdown", e.markdown).put("revision", e.revision)
            .put("createdAt", e.createdAt).put("updatedAt", e.updatedAt).put("archived", false).put("needsNaming", e.needsNaming)
            .put("sectionId", e.sectionId ?: JSONObject.NULL).put("order", e.order).put("originKind", e.originKind.name)
            .put("origins", JSONArray().apply { e.origins.forEach { o -> put(JSONObject().put("bankId", o.bankId).put("questionId", o.questionId).put("bankName", o.bankName).put("number", o.number)) } })
            .put("prerequisiteIds", JSONArray(e.prerequisiteIds)).put("contentBlocks", KnowledgeContentCodec.encode(e.contentBlocks)).put("kind", e.kind.name).put("images", QuestionJsonCodec.contentToJson(QuestionContent.Images(e.images)).getJSONArray("images")))
    } }.toString()
    fun decode(raw: String?): List<KnowledgeEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        val a = JSONArray(raw)
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { j ->
            require(j.opt("id") is String && j.opt("title") is String && j.opt("markdown") is String) { "知识内容字段无效" }
            require(!j.has("libraryId") || j.opt("libraryId") is String && j.getString("libraryId").isNotBlank()) { "知识库归属无效" }
            require(!j.has("subjectId") || j.isNull("subjectId") || j.opt("subjectId") is String && j.getString("subjectId").isNotBlank()) { "知识科目归属无效" }
            require(!j.has("chapterId")) { "旧版知识位置需要转换" }
            require(!j.has("sectionId") || j.isNull("sectionId") || j.opt("sectionId") is String && j.getString("sectionId").isNotBlank()) { "知识小节无效" }
            require(!j.has("order") || j.opt("order") is Number && j.getDouble("order") == j.getInt("order").toDouble() && j.getInt("order") >= 0) { "知识顺序无效" }
            require(!j.has("prerequisiteIds") || j.opt("prerequisiteIds") is JSONArray) { "前置知识数据无效" }
            require(!j.has("contentBlocks") || j.opt("contentBlocks") is JSONArray) { "笔记块数据无效" }
            require(!j.has("origins") || j.opt("origins") is JSONArray) { "知识出处无效" }
            KnowledgeEntry(j.getString("id"), j.optString("subjectId").takeUnless { it.isBlank() || it == "null" },
                j.getString("title"), j.getString("markdown"), j.optInt("revision", 1), j.optLong("createdAt"),
                j.optLong("updatedAt"), false, j.optBoolean("needsNaming"),
                NoteBlockKind.valueOf(j.optString("kind", "MARKDOWN").uppercase()), QuestionJsonCodec.parseImages(j.optJSONArray("images")),
                j.optString("libraryId").ifBlank { j.optString("subjectId").takeUnless { it.isBlank() || it == "null" }?.let(::subjectKnowledgeLibraryId) ?: PUBLIC_KNOWLEDGE_LIBRARY_ID },
                j.optString("sectionId").takeUnless { it.isBlank() || it == "null" }, j.optInt("order", 0),
                KnowledgeOriginKind.valueOf(j.optString("originKind", "UNKNOWN")),
                j.optJSONArray("origins")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o ->
                    KnowledgeOrigin(o.getString("bankId"), o.getString("questionId"), o.getString("bankName"), o.getString("number")) } } }.orEmpty(), KnowledgeContentCodec.decode(j.optJSONArray("contentBlocks")), KnowledgePrerequisites.ids(j.optJSONArray("prerequisiteIds")))
        } }.also { es ->
            require(es.all { it.id.isNotBlank() && it.title.isNotBlank() && it.revision > 0 } && es.map { it.id }.distinct().size == es.size) { "知识点数据无效" }
            require(es.all { e -> e.origins.all { it.bankId.isNotBlank() && it.questionId.isNotBlank() } && e.origins.distinctBy { it.bankId to it.questionId }.size == e.origins.size &&
                (if (e.originKind == KnowledgeOriginKind.QUESTION) e.origins.isNotEmpty() else e.origins.isEmpty()) }) { "知识出处字段无效" }
        }
    }
}

class KnowledgeConflict(val entryId: String) : IllegalStateException("知识点已在其他位置更新，请重新载入或转为独立副本")

/** Pure preparation: validation finishes before any repository collection is changed. */
object KnowledgeChanges {
    data class Prepared(val note: QuestionNote, val entries: List<KnowledgeEntry>)
    fun prepare(note: QuestionNote, entries: List<KnowledgeEntry>, subjectId: String?, legacy: Boolean = false,
        libraryId: String = subjectId?.let(::subjectKnowledgeLibraryId) ?: PUBLIC_KNOWLEDGE_LIBRARY_ID): Prepared {
        val next = entries.toMutableList()
        val blocks = note.blocks.mapIndexed { index, block ->
            if (block.knowledgeId != null && entries.none { it.id == block.knowledgeId }) throw KnowledgeConflict(block.knowledgeId)
            if (block.syncConflict) throw KnowledgeConflict(block.knowledgeId ?: draftKnowledgeId(note.questionId, block.id))
            require(block.contentBlocks.isEmpty() || block.contentBlocks.all { it.hasContent() }) { "请填写每个笔记块的内容，或删除空块" }
            require(block.knowledgeId == null || block.hasContent()) { "共享知识内容为空，请填写内容或解除本题引用" }
            if (!block.hasContent()) block
            else {
                val heading = block.text.lineSequence().firstOrNull { it.trim().matches(Regex("#{1,6}\\s+.+")) }?.trim()?.replaceFirst(Regex("^#{1,6}\\s+"), "")
                val title = block.title.trim().ifBlank { if (legacy) heading ?: "待命名 · ${note.questionId.take(6)} · ${index + 1}" else "" }
                require(title.isNotBlank()) { "请为第 ${index + 1} 个知识点填写名称" }
                require(legacy || block.kind != NoteBlockKind.IMAGES || !block.needsNaming) { "请为第 ${index + 1} 个图片知识填写名称" }
                val proposedId = block.knowledgeId ?: draftKnowledgeId(note.questionId, block.id)
                val prerequisites = block.prerequisiteIds.distinct()
                val at = next.indexOfFirst { it.id == proposedId }
                val entry = if (at >= 0) {
                    val old = next[at]
                    val changed = old.title != title || old.markdown != block.text || old.kind != block.kind || old.images != block.images || old.contentBlocks != block.contentBlocks || old.prerequisiteIds != prerequisites
                    if (changed && (block.knowledgeId == null || block.knowledgeRevision != old.revision)) throw KnowledgeConflict(old.id)
                    if (changed) old.copy(title = title, markdown = block.text, kind = block.kind, images = block.images, contentBlocks = block.contentBlocks, prerequisiteIds = prerequisites, revision = old.revision + 1,
                        updatedAt = System.currentTimeMillis(), needsNaming = old.needsNaming && block.needsNaming && old.title == title).also { next[at] = it } else old
                } else {
                    val id = proposedId
                    KnowledgeEntry(id = id, subjectId = subjectId, title = title, markdown = block.text, kind = block.kind, images = block.images,
                        contentBlocks = block.contentBlocks, prerequisiteIds = prerequisites, needsNaming = legacy && block.title.isBlank() && heading == null, libraryId = libraryId).also { e ->
                        val existing = next.indexOfFirst { it.id == e.id }
                        if (existing < 0) next.add(e) else next[existing] = e
                    }
                }
                entry.toBlock(block.id)
            }
        }
        if (!legacy) {
            KnowledgeNames.validate(next)
            KnowledgePrerequisites.validate(next)
        }
        return Prepared(note.copy(blocks = blocks), next)
    }
    fun resolve(block: NoteBlock, entries: List<KnowledgeEntry>): NoteBlock =
        entries.firstOrNull { it.id == block.knowledgeId }?.toBlock(block.id) ?: block

    fun independent(block: NoteBlock) = block.copy(id = UUID.randomUUID().toString(), knowledgeId = null, knowledgeRevision = 0, needsNaming = false, syncBaseline = null, syncConflict = false)
    fun search(entries: List<KnowledgeEntry>, query: String): List<KnowledgeEntry> {
        val terms = query.lowercase().trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (terms.isEmpty()) return entries.sortedByDescending { it.updatedAt }
        return entries.map { e -> e to terms.sumOf { t ->
            (if (e.title.lowercase().contains(t)) 10 else 0) + (if (e.markdown.lowercase().contains(t)) 1 else 0)
        } }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }
}
