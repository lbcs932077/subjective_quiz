package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Pure JSON codecs for repository auxiliary entities (practice sessions, wrong book, favorites, activities, preferences). */
internal object QuizCodecHelpers {
    fun eyeComfortJson(value: EyeComfortPreferences): JSONObject = JSONObject()
        .put("enabled", value.enabled).put("warmth", value.warmth).put("dimming", value.dimming)

    fun parseEyeComfort(value: JSONObject?): EyeComfortPreferences {
        if (value == null) return EyeComfortPreferences()
        return runCatching {
            val enabled = value.opt("enabled") as? Boolean ?: error("Invalid enabled")
            val warmth = value.opt("warmth") as? Int ?: error("Invalid warmth")
            val dimming = value.opt("dimming") as? Int ?: error("Invalid dimming")
            EyeComfortPreferences(enabled, warmth, dimming)
        }.getOrDefault(EyeComfortPreferences())
    }

    fun nameChangesJson(changes: List<KnowledgeRename>): String = JSONArray().apply {
        changes.forEach { put(JSONObject().put("id", it.id).put("oldTitle", it.oldTitle).put("newTitle", it.newTitle)) }
    }.toString()

    fun activitiesToJson(source: List<StudyActivity>): JSONArray = JSONArray().apply {
        source.forEach { put(JSONObject().put("id", it.id).put("day", it.day).put("count", it.count).put("kind", it.kind)) }
    }

    fun parseActivities(text: String?): List<StudyActivity> {
        val array = JSONArray(text ?: "[]")
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val day = item.getString("day"); java.time.LocalDate.parse(day)
            require(item.getString("id").isNotBlank() && item.opt("count") is Number && item.getDouble("count") == item.getInt("count").toDouble() && item.getInt("count") >= 0) { "打卡活动无效" }
            StudyActivity(item.getString("id"), day, item.getInt("count"), item.getString("kind"))
        }
    }

    fun practiceJson(s: PracticeSession): JSONObject = JSONObject()
        .put("questions", JSONArray().apply {
            s.questions.forEach { ref ->
                put(JSONObject().put("bankId", ref.bankId).put("bankName", ref.bankName).put("question", QuestionJsonCodec.questionToJson(ref.question)))
            }
        })
        .put("source", s.source.name).put("startedAt", s.startedAt).put("index", s.index).put("completed", s.completed)
        .put("revealed", JSONArray(s.revealedIds.toList())).put("grades", JSONObject(s.gradeDrafts))
        .put("committed", JSONObject(s.committed)).put("activitySessionId", s.activitySessionId)
        .put("committedDays", JSONObject(s.committedDays)).put("legacyCommitted", JSONArray(s.legacyCommittedIds.toList()))
        .put("selectedKnowledgeIds", JSONArray(s.selectedKnowledgeIds.toList())).put("matchAllKnowledge", s.matchAllKnowledge)
        .put("knowledgeTagSnapshots", tagSnapshotsJson(s.knowledgeTagSnapshots))

    fun linkedJson(sessions: List<PracticeSession>): String =
        JSONArray().apply { sessions.forEach { put(practiceJson(it)) } }.toString()

    fun parsePractice(text: String?): PracticeSession? = if (text.isNullOrBlank()) null else runCatching {
        val j = JSONObject(text)
        val array = j.getJSONArray("questions")
        val refs = (0 until array.length()).map { i ->
            array.getJSONObject(i).let {
                QuestionRef(it.getString("bankId"), it.optString("bankName"), QuestionJsonCodec.parseQuestion(it.getJSONObject("question")))
            }
        }
        require(refs.isNotEmpty())
        val revealed = j.getJSONArray("revealed")
        val committed = boolMapFrom(j.optJSONObject("committed"))
        PracticeSession(
            refs, SessionSource.valueOf(j.getString("source")), j.getLong("startedAt"),
            j.getInt("index").coerceIn(refs.indices), (0 until revealed.length()).map { revealed.getString(it) }.toSet(),
            boolMapFrom(j.optJSONObject("grades")), committed,
            completed = j.optBoolean("completed"),
            activitySessionId = j.optString("activitySessionId").ifBlank { UUID.nameUUIDFromBytes("practice:${j.getLong("startedAt")}".toByteArray()).toString() },
            committedDays = stringMapFrom(j.optJSONObject("committedDays")),
            legacyCommittedIds = if (j.has("legacyCommitted")) jsonStringSet(j.optJSONArray("legacyCommitted")) else committed.keys,
            selectedKnowledgeIds = jsonStringSet(j.optJSONArray("selectedKnowledgeIds")),
            matchAllKnowledge = j.optBoolean("matchAllKnowledge"),
            knowledgeTagSnapshots = parseTagSnapshots(j.optJSONObject("knowledgeTagSnapshots"))
        )
    }.getOrNull()

    fun favoritesToJson(source: List<FavoriteQuestionEntry>): JSONArray = JSONArray().apply {
        source.forEach { e ->
            put(JSONObject().put("bankId", e.bankId).put("bankName", e.bankName).put("question", QuestionJsonCodec.questionToJson(e.question)).put("favoritedAt", e.favoritedAt))
        }
    }

    fun wrongToJson(source: List<WrongQuestionEntry>): JSONArray = JSONArray().apply {
        source.forEach { e ->
            put(JSONObject().put("bankId", e.bankId).put("bankName", e.bankName).put("question", QuestionJsonCodec.questionToJson(e.question)).put("wrongCount", e.wrongCount).put("lastWrongAt", e.lastWrongAt))
        }
    }

    fun parseFavorites(text: String?): List<FavoriteQuestionEntry> = parseEntries(text) { j, q ->
        FavoriteQuestionEntry(j.getString("bankId"), j.getString("bankName"), q, j.getLong("favoritedAt"))
    }

    fun parseWrong(text: String?): List<WrongQuestionEntry> = parseEntries(text) { j, q ->
        WrongQuestionEntry(j.getString("bankId"), j.getString("bankName"), q, j.getInt("wrongCount"), j.getLong("lastWrongAt"))
    }

    private fun <T> parseEntries(text: String?, f: (JSONObject, Question) -> T): List<T> {
        if (text.isNullOrBlank()) return emptyList()
        val a = JSONArray(text)
        return buildList {
            for (i in 0 until a.length()) {
                val j = a.optJSONObject(i) ?: continue
                val q = j.optJSONObject("question")?.let { QuestionJsonCodec.parseQuestion(it) } ?: continue
                add(f(j, q))
            }
        }
    }

    fun tagSnapshotsJson(tags: Map<String, List<KnowledgeTag>>): JSONObject = JSONObject().apply {
        tags.forEach { (id, snapshot) -> put(id, QuestionJsonCodec.knowledgeTagsToJson(snapshot)) }
    }

    fun parseTagSnapshots(value: JSONObject?): Map<String, List<KnowledgeTag>> = if (value == null) emptyMap() else buildMap {
        value.keys().forEach { id -> put(id, QuestionJsonCodec.parseKnowledgeTags(value.getJSONArray(id))) }
    }

    fun boolMapFrom(o: JSONObject?): Map<String, Boolean> {
        if (o == null) return emptyMap()
        val result = mutableMapOf<String, Boolean>()
        o.keys().forEach { key -> result[key] = o.getBoolean(key) }
        return result
    }

    fun stringMapFrom(o: JSONObject?): Map<String, String> = if (o == null) emptyMap() else buildMap {
        o.keys().forEach { key -> put(key, o.getString(key)) }
    }

    fun jsonStringSet(a: JSONArray?): Set<String> = if (a == null) emptySet() else (0 until a.length()).map { a.getString(it) }.toSet()
}
