package com.yiqiu.subjectivequiz.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class KnowledgeOrigin(val bankId: String, val questionId: String, val bankName: String, val number: String)
enum class KnowledgeOriginKind { UNKNOWN, QUESTION, INDEPENDENT }
/** Branch directories and leaf directories deliberately have separate types. */
data class SubjectChapter(val id: String = UUID.randomUUID().toString(), val basicSubjectId: String,
    val number: String, val title: String, val order: Int = 0) {
    val libraryId: String get() = subjectKnowledgeLibraryId(basicSubjectId)
    val name: String get() = "第${number}章 $title"
}

data class SubjectSection(val id: String = UUID.randomUUID().toString(), val basicSubjectId: String,
    val chapterId: String, val number: String, val title: String, val order: Int = 0) {
    val libraryId: String get() = subjectKnowledgeLibraryId(basicSubjectId)
    val name: String get() = "小节 $number：$title"
}

typealias KnowledgeChapter = SubjectChapter
data class KnowledgeFavorite(val knowledgeId: String, val createdAt: Long = System.currentTimeMillis())
data class KnowledgeReview(val id: String = UUID.randomUUID().toString(), val ids: List<String>, val index: Int = 0,
    val random: Boolean = false, val scope: String = "", val completed: Boolean = false, val linkedId: String? = null,
    val endless: Boolean = false, val reviewedCount: Long = 0)

object KnowledgeLearningCodec {
    fun chapters(items: List<SubjectChapter>) = JSONArray().apply { items.forEach {
        put(JSONObject().put("id", it.id).put("basicSubjectId", it.basicSubjectId)
            .put("number", it.number).put("title", it.title).put("order", it.order))
    } }.toString()
    fun chapters(raw: String?): List<SubjectChapter> = objects(raw).map { j ->
        SubjectChapter(j.getString("id"), j.getString("basicSubjectId"), j.getString("number"), j.getString("title"), order(j))
    }
    fun sections(items: List<SubjectSection>) = JSONArray().apply { items.forEach {
        put(JSONObject().put("id", it.id).put("basicSubjectId", it.basicSubjectId).put("chapterId", it.chapterId)
            .put("number", it.number).put("title", it.title).put("order", it.order))
    } }.toString()
    fun sections(raw: String?): List<SubjectSection> = objects(raw).map { j ->
        SubjectSection(j.getString("id"), j.getString("basicSubjectId"), j.getString("chapterId"),
            j.getString("number"), j.getString("title"), order(j))
    }
    private fun objects(raw: String?): List<JSONObject> = JSONArray(raw ?: "[]").let { a -> (0 until a.length()).map(a::getJSONObject) }
    private fun order(j: JSONObject): Int {
        require(j.opt("order") is Number && j.getDouble("order") == j.getInt("order").toDouble() && j.getInt("order") >= 0) { "目录顺序无效" }
        return j.getInt("order")
    }
    fun favorites(items: List<KnowledgeFavorite>) = JSONArray().apply { items.forEach {
        put(JSONObject().put("knowledgeId", it.knowledgeId).put("createdAt", it.createdAt))
    } }.toString()
    fun favorites(raw: String?): List<KnowledgeFavorite> {
        val a = JSONArray(raw ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it).let { j -> KnowledgeFavorite(j.getString("knowledgeId"), j.getLong("createdAt")) } }
    }
    fun review(value: KnowledgeReview) = JSONObject().put("id", value.id).put("ids", JSONArray(value.ids))
        .put("index", value.index).put("random", value.random).put("scope", value.scope)
        .put("completed", value.completed).put("linkedId", value.linkedId ?: JSONObject.NULL)
        .put("endless", value.endless).put("reviewedCount", value.reviewedCount).toString()
    fun review(raw: String?): KnowledgeReview? = if (raw.isNullOrBlank()) null else JSONObject(raw).let { j ->
        val a = j.getJSONArray("ids")
        val ids = (0 until a.length()).map(a::getString)
        require(ids.isNotEmpty() && ids.all { it.isNotBlank() } && ids.distinct().size == ids.size && j.getInt("index") in ids.indices) { "知识复习队列无效" }
        require(!j.has("endless") || j.opt("endless") is Boolean) { "知识复习模式无效" }
        require(!j.has("reviewedCount") || j.opt("reviewedCount") is Number && j.getLong("reviewedCount") >= 0 &&
            j.getDouble("reviewedCount") == j.getLong("reviewedCount").toDouble()) { "知识复习计数无效" }
        KnowledgeReview(j.getString("id"), ids, j.getInt("index"), j.getBoolean("random"),
            j.getString("scope"), j.getBoolean("completed"), j.optString("linkedId").takeUnless { it.isBlank() || it == "null" },
            j.optBoolean("endless", false), j.optLong("reviewedCount", 0))
    }
    fun validate(chapters: List<SubjectChapter>, entries: List<KnowledgeEntry>, libraries: List<KnowledgeLibrary>,
        favorites: List<KnowledgeFavorite> = emptyList(), sections: List<SubjectSection> = emptyList()) {
        KnowledgePrerequisites.validate(entries)
        val chapterMap = chapters.associateBy { it.id }; val libs = libraries.map { it.id }.toSet()
        require(chapterMap.size == chapters.size && chapters.all { it.id.isNotBlank() && it.number.isNotBlank() && it.title.isNotBlank() && it.libraryId in libs && it.order >= 0 }) { "章节数据无效" }
        require(chapters.groupBy { it.libraryId }.values.all { group -> group.map { it.order }.distinct().size == group.size && group.map { it.number.trim() }.distinct().size == group.size }) { "同一科目的章号或章节顺序重复" }
        val sectionMap = sections.associateBy { it.id }
        require(sectionMap.size == sections.size && sections.all { section -> section.id.isNotBlank() && section.id !in chapterMap && section.number.isNotBlank() && section.title.isNotBlank() && section.order >= 0 && chapterMap[section.chapterId]?.basicSubjectId == section.basicSubjectId }) { "小节归属或数据无效" }
        require(sections.groupBy { it.chapterId }.values.all { group -> group.map { it.order }.distinct().size == group.size && group.map { it.number.trim() }.distinct().size == group.size }) { "同一章节的小节编号或顺序重复" }
        require(entries.all { it.order >= 0 && it.sectionId != null && sectionMap[it.sectionId]?.libraryId == it.libraryId && sectionMap[it.sectionId]?.basicSubjectId == it.subjectId }) { "知识必须属于有效小节" }
        require(entries.all { e -> e.origins.all { it.bankId.isNotBlank() && it.questionId.isNotBlank() } && e.origins.distinctBy { it.bankId to it.questionId }.size == e.origins.size &&
            (if (e.originKind == KnowledgeOriginKind.QUESTION) e.origins.isNotEmpty() else e.origins.isEmpty()) }) { "知识出处字段无效" }
        require(favorites.map { it.knowledgeId }.distinct().size == favorites.size && favorites.all { f -> entries.any { it.id == f.knowledgeId } }) { "知识收藏引用无效" }
    }
}
