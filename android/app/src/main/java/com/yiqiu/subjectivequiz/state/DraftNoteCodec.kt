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
            block.syncBaseline?.let { item.put("syncBaseline", QuestionJsonCodec.noteBlockToJson(it.block(block.id))) }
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
                parsed.knowledgeId?.let { KnowledgeBaseline(it, parsed.knowledgeRevision, parsed.title, parsed.text, parsed.kind, parsed.images, parsed.needsNaming, parsed.contentBlocks) }
            }
            block.copy(syncBaseline = baseline, syncConflict = item.optBoolean("syncConflict"))
        })
    }
    fun reconcile(context: Context, note: QuestionNote): QuestionNote {
        val prefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
        val entries = KnowledgeCodec.decode(prefs.getString("knowledge_entries", null))
        val value = JSONObject(prefs.getString("knowledge_redirects", "{}").orEmpty())
        val redirects = value.keys().asSequence().associateWith { value.getString(it) }
        return KnowledgeDraftSync.reconcile(note, entries, redirects).note
    }
}
