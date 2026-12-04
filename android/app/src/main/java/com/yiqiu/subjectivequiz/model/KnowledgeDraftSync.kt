package com.yiqiu.subjectivequiz.model

import java.util.UUID

/** Local editor metadata. Deliberately omitted from the v11 backup codec. */
data class KnowledgeBaseline(val knowledgeId: String, val revision: Int, val title: String,
    val text: String, val kind: NoteBlockKind, val images: List<QuestionImage>, val needsNaming: Boolean = false, val contentBlocks: List<KnowledgeContentBlock> = emptyList()) {
    fun matches(block: NoteBlock) = title == block.title && text == block.text && kind == block.kind && images == block.images && contentBlocks == block.contentBlocks
    fun block(id: String) = NoteBlock(id, kind, text, images, title, knowledgeId, revision, needsNaming, contentBlocks = contentBlocks)
}

fun KnowledgeEntry.baseline() = KnowledgeBaseline(id, revision, title, markdown, kind, images, needsNaming, contentBlocks)
fun draftKnowledgeId(questionId: String, blockId: String): String =
    UUID.nameUUIDFromBytes("knowledge:$questionId:$blockId".toByteArray(Charsets.UTF_8)).toString()

object KnowledgeDraftSync {
    data class Result(val note: QuestionNote, val updated: Int, val removed: Int, val redirected: Int) {
        val conflicts get() = note.blocks.filter { it.syncConflict }
    }
    fun resolveId(id: String, entries: List<KnowledgeEntry>, redirects: Map<String, String>): String? {
        val live = entries.map { it.id }.toSet(); val seen = mutableSetOf<String>(); var current = id
        while (current !in live && seen.add(current)) current = redirects[current] ?: return null
        return current.takeIf { it in live }
    }
    fun reconcile(note: QuestionNote, entries: List<KnowledgeEntry>, redirects: Map<String, String> = emptyMap()): Result {
        val live = entries.associateBy { it.id }; var updated = 0; var removed = 0; var redirected = 0
        val direct = note.blocks.mapNotNull { it.knowledgeId }.filter { it in live }.toSet()
        val seen = mutableSetOf<String>()
        val blocks = note.blocks.mapNotNull { block ->
            val original = block.knowledgeId
            if (original == null) {
                val published = live[draftKnowledgeId(note.questionId, block.id)]
                return@mapNotNull if (published == null) block else {
                    if (published.baseline().matches(block) || published.needsNaming && block.title.isBlank() && published.baseline().matches(block.copy(title = published.title))) published.toBlock(block.id)
                    else block.copy(knowledgeId = published.id, syncConflict = true)
                }
            }
            val targetId = resolveId(original, entries, redirects)
            val target = targetId?.let(live::get)
            val base = block.syncBaseline ?: target?.takeIf { it.id == original && it.revision == block.knowledgeRevision }?.baseline()
            val unchanged = base?.matches(block) == true
            if (target == null) {
                if (unchanged) { removed++; return@mapNotNull null }
                return@mapNotNull block.copy(syncConflict = true)
            }
            if (unchanged || target.baseline().matches(block)) {
                if (original != target.id && target.id in direct || !seen.add(target.id)) { removed++; return@mapNotNull null }
                if (original != target.id) redirected++
                if (block != target.toBlock(block.id)) updated++
                return@mapNotNull target.toBlock(block.id)
            }
            // Revision-only changes (chapter/order/origin) do not overwrite authored content.
            if (base != null && original == target.id && base.copy(revision = target.revision) == target.baseline()) {
                seen.add(target.id)
                return@mapNotNull block.copy(knowledgeRevision = target.revision, syncBaseline = target.baseline(), syncConflict = false)
            }
            block.copy(syncConflict = true)
        }
        return Result(note.copy(blocks = blocks), updated, removed, redirected)
    }
}

data class KnowledgeRename(val id: String, val oldTitle: String, val newTitle: String)
object KnowledgeNames {
    fun validate(entries: List<KnowledgeEntry>) {
        val duplicate = entries.groupBy { it.libraryId to it.title.trim() }.values.firstOrNull { it.size > 1 }
        require(duplicate == null) { "该知识库已有同名知识点：${duplicate!!.first().title}。请修改名称，或关联已有知识点。" }
    }
    fun repair(entries: List<KnowledgeEntry>, libraries: List<KnowledgeLibrary>): Pair<List<KnowledgeEntry>, List<KnowledgeRename>> {
        val occupied = entries.groupBy { it.libraryId }.mapValues { (_, es) -> es.map { it.title.trim() }.toMutableSet() }
        val seen = mutableSetOf<Pair<String, String>>(); val changes = mutableListOf<KnowledgeRename>()
        val next = entries.map { e ->
            if (seen.add(e.libraryId to e.title.trim())) e else {
                val library = libraries.firstOrNull { it.id == e.libraryId }?.name ?: "知识库"
                val used = occupied.getValue(e.libraryId); var index = 1
                var name = "${e.title.trim()}（$library）"
                while (!used.add(name)) { index++; name = "${e.title.trim()}（$library·$index）" }
                changes += KnowledgeRename(e.id, e.title, name)
                e.copy(title = name, revision = e.revision + 1, updatedAt = System.currentTimeMillis())
            }
        }
        return next to changes
    }
}
