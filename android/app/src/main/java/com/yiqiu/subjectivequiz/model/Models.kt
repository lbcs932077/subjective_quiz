package com.yiqiu.subjectivequiz.model

import java.util.UUID

data class MarkdownSection(val id: String = UUID.randomUUID().toString(), val text: String = "")

sealed interface QuestionContent {
    data class Blocks(val blocks: List<KnowledgeContentBlock>) : QuestionContent
    data class Markdown(val blocks: List<MarkdownSection>) : QuestionContent {
        constructor(text: String) : this(listOf(MarkdownSection(
            id = UUID.nameUUIDFromBytes(("legacy:" + text).toByteArray()).toString(), text = text)))
        val text: String get() = blocks.joinToString("\n\n") { it.text }
    }
    data class Images(val images: List<QuestionImage>) : QuestionContent
}

data class QuestionImage(
    val id: String = UUID.randomUUID().toString(),
    val localPath: String,
    val sourceName: String = "",
    val order: Int = 0,
    val width: Int? = null,
    val height: Int? = null,
    val sizeBytes: Long = 0L,
    val scanFilter: ScanFilter = ScanFilter.ORIGINAL,
    val originalPath: String? = null,
    val editRecipe: String? = null
)

enum class ScanFilter(val label: String) {
    ORIGINAL("原图"),
    ENHANCED("增强"),
    GRAYSCALE("灰度"),
    BLACK_WHITE("黑白")
}

enum class DemoireMode(val label: String) {
    OFF("关闭"),
    STANDARD("标准"),
    STRONG("强力");

    companion object {
        fun fromNameOrDefault(name: String?): DemoireMode =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

enum class QuestionStatus {
    READY,
    NEEDS_ANSWER
}

data class Question(
    val id: String = UUID.randomUUID().toString(),
    val number: String = "",
    val prompt: QuestionContent,
    val answer: QuestionContent,
    val category: String = "",
    val subject: String = "",
    val grade: String = "",
    val difficulty: String = "",
    val tags: List<String> = emptyList(),
    val source: String = "",
    val status: QuestionStatus = QuestionStatus.READY
)

/** A section owns exactly one EXAMPLE bank; every other bank is REGULAR. */
enum class BankKind { REGULAR, EXAMPLE }

data class QuizBank(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val groupName: String = "未分组",
    val subjectId: String? = null,
    val questions: List<Question> = emptyList(),
    val chapterId: String? = null,
    val sectionId: String? = null,
    val kind: BankKind = BankKind.REGULAR
)

/** Read-only list projection; the owned catalog is BasicSubject / CompositeSubject. */
data class Subject(val id: String, val name: String)

enum class NoteBlockKind { MARKDOWN, IMAGES }

/** One note section: either a Markdown passage or a group of images. Blocks stack in order. */
data class NoteBlock(
    val id: String = UUID.randomUUID().toString(),
    val kind: NoteBlockKind,
    val text: String = "",
    val images: List<QuestionImage> = emptyList(),
    val title: String = "",
    val knowledgeId: String? = null,
    val knowledgeRevision: Int = 0,
    val needsNaming: Boolean = false,
    val syncBaseline: KnowledgeBaseline? = null,
    val syncConflict: Boolean = false,
    val destinationLibraryId: String? = null,
    val destinationSectionId: String? = null,
    val contentBlocks: List<KnowledgeContentBlock> = emptyList(),
    val prerequisiteIds: List<String> = emptyList()
)

/** One note per question (one-to-one, keyed by question id). */
data class QuestionNote(
    val questionId: String,
    val blocks: List<NoteBlock> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun isBlank(): Boolean = blocks.all { block ->
        when (block.kind) {
            NoteBlockKind.MARKDOWN -> block.text.isBlank()
            NoteBlockKind.IMAGES -> block.images.isEmpty()
        }
    }
}

data class QuestionRef(
    val bankId: String,
    val bankName: String,
    val question: Question
)

data class WrongQuestionEntry(val bankId: String, val bankName: String, val question: Question,
    val wrongCount: Int = 1, val lastWrongAt: Long = System.currentTimeMillis())
data class FavoriteQuestionEntry(val bankId: String, val bankName: String, val question: Question,
    val favoritedAt: Long = System.currentTimeMillis())

data class StudyActivity(
    val id: String,
    val day: String,
    val count: Int,
    val kind: String
)

data class StudyDayStats(val entered: Int = 0, val reviewed: Int = 0,
    val knowledgeEntered: Int = 0, val knowledgeReviewed: Int = 0) {
    val total: Int get() = entered + reviewed + knowledgeEntered + knowledgeReviewed
}

/** Shared decorative background for every application page. */
sealed interface ProfileBackground {
    data object Default : ProfileBackground
    data class Preset(val id: BackgroundPreset) : ProfileBackground
    data class Image(val localPath: String) : ProfileBackground
}

enum class BackgroundPreset(val label: String) {
    LAVENDER("薰衣草"), MINT("薄荷"), SUNRISE("暖日光"), DUSK("暮蓝")
}

enum class SessionSource(val label: String) {
    PRACTICE("练习"),
    WRONG_BOOK("错题练习"),
    KNOWLEDGE("关联题目练习")
}

enum class AnswerCardState(val label: String) {
    NOT_VIEWED("未查看"),
    PENDING_GRADE("待自评"),
    CORRECT("正确"),
    WRONG("错误")
}

data class PracticeSession(
    val questions: List<QuestionRef>,
    val source: SessionSource,
    val startedAt: Long = System.currentTimeMillis(),
    val index: Int = 0,
    val revealedIds: Set<String> = emptySet(),
    val gradeDrafts: Map<String, Boolean> = emptyMap(),
    val committed: Map<String, Boolean> = emptyMap(),
    val completed: Boolean = false,
    val activitySessionId: String = UUID.randomUUID().toString(),
    val committedDays: Map<String, String> = emptyMap(),
    val legacyCommittedIds: Set<String> = emptySet(),
    val selectedKnowledgeIds: Set<String> = emptySet(),
    val matchAllKnowledge: Boolean = false,
    val knowledgeTagSnapshots: Map<String, List<KnowledgeTag>> = emptyMap()
)

fun QuestionContent.isValid(): Boolean = when (this) {
    is QuestionContent.Blocks -> blocks.isNotEmpty() && blocks.all {it.hasContent()}
    is QuestionContent.Markdown -> text.isNotBlank()
    is QuestionContent.Images -> images.isNotEmpty()
}

fun Question.isReady(): Boolean = status == QuestionStatus.READY && prompt.isValid() && answer.isValid()

fun QuestionContent.summary(): String = when (this) {
    is QuestionContent.Blocks -> blocks.joinToString(" ") {if(it.kind==NoteBlockKind.MARKDOWN)it.text else "${it.images.size} 张图片"}.take(80)
    is QuestionContent.Markdown -> text.trim().replace(Regex("\\s+"), " ").take(80)
    is QuestionContent.Images -> "${images.size} 张图片"
}

fun QuestionContent.searchText(): String = when (this) {
    is QuestionContent.Blocks -> blocks.joinToString("\n") {if(it.kind==NoteBlockKind.MARKDOWN)it.text else it.images.joinToString(" ") {image->image.sourceName}}
    is QuestionContent.Markdown -> text
    is QuestionContent.Images -> images.joinToString(" ") { it.sourceName }
}

fun QuestionContent.editBlocks():List<KnowledgeContentBlock> = when(this) {
    is QuestionContent.Blocks -> blocks
    is QuestionContent.Markdown -> blocks.map {KnowledgeContentBlock(id=it.id,text=it.text)}
    is QuestionContent.Images -> listOf(KnowledgeContentBlock(id=java.util.UUID.nameUUIDFromBytes(("images:"+images.joinToString {it.id}).toByteArray()).toString(),kind=NoteBlockKind.IMAGES,images=images.sortedBy {it.order}))
}
fun QuestionContent.markdownText()=editBlocks().filter {it.kind==NoteBlockKind.MARKDOWN}.joinToString("\n\n") {it.text}
fun QuestionContent.semanticEquals(other: QuestionContent): Boolean {
    fun normalize(content: QuestionContent) = content.editBlocks().filterNot { it.entirelyEmpty() }
    val left = normalize(this)
    val right = normalize(other)
    if (left.size != right.size) return false
    return left.indices.all { index ->
        val a = left[index]
        val b = right[index]
        if (a.kind != b.kind || a.text != b.text) return@all false
        val aImages = a.images.sortedBy { it.order }
        val bImages = b.images.sortedBy { it.order }
        aImages.size == bImages.size && aImages.indices.all { i ->
            val ia = aImages[i]
            val ib = bImages[i]
            ia.localPath == ib.localPath && ia.sourceName == ib.sourceName && ia.order == ib.order &&
                ia.scanFilter == ib.scanFilter && ia.originalPath == ib.originalPath && ia.editRecipe == ib.editRecipe
        }
    }
}
fun KnowledgeContentBlock.entirelyEmpty()=text.isBlank() && images.isEmpty()
