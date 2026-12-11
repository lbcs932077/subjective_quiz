package com.yiqiu.subjectivequiz.state

import android.content.Context
import com.yiqiu.subjectivequiz.model.*
import org.json.JSONArray
import org.json.JSONObject

/** The canonical/backup codec intentionally has no local conflict or baseline fields. */
object DraftNoteCodec {
    fun encode(note: QuestionNote): String = JSONArray().put(objectValue(note)).toString()
    fun objectValue(note: QuestionNote): JSONObject = QuestionJsonCodec.noteToJson(note).also { value ->
        val blocks = value.getJSONArray("blocks")
        note.blocks.forEachIndexed { index, block ->
            val item = blocks.getJSONObject(index)
            item.put("syncConflict", block.syncConflict)
            item.put("prerequisiteIds", JSONArray(block.prerequisiteIds))
            block.syncBaseline?.let {
                item.put("syncBaseline", QuestionJsonCodec.noteBlockToJson(it.block(block.id)).put("prerequisiteIds", JSONArray(it.prerequisiteIds)))
            }
        }
    }
    fun decode(raw: String?): QuestionNote? {
        if (raw.isNullOrBlank()) return null
        val array = JSONArray(raw); val note = QuestionJsonCodec.parseNotes(raw).firstOrNull() ?: return null
        val blocks = array.getJSONObject(0).getJSONArray("blocks")
        return note.copy(blocks = note.blocks.mapIndexed { index, block ->
            val item = blocks.getJSONObject(index)
            val baseline = item.optJSONObject("syncBaseline")?.let { base ->
                val parsed = QuestionJsonCodec.parseNotes(JSONArray().put(JSONObject().put("questionId", note.questionId)
                    .put("blocks", JSONArray().put(base))).toString()).single().blocks.single()
                val basePrereqs = KnowledgePrerequisites.ids(base.optJSONArray("prerequisiteIds"))
                parsed.knowledgeId?.let { KnowledgeBaseline(it, parsed.knowledgeRevision, parsed.title, parsed.text, parsed.kind, parsed.images, parsed.needsNaming, parsed.contentBlocks, basePrereqs) }
            }
            val prereqs = KnowledgePrerequisites.ids(item.optJSONArray("prerequisiteIds"))
            block.copy(syncBaseline = baseline, syncConflict = item.optBoolean("syncConflict"), prerequisiteIds = prereqs)
        })
    }
    fun reconcile(context: Context, note: QuestionNote): QuestionNote {
        val entries = KnowledgeCodec.decode(QuizDatabaseStore.readDomainString(context, "knowledge_entries", null))
        val value = JSONObject(QuizDatabaseStore.readDomainString(context, "knowledge_redirects", "{}").orEmpty())
        val redirects = value.keys().asSequence().associateWith { value.getString(it) }
        return KnowledgeDraftSync.reconcile(note, entries, redirects).note
    }
}
