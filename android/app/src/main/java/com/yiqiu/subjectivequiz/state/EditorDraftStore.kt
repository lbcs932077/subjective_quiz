package com.yiqiu.subjectivequiz.state

import android.content.Context
import com.yiqiu.subjectivequiz.model.*
import org.json.JSONArray
import org.json.JSONObject

/** Separate from saved questions: incomplete work must not affect the bank or activity counts. */
data class EditorDraft(
    val bankId: String,
    val question: Question,
    val note: QuestionNote,
    val createdPaths: Set<String> = emptySet(),
    val showingNote: Boolean = false,
    val dirty: Boolean = true,
    val origin: String = "BANK",
    val newQuestion: Boolean = true,
    val pendingExampleBlockIds: Set<String> = emptySet()
)

class EditorDraftStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)

    fun read(bankId: String? = null, questionId: String? = null, origin: String? = null): EditorDraft? = runCatching {
        val all = JSONObject(prefs.getString(MAP, "{}").orEmpty())
        val selected = if (bankId != null) all.keys().asSequence().mapNotNull { all.optJSONObject(it) }
            .firstOrNull { it.optString("bankId") == bankId && (if (questionId != null) it.optJSONObject("question")?.optString("id") == questionId else it.optBoolean("isNew", false)) && (origin == null || it.optString("origin") == origin) }
            else all.optJSONObject(prefs.getString(ACTIVE, ""))
        val json = selected ?: JSONObject(prefs.getString(KEY, null) ?: return null)
        val question = QuestionJsonCodec.parseQuestion(json.getJSONObject("question"))
        val paths = json.optJSONArray("createdPaths") ?: JSONArray()
        val pendingExamples = json.optJSONArray("pendingExampleBlockIds") ?: JSONArray()
        EditorDraft(
            json.getString("bankId"), question,
            DraftNoteCodec.decode(json.getJSONArray("notes").toString())?.let { DraftNoteCodec.reconcile(context, it) }
                ?: QuestionNote(question.id),
            (0 until paths.length()).map { paths.getString(it) }.toSet(),
            json.optBoolean("showingNote"), json.optBoolean("dirty", true), json.optString("origin", "BANK"), json.optBoolean("isNew", true),
            (0 until pendingExamples.length()).mapNotNull { pendingExamples.optString(it).takeIf(String::isNotBlank) }.toSet()
        )
    }.getOrNull()

    private fun isModalExampleOrigin(origin: String): Boolean =
        origin.startsWith("EXAMPLE:") || origin.startsWith("EXAMPLE_VIEW:")

    fun write(draft: EditorDraft, flush: Boolean = false): Boolean {
        val value = JSONObject().apply {
            put("bankId", draft.bankId)
            put("question", QuestionJsonCodec.questionToJson(draft.question))
            put("notes", JSONArray(DraftNoteCodec.encode(DraftNoteCodec.reconcile(context, draft.note))))
            put("createdPaths", JSONArray(draft.createdPaths.toList()))
            put("showingNote", draft.showingNote)
            put("dirty", draft.dirty)
            put("origin", draft.origin)
            put("isNew", draft.newQuestion)
            put("pendingExampleBlockIds", JSONArray(draft.pendingExampleBlockIds.toList()))
        }
        val id = draft.bankId + ":" + draft.question.id
        val all = JSONObject(prefs.getString(MAP, "{}").orEmpty()).put(id, value)
        val edit = prefs.edit().putString(MAP, all.toString())
        if (!isModalExampleOrigin(draft.origin)) {
            edit.putString(ACTIVE, id).putString("active_learning_editor", "QUESTION").remove(KEY).remove("active_note_v7")
        }
        if (flush) return edit.commit()
        edit.apply()
        return true
    }

    fun clear(bankId: String? = null, questionId: String? = null) {
        val all = JSONObject(prefs.getString(MAP, "{}").orEmpty())
        val activeId = prefs.getString(ACTIVE, null)
        val id = if (bankId != null && questionId != null) "$bankId:$questionId" else activeId
        val removedOrigin = id?.let { all.optJSONObject(it)?.optString("origin").orEmpty() }.orEmpty()
        if (id != null) {all.optJSONObject(id)?.optJSONObject("question")?.optString("id")?.let {prefs.edit().remove("note_draft:$it").commit()};all.remove(id)}
        val clearTopLevelActive = (bankId == null && questionId == null) ||
            (id != null && id == activeId && !isModalExampleOrigin(removedOrigin))
        val edit = prefs.edit().putString(MAP, all.toString())
        if (clearTopLevelActive) {
            edit.remove(ACTIVE).remove(KEY).putString("active_learning_editor", "NONE")
        }
        questionId?.let {edit.remove("note_draft:$it")}
        check(edit.commit()) {"清理未保存内容失败，请重试"}
    }
    fun clearAll() { prefs.edit().remove(MAP).remove(ACTIVE).remove(KEY).commit() }

    fun flush(): Boolean {
        return prefs.edit().putString(MAP, prefs.getString(MAP, "{}")).commit()
    }

    private companion object { const val KEY = "active_editor_draft_v1"; const val MAP = "editor_drafts_v7"; const val ACTIVE = "active_editor_v7" }
}

/** Unpublished note changes are separate from canonical shared knowledge. */
class NoteDraftStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
    fun read(id: String): QuestionNote? = DraftNoteCodec.decode(prefs.getString("note_draft:$id", null))?.let { DraftNoteCodec.reconcile(context, it) }
    fun write(note: QuestionNote) { check(prefs.edit().putString("note_draft:${note.questionId}", DraftNoteCodec.encode(DraftNoteCodec.reconcile(context, note))).commit()) { "知识草稿保存失败" } }
    fun clear(id: String) { prefs.edit().remove("note_draft:$id").commit() }
    fun markActive(bankId: String, questionId: String, origin: String) {
        val key="question_knowledge_ui:$questionId"
        val ui=runCatching {JSONObject(prefs.getString(key,"{}").orEmpty())}.getOrDefault(JSONObject())
        prefs.edit().putString(key,ui.put("editing",JSONArray()).toString()).apply()
        check(prefs.edit().putString("active_note_v7", JSONObject().put("bankId", bankId).put("questionId", questionId).put("origin", origin).toString())
            .putString("active_learning_editor", "NOTE").commit())
    }
    fun active(): Triple<String, String, String>? = runCatching {
        val value = JSONObject(prefs.getString("active_note_v7", null) ?: return null)
        Triple(value.getString("bankId"), value.getString("questionId"), value.optString("origin", "BANK"))
    }.getOrNull()
    fun clearActive() { prefs.edit().remove("active_note_v7").putString("active_learning_editor", "NONE").commit() }
    fun clearAll() { val e = prefs.edit().remove("active_note_v7"); prefs.all.keys.filter { it.startsWith("note_draft:") }.forEach { e.remove(it) }; e.commit() }
}
