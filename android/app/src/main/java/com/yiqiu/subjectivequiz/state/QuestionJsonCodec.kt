package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** The v2 format deliberately has no question type, options, blanks, analysis or scoring fields. */
object QuestionJsonCodec {
    /** Reject malformed nested data before permissive legacy parsers can silently skip it. */
    fun validateBackupStructure(root: JSONObject) {
        fun optionalId(j: JSONObject, key: String) {
            require(!j.has(key) || j.isNull(key) || j.opt(key) is String && j.getString(key).isNotBlank()) { "$key 无效" }
        }
        fun objects(j: JSONObject, key: String, required: Boolean = false): List<JSONObject> {
            if (!j.has(key)) { require(!required) { "缺少 $key" }; return emptyList() }
            val a = requireNotNull(j.optJSONArray(key)) { "$key 列表无效" }
            return (0 until a.length()).map { requireNotNull(a.optJSONObject(it)) { "$key 条目无效" } }
        }
        fun content(j: JSONObject) {
            val kind = j.optString("kind").lowercase()
            require(kind in setOf("markdown", "images", "blocks")) { "内容类型无效" }
            if(kind=="blocks") {parseContent(j);return}
            if (kind == "markdown") {
                if (j.has("blocks")) objects(j, "blocks").forEach { block -> require(block.opt("id") is String && block.getString("id").isNotBlank() && block.opt("text") is String) { "Markdown 段落无效" } }
                else require(j.opt("text") is String) { "Markdown 内容无效" }
            } else objects(j, "images", required = true)
        }
        fun question(j: JSONObject) {
            require(j.opt("id") is String && j.getString("id").isNotBlank()) { "题目 ID 无效" }
            content(j.getJSONObject("prompt")); content(j.getJSONObject("answer"))
        }
        objects(root, "banks", required = true).forEach { bank ->
            require(bank.opt("id") is String && bank.getString("id").isNotBlank() && bank.opt("name") is String && bank.getString("name").isNotBlank()) { "题库数据无效" }
            optionalId(bank, "subjectId"); optionalId(bank, "chapterId"); optionalId(bank, "sectionId")
            require(!bank.has("kind") || bank.isNull("kind") || bank.opt("kind") is String && bank.getString("kind").uppercase() in setOf("REGULAR", "EXAMPLE")) { "题库类型无效" }
            objects(bank, "questions", required = true).forEach(::question)
        }
        listOf("favorites", "wrongBook").forEach { key -> objects(root, key).forEach { entry ->
            require(entry.opt("bankId") is String && entry.getString("bankId").isNotBlank()) { "记录题库 ID 无效" }
            question(entry.getJSONObject("question"))
        } }
        objects(root, "notes").forEach { note ->
            require(note.opt("questionId") is String && note.getString("questionId").isNotBlank()) { "笔记题目 ID 无效" }
            objects(note, "blocks", required = true).forEach { block ->
                require(block.opt("id") is String && block.getString("id").isNotBlank() && block.optString("kind").lowercase() in setOf("markdown", "images")) { "笔记段落无效" }
                optionalId(block, "knowledgeId"); optionalId(block, "destinationLibraryId"); optionalId(block, "destinationSectionId")
                require(!block.has("destinationChapterId")) { "旧版知识草稿位置需要转换" }
            }
        }
        fun images(value: Any?) {
            when (value) {
                is JSONObject -> {
                    if (value.has("images")) {
                        val group = objects(value, "images")
                        require(group.all { image -> sequenceOf("localPath", "dataUrl", "dataUri", "src", "url").any { image.opt(it) is String && image.getString(it).isNotBlank() } }) { "图片路径无效" }
                    }
                    value.keys().forEach { images(value.opt(it)) }
                }
                is JSONArray -> for (i in 0 until value.length()) images(value.opt(i))
            }
        }
        images(root)
    }
    fun knowledgeTagsToJson(tags: List<KnowledgeTag>) = JSONArray().apply { tags.forEach { tag ->
        put(JSONObject().put("id", tag.id).put("title", tag.title).put("libraryId", tag.libraryId))
    } }
    fun parseKnowledgeTags(array: JSONArray?): List<KnowledgeTag> = if (array == null) emptyList() else
        (0 until array.length()).map { index -> array.getJSONObject(index).let { item ->
            KnowledgeTag(item.getString("id"), item.getString("title"), item.optString("libraryId"))
        } }.also { tags -> require(tags.all { it.id.isNotBlank() && it.title.isNotBlank() } && tags.map { it.id }.distinct().size == tags.size) { "知识标签快照无效" } }
    data class DecodeResult<T>(val value: T)

    fun contentToJson(content: QuestionContent): JSONObject = JSONObject().apply {
        when (content) {
            is QuestionContent.Blocks -> {put("kind","blocks");put("blocks",JSONArray().apply {content.blocks.forEach {b->put(JSONObject().put("id",b.id).put("kind",b.kind.name.lowercase()).put("text",b.text).put("images",JSONArray().apply {b.images.forEach {put(imageToJson(it))}}))}})}
            is QuestionContent.Markdown -> {
                put("kind", "markdown")
                put("text", content.text)
                put("blocks", JSONArray().apply { content.blocks.forEach { put(JSONObject().put("id", it.id).put("text", it.text)) } })
            }
            is QuestionContent.Images -> {
                put("kind", "images")
                put("images", JSONArray().apply {
                    content.images.sortedBy { it.order }.forEach { put(imageToJson(it)) }
                })
            }
        }
    }

    fun questionToJson(question: Question): JSONObject = JSONObject().apply {
        put("id", question.id)
        put("number", question.number)
        put("prompt", contentToJson(question.prompt))
        put("answer", contentToJson(question.answer))
        if (question.category.isNotBlank()) put("category", question.category)
        if (question.subject.isNotBlank()) put("subject", question.subject)
        if (question.grade.isNotBlank()) put("grade", question.grade)
        if (question.difficulty.isNotBlank()) put("difficulty", question.difficulty)
        if (question.tags.isNotEmpty()) put("tags", JSONArray(question.tags))
        if (question.source.isNotBlank()) put("source", question.source)
        put("status", question.status.name)
    }

    fun bankToJson(bank: QuizBank): JSONObject = JSONObject().apply {
        put("id", bank.id)
        put("name", bank.name)
        put("groupName", bank.groupName)
        bank.subjectId?.let { put("subjectId", it) }
        bank.chapterId?.let { put("chapterId", it) }
        bank.sectionId?.let { put("sectionId", it) }
        if (bank.kind != BankKind.REGULAR) put("kind", bank.kind.name)
        put("questions", JSONArray().apply { bank.questions.forEach { put(questionToJson(it)) } })
    }

    fun banksToJson(banks: List<QuizBank>): String = JSONArray().apply {
        banks.forEach { put(bankToJson(it)) }
    }.toString()

    fun parseBanks(text: String?): DecodeResult<List<QuizBank>> {
        if (text.isNullOrBlank()) return DecodeResult(emptyList())
        val root = runCatching { JSONObject(text) }.getOrNull()
        val array = root?.optJSONArray("banks") ?: JSONArray(text)
        val banks = buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val questionsArray = item.getJSONArray("questions")
                val questions = buildList {
                    for (j in 0 until questionsArray.length()) {
                        val q = questionsArray.getJSONObject(j)
                        add(parseQuestion(q))
                    }
                }
                add(QuizBank(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = item.optString("name").ifBlank { "未命名题库" },
                    groupName = item.optString("groupName").ifBlank { "未分组" },
                    subjectId = item.optionalId("subjectId"),
                    questions = questions,
                    chapterId = item.optionalId("chapterId"),
                    sectionId = item.optionalId("sectionId"),
                    kind = when (item.optString("kind").uppercase()) {
                        "", "REGULAR" -> BankKind.REGULAR
                        "EXAMPLE" -> BankKind.EXAMPLE
                        else -> throw IllegalArgumentException("题库类型无效")
                    }
                ))
            }
        }
        return DecodeResult(banks)
    }

    fun parseQuestion(json: JSONObject): Question {
        require(json.optJSONObject("prompt") != null && json.optJSONObject("answer") != null) {
            "不是新版单一主观题格式"
        }
        val prompt = parseContent(json.getJSONObject("prompt"))
        val answer = parseContent(json.getJSONObject("answer"))
        val status = if (answer.isValid()) {
            runCatching { QuestionStatus.valueOf(json.optString("status", "READY")) }.getOrDefault(QuestionStatus.READY)
        } else QuestionStatus.NEEDS_ANSWER
        return Question(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            number = json.optString("number"),
            prompt = prompt,
            answer = answer,
            category = json.optString("category"),
            subject = json.optString("subject"),
            grade = json.optString("grade"),
            difficulty = json.optString("difficulty"),
            tags = json.optJSONArray("tags").toStrings(),
            source = json.optString("source"),
            status = status
        )
    }

    fun parseContent(json: JSONObject): QuestionContent = when (json.optString("kind").lowercase()) {
        "blocks" -> {
            val a=json.getJSONArray("blocks")
            val blocks=(0 until a.length()).map {i->val b=a.getJSONObject(i);val id=b.getString("id");require(id.isNotBlank());val kind=NoteBlockKind.valueOf(b.getString("kind").uppercase());val text=b.getString("text");val images=parseImages(b.getJSONArray("images"));KnowledgeContentBlock(id=id,kind=kind,text=text.normalizeLines(),images=images)}
            require(blocks.map {it.id}.distinct().size==blocks.size){"内容块 ID 重复"};QuestionContent.Blocks(blocks)
        }
        "images" -> QuestionContent.Images(parseImages(json.getJSONArray("images")))
        "markdown" -> json.optJSONArray("blocks")?.let { array ->
            val blocks = (0 until array.length()).map { i -> array.getJSONObject(i).let {
                MarkdownSection(it.getString("id").also { id -> require(id.isNotBlank()) }, it.getString("text").normalizeLines())
            } }
            require(blocks.map { it.id }.distinct().size == blocks.size) { "Markdown 块 ID 重复" }
            QuestionContent.Markdown(blocks)
        } ?: QuestionContent.Markdown(json.getString("text").normalizeLines())
        else -> error("不支持的题目内容格式")
    }

    fun noteBlockToJson(block: NoteBlock): JSONObject = JSONObject().apply {
        put("id", block.id)
        put("destinationLibraryId", block.destinationLibraryId ?: JSONObject.NULL)
        put("destinationSectionId", block.destinationSectionId ?: JSONObject.NULL)
        put("kind", if (block.kind == NoteBlockKind.IMAGES) "images" else "markdown")
        put("contentBlocks", KnowledgeContentCodec.encode(block.contentBlocks))
        put("text", block.text)
        put("title", block.title); put("knowledgeId", block.knowledgeId ?: JSONObject.NULL)
        put("knowledgeRevision", block.knowledgeRevision); put("needsNaming", block.needsNaming)
        put("images", JSONArray().apply { block.images.sortedBy { it.order }.forEach { put(imageToJson(it)) } })
    }

    fun noteToJson(note: QuestionNote): JSONObject = JSONObject().apply {
        put("questionId", note.questionId)
        put("blocks", JSONArray().apply { note.blocks.forEach { put(noteBlockToJson(it)) } })
        put("updatedAt", note.updatedAt)
    }

    fun notesToJson(notes: Collection<QuestionNote>): String = JSONArray().apply {
        notes.forEach { put(noteToJson(it)) }
    }.toString()

    fun parseNotes(text: String?): List<QuestionNote> {
        if (text.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionId = item.optString("questionId")
                if (questionId.isBlank()) continue
                val blocksArray = item.optJSONArray("blocks") ?: JSONArray()
                val blocks = buildList {
                    for (j in 0 until blocksArray.length()) {
                        val b = blocksArray.optJSONObject(j) ?: continue
                        require(!b.has("destinationChapterId")) { "旧版知识草稿位置需要转换" }
                        val kind = if (b.optString("kind").lowercase() == "images") NoteBlockKind.IMAGES else NoteBlockKind.MARKDOWN
                        add(NoteBlock(
                            id = b.optString("id").ifBlank { UUID.randomUUID().toString() },
                            kind = kind,
                            text = b.optString("text"),
                            images = parseImages(b.optJSONArray("images")), title = b.optString("title"),
                            destinationLibraryId = b.optionalId("destinationLibraryId"), destinationSectionId = b.optionalId("destinationSectionId"),
                            knowledgeId = b.optionalId("knowledgeId"), knowledgeRevision = b.optInt("knowledgeRevision"), needsNaming = b.optBoolean("needsNaming"), contentBlocks = KnowledgeContentCodec.decode(b.optJSONArray("contentBlocks"))
                        ))
                    }
                }
                add(QuestionNote(questionId, blocks, item.optLong("updatedAt", System.currentTimeMillis())))
            }
        }
    }

    private fun imageToJson(image: QuestionImage) = JSONObject().apply {
        put("id", image.id)
        put("localPath", image.localPath)
        put("sourceName", image.sourceName)
        put("order", image.order)
        image.width?.let { put("width", it) }
        image.height?.let { put("height", it) }
        put("sizeBytes", image.sizeBytes)
        put("scanFilter", image.scanFilter.name)
        put("originalPath",image.originalPath ?: JSONObject.NULL);put("editRecipe",image.editRecipe ?: JSONObject.NULL)
    }

    fun parseImages(array: JSONArray?): List<QuestionImage> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val j = array.optJSONObject(i) ?: continue
                require(!j.has("originalPath") || j.isNull("originalPath") || j.opt("originalPath") is String && j.getString("originalPath").isNotBlank()) {"原图路径格式无效"}
                j.optionalId("editRecipe")?.let {raw->val recipe=JSONObject(raw);require(recipe.opt("scan") is Boolean && recipe.getInt("rotation") in 0..3){"图片处理参数无效"};ScanFilter.valueOf(recipe.getString("filter"));if(recipe.has("demoire") && !recipe.isNull("demoire")) DemoireMode.valueOf(recipe.getString("demoire"));val points=recipe.getJSONArray("corners");require(points.length()==4);for(n in 0..3){val point=points.getJSONObject(n);require(point.getDouble("x") in 0.0..1.0 && point.getDouble("y") in 0.0..1.0){"图片裁剪参数无效"}}}

                val path = sequenceOf("localPath", "dataUrl", "dataUri", "src", "url")
                    .map { j.optString(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
                if (path.isBlank()) continue
                add(QuestionImage(
                    id = j.optString("id").ifBlank { UUID.randomUUID().toString() },
                    localPath = path,
                    sourceName = j.optString("sourceName"),
                    order = j.optInt("order", i),
                    width = j.optInt("width").takeIf { j.has("width") },
                    height = j.optInt("height").takeIf { j.has("height") },
                    sizeBytes = j.optLong("sizeBytes"),
                    originalPath=j.optionalId("originalPath"),editRecipe=j.optionalId("editRecipe"),
                    scanFilter = runCatching { ScanFilter.valueOf(j.optString("scanFilter", "ORIGINAL")) }.getOrDefault(ScanFilter.ORIGINAL)
                ))
            }
        }.sortedBy { it.order }
    }

    private fun JSONArray?.toStrings(): List<String> = if (this == null) emptyList() else buildList {
        for (i in 0 until length()) optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
    }

    private fun String.normalizeLines() = replace("\r\n", "\n").replace('\r', '\n')
    private fun JSONObject.optionalId(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
