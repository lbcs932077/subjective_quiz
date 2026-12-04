package com.yiqiu.subjectivequiz.state

import android.net.Uri
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseActivities
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseFavorites
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parsePractice
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseWrong
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.stringMapFrom
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Handles v13 full-database ZIP backup export, strict pre-commit integrity validation,
 * asset path relocation, and atomic restore into SQLite + draft preferences.
 */
internal class QuizBackupManager(private val repo: QuizRepository) {

    private fun backupState(): JSONObject = JSONObject().apply {
        repo.storage.all.forEach { (key, value) ->
            val item = JSONObject()
            when (value) {
                is String -> {
                    val json: Any? = runCatching {
                        if (key in setOf(
                                QuizRepository.KEY_PROFILE_NAME,
                                QuizRepository.KEY_PROFILE_AVATAR,
                                QuizRepository.KEY_ACTIVE_BANK,
                                QuizRepository.KEY_THEME_SEED,
                                "active_editor_v7",
                                "active_learning_editor",
                                "knowledge_last_library"
                            )
                        ) null
                        else if (value.startsWith("{")) JSONObject(value)
                        else if (value.startsWith("[")) JSONArray(value)
                        else null
                    }.getOrNull()
                    item.put("type", "string").put("json", json != null).put("value", json ?: value)
                }
                is Int -> item.put("type", "int").put("value", value)
                is Long -> item.put("type", "long").put("value", value)
                is Boolean -> item.put("type", "boolean").put("value", value)
                else -> return@forEach
            }
            put(key, item)
        }
    }

    fun exportBackup(output: OutputStream) {
        repo.persistAll()
        val root = JSONObject().put("format", "subjective-v13").put("version", 13).put("state", backupState())
        val assets = linkedMapOf<String, String>()
        fun asset(path: String) {
            val file = File(path)
            require(file.isFile) { "图片文件缺失，无法完整备份" }
            assets.getOrPut(path) { "assets/${assets.size}.${file.extension.ifBlank { "webp" }}" }
        }
        fun collect(value: Any?) {
            when (value) {
                is JSONObject -> value.keys().forEach { key ->
                    val item = value.opt(key)
                    if (key in setOf("localPath", "originalPath", "backgroundImage", "image") && item is String && item.isNotBlank()) asset(item)
                    else if (key == "createdPaths" && item is JSONArray) for (i in 0 until item.length()) item.optString(i).takeIf { File(it).isFile }?.let(::asset)
                    else collect(item)
                }
                is JSONArray -> for (i in 0 until value.length()) collect(value.opt(i))
            }
        }
        collect(root)
        repo.profileAvatarPath?.let(::asset)
        fun rewrite(value: Any?): Any? = when (value) {
            is JSONObject -> JSONObject().also { out ->
                value.keys().forEach { key ->
                    val item = value.opt(key)
                    out.put(
                        key,
                        when {
                            key in setOf("localPath", "originalPath", "backgroundImage", "image") && item is String -> assets[item] ?: item
                            key == QuizRepository.KEY_PROFILE_AVATAR && item is JSONObject -> JSONObject(item.toString()).put("value", assets[item.optString("value")] ?: item.optString("value"))
                            key == "createdPaths" && item is JSONArray -> JSONArray().also { paths -> for (i in 0 until item.length()) assets[item.optString(i)]?.let { paths.put(it) } }
                            else -> rewrite(item)
                        }
                    )
                }
            }
            is JSONArray -> JSONArray().also { out -> for (i in 0 until value.length()) out.put(rewrite(value.opt(i))) }
            else -> value
        }
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write((rewrite(root) as JSONObject).toString(2).toByteArray())
            zip.closeEntry()
            assets.forEach { (path, entry) ->
                zip.putNextEntry(ZipEntry(entry))
                File(path).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun importBackup(uri: Uri) {
        requireNotNull(repo.appContext.contentResolver.openInputStream(uri)) { "无法打开备份" }.use(::importBackup)
    }

    fun importBackup(input: InputStream) {
        val dir = File(repo.appContext.filesDir, StorageNames.ASSETS + "/import_${UUID.randomUUID()}").apply { mkdirs() }
        var committed = false
        try {
            var total = 0L
            val names = mutableSetOf<String>()
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(names.add(entry.name) && names.size <= 10000) { "备份条目重复或过多" }
                    val file = File(dir, entry.name).canonicalFile
                    require(file.path.startsWith(dir.canonicalPath + File.separator)) { "备份包含非法路径" }
                    require(entry.name == "backup.json" || entry.name.startsWith("assets/")) { "备份包含未知条目" }
                    if (!entry.isDirectory) {
                        file.parentFile?.mkdirs()
                        var bytes = 0L
                        file.outputStream().use { out ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = zip.read(buffer); if (n < 0) break
                                total += n; bytes += n
                                require(total <= 1024L * 1024 * 1024 && bytes <= (if (entry.name == "backup.json") 32L else 128L) * 1024 * 1024) { "备份解压内容过大" }
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            val manifest = File(dir, "backup.json")
            require(manifest.isFile) { "备份缺少 backup.json" }
            val original = JSONObject(manifest.readText())
            require(original.optString("format") == "subjective-v13" && original.optInt("version") == 13) { "旧版 ZIP 需要先整理转换为新科目结构，当前数据未改变" }
            val root = relocateAssets(original, dir) as JSONObject
            val state = root.getJSONObject("state")
            val values = linkedMapOf<String, Any>()
            state.keys().forEach { key ->
                val item = state.getJSONObject(key)
                values[key] = when (item.getString("type")) {
                    "string" -> if (item.optBoolean("json")) item.get("value").toString() else item.getString("value")
                    "int" -> item.getInt("value")
                    "long" -> item.getLong("value")
                    "boolean" -> item.getBoolean("value")
                    else -> error("备份设置类型无效：$key")
                }
            }
            validateSnapshot(values, dir)
            val edit = repo.storage.edit().clear()
            values.forEach { (key, value) ->
                when (value) {
                    is String -> edit.putString(key, value)
                    is Int -> edit.putInt(key, value)
                    is Long -> edit.putLong(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                }
            }
            check(edit.commit()) { "备份恢复写入失败" }
            committed = true
            repo.reloadAfterRestore()
        } finally {
            if (!committed) dir.deleteRecursively()
        }
    }

    private fun validateSnapshot(values: Map<String, Any>, dir: File) {
        fun raw(key: String): String? {
            require(values[key] == null || values[key] is String) { "备份字段类型无效：$key" }
            return values[key] as? String
        }
        require(values[QuizRepository.KEY_SCHEMA] == 13) { "备份版本无效" }
        listOf(
            "basic_subjects", "composite_subjects", QuizRepository.KEY_BANKS, QuizRepository.KEY_NOTES,
            "knowledge_entries", "knowledge_chapters", "knowledge_sections", "knowledge_favorites",
            QuizRepository.KEY_FAVORITES, QuizRepository.KEY_WRONG, "activities"
        ).forEach { key ->
            require(raw(key) != null) { "备份缺少字段：$key" }; JSONArray(raw(key))
        }
        QuestionJsonCodec.validateBackupStructure(
            JSONObject().put("banks", JSONArray(raw(QuizRepository.KEY_BANKS))).put("notes", JSONArray(raw(QuizRepository.KEY_NOTES)))
                .put("favorites", JSONArray(raw(QuizRepository.KEY_FAVORITES))).put("wrongBook", JSONArray(raw(QuizRepository.KEY_WRONG)))
        )
        val basics = SubjectCatalog.basics(raw("basic_subjects")); val composites = SubjectCatalog.composites(raw("composite_subjects"))
        val banks = QuestionJsonCodec.parseBanks(raw(QuizRepository.KEY_BANKS)).value
        val entries = KnowledgeCodec.decode(raw("knowledge_entries")); val chapters = KnowledgeLearningCodec.chapters(raw("knowledge_chapters"))
        val sections = KnowledgeLearningCodec.sections(raw("knowledge_sections"))
        val notes = QuestionJsonCodec.parseNotes(raw(QuizRepository.KEY_NOTES))
        SubjectCatalog.validate(basics, composites, chapters, banks, entries, notes, sections = sections)
        val favorites = parseFavorites(raw(QuizRepository.KEY_FAVORITES)); val wrong = parseWrong(raw(QuizRepository.KEY_WRONG))
        listOf(favorites.map { it.bankId to it.question.id }, wrong.map { it.bankId to it.question.id }).forEach { refs ->
            require(refs.distinct().size == refs.size && refs.all { (bank, question) -> banks.any { it.id == bank && it.questions.any { q -> q.id == question } } }) { "收藏或错题引用无效" }
        }
        val redirects = stringMapFrom(JSONObject(raw("knowledge_redirects") ?: "{}"))
        require(redirects.all { (source, target) -> source.isNotBlank() && source != target && entries.none { it.id == source } && entries.any { it.id == target } }) { "知识重定向无效" }
        val favoritesKnowledge = KnowledgeLearningCodec.favorites(raw("knowledge_favorites"))
        KnowledgeLearningCodec.validate(chapters, entries, SubjectCatalog.libraries(basics), favoritesKnowledge, sections = sections)
        val activities = parseActivities(raw("activities")); require(activities.map { it.id }.distinct().size == activities.size) { "打卡活动重复" }
        val sessions = listOf(QuizRepository.KEY_PRACTICE, QuizRepository.KEY_KNOWLEDGE_PRACTICE).mapNotNull { key -> raw(key)?.let { requireNotNull(parsePractice(it)) { "练习进度无效" } } } +
            JSONArray(raw("linked_practices") ?: "[]").let { a -> (0 until a.length()).map { requireNotNull(parsePractice(a.getJSONObject(it).toString())) { "关联练习无效" } } }
        sessions.forEach { s -> require(s.questions.map { it.question.id }.distinct().size == s.questions.size && s.questions.all { ref -> ref.question.id in s.committed || banks.any { it.id == ref.bankId && it.questions.any { q -> q.id == ref.question.id } } }) { "练习题目引用无效" } }
        val parents = stringMapFrom(JSONObject(raw("linked_practice_parents") ?: "{}"))
        require(parents.all { (child, parent) -> child != parent && sessions.any { it.activitySessionId == child } && sessions.any { it.activitySessionId == parent } }) { "关联练习关系无效" }
        parents.keys.forEach { start -> val visited = mutableSetOf<String>(); var at: String? = start; while (at != null) { require(visited.add(at)) { "关联练习循环" }; at = parents[at] } }
        KnowledgeLearningCodec.review(raw("knowledge_review"))?.let { review -> require(review.ids.all { id -> entries.any { it.id == id } }) { "知识复习引用无效" } }
        val libraries = SubjectCatalog.libraries(basics)
        fun validateDraft(note: QuestionNote, bank: QuizBank) {
            val allowed = if (basics.any { it.id == bank.subjectId }) setOf(bank.subjectId) else composites.first { it.id == bank.subjectId }.basicSubjectIds.toSet()
            require(note.blocks.map { it.id }.distinct().size == note.blocks.size && note.blocks.all { block ->
                val entry = entries.firstOrNull { it.id == block.knowledgeId }
                val library = libraries.firstOrNull { it.id == block.destinationLibraryId }
                (block.knowledgeId == null || block.syncConflict || entry != null && entry.subjectId in allowed) &&
                    (block.destinationLibraryId == null || library?.subjectId in allowed) &&
                    (block.destinationSectionId == null || sections.any {
                        it.id == block.destinationSectionId && it.libraryId == block.destinationLibraryId &&
                            (block.knowledgeId != null || bank.chapterId == null || it.chapterId == bank.chapterId)
                    })
            }) { "知识草稿引用无效" }
        }
        val draftMap = JSONObject(raw("editor_drafts_v7") ?: "{}")
        val draftOwners = mutableMapOf<String, QuizBank>()
        draftMap.keys().forEach { key ->
            val draft = draftMap.getJSONObject(key)
            val owner = banks.firstOrNull { it.id == draft.getString("bankId") } ?: error("草稿题库不存在")
            val question = QuestionJsonCodec.parseQuestion(draft.getJSONObject("question"))
            val note = DraftNoteCodec.decode(draft.getJSONArray("notes").toString()) ?: error("知识草稿无效")
            require(note.questionId == question.id && key == "${owner.id}:${question.id}") { "草稿题目归属无效" }
            validateDraft(note, owner); draftOwners[question.id] = owner
        }
        values.keys.filter { it.startsWith("note_draft:") }.forEach { key ->
            val questionId = key.removePrefix("note_draft:")
            val owner = banks.firstOrNull { bank -> bank.questions.any { it.id == questionId } } ?: draftOwners[questionId] ?: error("本题知识草稿题目不存在")
            val note = DraftNoteCodec.decode(raw(key)) ?: error("本题知识草稿无效")
            require(note.questionId == questionId) { "本题知识草稿归属无效" }; validateDraft(note, owner)
        }
        raw("active_editor_v7")?.let { require(draftMap.has(it)) { "当前题目草稿不存在" } }
        raw("active_note_v7")?.let { rawActive ->
            val active = JSONObject(rawActive)
            require(banks.any { it.id == active.getString("bankId") && it.questions.any { q -> q.id == active.getString("questionId") } }) { "当前本题知识入口无效" }
        }
        raw("knowledge_editor_draft")?.let { rawDraft ->
            val draft = JSONObject(rawDraft)
            require(draft.getString("id").isNotBlank() && draft.opt("title") is String && draft.opt("text") is String) { "独立知识草稿无效" }
            NoteBlockKind.valueOf(draft.getString("kind"))
            val library = draft.optString("libraryId").takeUnless { it.isBlank() || it == "null" }
            require(!draft.has("chapterId")) { "旧版知识草稿位置需要转换" }
            val section = draft.optString("sectionId").takeUnless { it.isBlank() || it == "null" }
            require(library == null || SubjectCatalog.libraries(basics).any { it.id == library }) { "知识草稿科目不存在" }
            require(section == null || sections.any { it.id == section && it.libraryId == library }) { "知识草稿小节不存在" }
        }
        raw(KnowledgeDraftStore.MAP)?.let { encoded ->
            val map = JSONObject(encoded)
            val drafts = map.keys().asSequence().associateWith { key -> KnowledgeDraftStore.decode(map.getJSONObject(key)).also { require(it.id == key) { "草稿标识不一致" } } }
            drafts.values.forEach { d ->
                require(d.libraryId == null || libraries.any { it.id == d.libraryId }) { "知识草稿科目不存在" }
                require(d.sectionId == null || sections.any { it.id == d.sectionId && it.libraryId == d.libraryId }) { "知识草稿小节不存在" }
                require(d.parentKnowledgeId == null || drafts.containsKey(d.parentKnowledgeId) || entries.any { it.id == d.parentKnowledgeId }) { "母知识点不存在" }
                d.parentKnowledgeId?.let { parent -> require(parent != d.id && (drafts[parent]?.libraryId ?: entries.firstOrNull { it.id == parent }?.libraryId) == d.libraryId) { "母知识点必须属于同科目" } }
                require(d.returnToDraftId == null || d.returnToDraftId != d.id && d.returnToDraftId in drafts) { "草稿返回目标无效" }
                val ancestors = mutableSetOf(d.id); var cursor = d.parentKnowledgeId
                while (cursor != null && cursor in drafts) { require(ancestors.add(cursor)) { "草稿层级不能循环" }; cursor = drafts[cursor]?.parentKnowledgeId }
                require(d.prerequisiteIds.distinct().size == d.prerequisiteIds.size && d.prerequisiteIds.all { id -> entries.any { it.id == id && it.libraryId == d.libraryId } && id != d.id }) { "前置草稿引用无效" }
                val graphEntry = (entries.firstOrNull { it.id == d.id } ?: KnowledgeEntry(id = d.id, title = "草稿", markdown = "", libraryId = d.libraryId.orEmpty())).copy(prerequisiteIds = d.prerequisiteIds)
                KnowledgePrerequisites.validate(entries.filterNot { it.id == d.id } + graphEntry)
            }
            val stack = KnowledgePrerequisites.ids(JSONArray(raw(KnowledgeDraftStore.STACK) ?: "[]"))
            require(stack.distinct().size == stack.size && stack.all { it in drafts }) { "知识编辑返回栈无效" }
            stack.zipWithNext().forEach { (parent, child) -> require(drafts.getValue(child).parentKnowledgeId == parent || drafts.getValue(child).returnToDraftId == parent) { "知识编辑返回关系无效" } }
            raw(KnowledgeDraftStore.ACTIVE)?.let { require(it in drafts || stack.isEmpty()) { "当前知识草稿不存在" } }
        }
        val imageRoot = dir.canonicalPath + File.separator
        fun images(value: Any?) {
            when (value) {
                is JSONObject -> value.keys().forEach { key ->
                    val item = value.opt(key)
                    if (key in setOf("localPath", "originalPath", "backgroundImage", "image") && item is String && item.isNotBlank()) require(File(item).isFile && File(item).canonicalPath.startsWith(imageRoot)) { "备份图片缺失或路径无效" }
                    else images(item)
                }
                is JSONArray -> for (i in 0 until value.length()) images(value.opt(i))
            }
        }
        values.forEach { (key, value) -> if (value is String && key !in setOf(QuizRepository.KEY_PROFILE_NAME, QuizRepository.KEY_PROFILE_AVATAR)) { if (value.startsWith("{")) images(JSONObject(value)) else if (value.startsWith("[")) images(JSONArray(value)) } }
        raw(QuizRepository.KEY_PROFILE_AVATAR)?.takeIf { it.isNotBlank() }?.let { require(File(it).isFile && File(it).canonicalPath.startsWith(imageRoot)) { "头像图片无效" } }
        raw(QuizRepository.KEY_PROFILE_BACKGROUND)?.let { j -> JSONObject(j).optString("preset").takeIf { it.isNotBlank() }?.let { BackgroundPreset.valueOf(it) } }
        AiPreferences.decode(raw("ai_preferences"))
    }

    private fun importedAsset(path: String, dir: File): String {
        require(path.startsWith("assets/")) { "备份图片必须来自归档内的 assets 目录" }
        val file = File(dir, path).canonicalFile
        require(file.isFile && file.path.startsWith(dir.canonicalPath + File.separator)) { "备份图片缺失或路径无效" }
        return file.absolutePath
    }

    private fun relocateAssets(value: Any?, dir: File): Any? = when (value) {
        is JSONObject -> JSONObject().also { out ->
            value.keys().forEach { key ->
                val item = value.opt(key)
                out.put(
                    key,
                    when {
                        key in setOf("localPath", "originalPath", "avatar", "backgroundImage", "image") && item is String && item.isNotBlank() -> importedAsset(item, dir)
                        key == QuizRepository.KEY_PROFILE_AVATAR && item is JSONObject -> JSONObject(item.toString()).put("value", importedAsset(item.getString("value"), dir))
                        key == "createdPaths" && item is JSONArray -> JSONArray().also { paths -> for (i in 0 until item.length()) paths.put(importedAsset(item.getString(i), dir)) }
                        else -> relocateAssets(item, dir)
                    }
                )
            }
        }
        is JSONArray -> JSONArray().also { out -> for (i in 0 until value.length()) out.put(relocateAssets(value.opt(i), dir)) }
        else -> value
    }
}
