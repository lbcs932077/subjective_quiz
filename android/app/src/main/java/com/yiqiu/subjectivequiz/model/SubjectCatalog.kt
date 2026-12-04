package com.yiqiu.subjectivequiz.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BasicSubject(val id: String = UUID.randomUUID().toString(), val name: String)
data class CompositeSubject(val id: String = UUID.randomUUID().toString(), val name: String,
    val basicSubjectIds: List<String>)

object SubjectCatalog {
    fun basics(items: List<BasicSubject>): String = JSONArray().apply { items.forEach {
        put(JSONObject().put("id", it.id).put("name", it.name))
    } }.toString()
    fun composites(items: List<CompositeSubject>): String = JSONArray().apply { items.forEach {
        put(JSONObject().put("id", it.id).put("name", it.name).put("basicSubjectIds", JSONArray(it.basicSubjectIds)))
    } }.toString()
    fun basics(raw: String?): List<BasicSubject> = objects(raw).map { BasicSubject(it.getString("id"), it.getString("name")) }
    fun composites(raw: String?): List<CompositeSubject> = objects(raw).map { j ->
        val ids = j.getJSONArray("basicSubjectIds")
        CompositeSubject(j.getString("id"), j.getString("name"), (0 until ids.length()).map { ids.getString(it) })
    }
    private fun objects(raw: String?): List<JSONObject> = JSONArray(raw ?: "[]").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    fun libraries(basics: List<BasicSubject>): List<KnowledgeLibrary> = basics.mapIndexed { index, s ->
        KnowledgeLibrary(subjectKnowledgeLibraryId(s.id), s.name, subjectId = s.id, order = index)
    }
    fun validate(basics: List<BasicSubject>, composites: List<CompositeSubject>, chapters: List<KnowledgeChapter>,
        banks: List<QuizBank>, knowledge: List<KnowledgeEntry>, notes: List<QuestionNote> = emptyList(), sections: List<SubjectSection> = emptyList()) {
        val ids = basics.map { it.id } + composites.map { it.id }
        require(ids.all { it.isNotBlank() } && ids.distinct().size == ids.size) { "科目 ID 无效或重复" }
        require(basics.all { it.name.isNotBlank() } && composites.all { it.name.isNotBlank() }) { "请填写科目名称" }
        val basicIds = basics.map { it.id }.toSet()
        require(composites.all { it.basicSubjectIds.isNotEmpty() && it.basicSubjectIds.distinct().size == it.basicSubjectIds.size && it.basicSubjectIds.all(basicIds::contains) }) { "综合科目必须包含至少一个有效基础科目" }
        val libs = libraries(basics)
        KnowledgeLearningCodec.validate(chapters, knowledge, libs, sections = sections)
        val chapterMap = chapters.associateBy { it.id }
        val sectionMap = sections.associateBy { it.id }
        require(banks.all { bank -> bank.subjectId in ids &&
            (bank.chapterId == null || bank.subjectId in basicIds && chapterMap[bank.chapterId]?.basicSubjectId == bank.subjectId) &&
            (bank.sectionId == null || bank.chapterId != null && sectionMap[bank.sectionId]?.let { it.chapterId == bank.chapterId && it.basicSubjectId == bank.subjectId } == true)
        }) { "题库科目、章节或小节归属无效" }
        require(banks.map { it.id }.distinct().size == banks.size && banks.all { it.id.isNotBlank() && it.name.isNotBlank() }) { "题库 ID 或名称无效" }
        ExampleBanks.validate(banks, sections)
        val questions = banks.flatMap { it.questions }
        require(questions.all { it.id.isNotBlank() } && questions.map { it.id }.distinct().size == questions.size) { "题目 ID 无效或重复" }
        require(knowledge.map { it.id }.distinct().size == knowledge.size && knowledge.all { e ->
            e.id.isNotBlank() && e.subjectId in basicIds && e.libraryId == subjectKnowledgeLibraryId(e.subjectId!!) &&
                e.sectionId != null && sectionMap[e.sectionId]?.libraryId == e.libraryId && e.title.isNotBlank() && e.toBlock().hasContent()
        }) { "知识点必须属于基础科目的有效小节，且名称和内容完整" }
        KnowledgeNames.validate(knowledge)
        val entries = knowledge.associateBy { it.id }
        require(notes.map { it.questionId }.distinct().size == notes.size) { "题目知识重复" }
        notes.forEach { note ->
            require(questions.any { it.id == note.questionId }) { "知识关联的题目不存在" }
            val owner = banks.first { bank -> bank.questions.any { it.id == note.questionId } }.subjectId
            val allowed = if (owner in basicIds) setOf(owner) else composites.first { it.id == owner }.basicSubjectIds.toSet()
            require(note.blocks.map { it.id }.distinct().size == note.blocks.size && note.blocks.all { b ->
                b.knowledgeId != null && entries[b.knowledgeId]?.kind == b.kind && entries[b.knowledgeId]?.subjectId in allowed
            }) { "题目知识引用无效" }
        }
    }
}
