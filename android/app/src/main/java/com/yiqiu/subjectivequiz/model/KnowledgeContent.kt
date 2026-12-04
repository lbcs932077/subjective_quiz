package com.yiqiu.subjectivequiz.model

import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class KnowledgeContentBlock(val id: String = UUID.randomUUID().toString(),
    val kind: NoteBlockKind = NoteBlockKind.MARKDOWN, val text: String = "", val images: List<QuestionImage> = emptyList())
fun KnowledgeContentBlock.hasContent() = if (kind == NoteBlockKind.MARKDOWN) text.isNotBlank() else images.isNotEmpty()
fun KnowledgeEntry.content() = contentBlocks.ifEmpty { listOf(KnowledgeContentBlock("legacy", kind, markdown, images)) }
fun NoteBlock.content() = contentBlocks.ifEmpty { listOf(KnowledgeContentBlock("legacy", kind, text, images)) }
fun List<KnowledgeContentBlock>.markdownText() = filter { it.kind == NoteBlockKind.MARKDOWN }.joinToString("\n\n") { it.text }
fun List<KnowledgeContentBlock>.allImages() = flatMap { it.images }
fun List<KnowledgeContentBlock>.primaryKind() = if (all { it.kind == NoteBlockKind.IMAGES }) NoteBlockKind.IMAGES else NoteBlockKind.MARKDOWN
fun NoteBlock.withContent(value: List<KnowledgeContentBlock>) = copy(contentBlocks = value, text = value.markdownText(), images = value.allImages(), kind = value.primaryKind())
fun KnowledgeEntry.withContent(value: List<KnowledgeContentBlock>) = copy(contentBlocks = value, markdown = value.markdownText(), images = value.allImages(), kind = value.primaryKind())
object KnowledgeContentCodec {
    fun encode(blocks: List<KnowledgeContentBlock>) = JSONArray().apply { blocks.forEach { b -> put(JSONObject()
        .put("id", b.id).put("kind", b.kind.name).put("text", b.text)
        .put("images", QuestionJsonCodec.contentToJson(QuestionContent.Images(b.images)).getJSONArray("images"))) } }
    fun decode(value: JSONArray?): List<KnowledgeContentBlock> {
        if (value == null) return emptyList()
        return (0 until value.length()).map { i -> value.getJSONObject(i).let { j ->
            KnowledgeContentBlock(j.getString("id"), NoteBlockKind.valueOf(j.getString("kind")), j.getString("text"), QuestionJsonCodec.parseImages(j.getJSONArray("images")))
        } }.also { require(it.all { b -> b.id.isNotBlank() } && it.map { b -> b.id }.distinct().size == it.size) { "笔记块标识无效" } }
    }
}
