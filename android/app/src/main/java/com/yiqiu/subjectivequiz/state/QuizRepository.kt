package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.activitiesToJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.boolMapFrom
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.eyeComfortJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.favoritesToJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.jsonStringSet
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.linkedJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.nameChangesJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseActivities
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseEyeComfort
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseFavorites
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parsePractice
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseTagSnapshots
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.parseWrong
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.practiceJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.stringMapFrom
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.tagSnapshotsJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.wrongToJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class QuestionSaveWithExamplesResult(
    val createdExamples: Int = 0,
    val alreadyExampleCount: Int = 0
)

class QuizRepository(private val context: Context, private val today: () -> java.time.LocalDate = { java.time.LocalDate.now() }) {
    internal val appContext: Context get() = context
    internal val todayProvider: () -> java.time.LocalDate get() = today
    private val legacyPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    internal val dbStore = QuizDatabaseStore(context, legacyPrefs)
    internal val storage: SharedPreferences = QuizStorageAdapter(dbStore, legacyPrefs)
    private val prefs: SharedPreferences get() = storage

    private val cascadeDeleteEngine = QuizCascadeDeleteEngine(this)
    private val backupManager = QuizBackupManager(this)
    private val practiceManager = QuizPracticeManager(this)

    val banks = mutableStateListOf<QuizBank>()
    val subjects = mutableStateListOf<Subject>()
    val basicSubjects = mutableStateListOf<BasicSubject>()
    val compositeSubjects = mutableStateListOf<CompositeSubject>()
    val knowledge = mutableStateListOf<KnowledgeEntry>()
    val knowledgeLibraries = mutableStateListOf<KnowledgeLibrary>()
    val subjectChapters = mutableStateListOf<SubjectChapter>()
    val knowledgeChapters get() = subjectChapters
    val knowledgeSections = mutableStateListOf<SubjectSection>()
    val knowledgeFavorites = mutableStateListOf<KnowledgeFavorite>()
    var knowledgeReview by mutableStateOf<KnowledgeReview?>(null); private set
    internal val knowledgeRedirectsMap = mutableMapOf<String, String>()
    private val knowledgeRedirects get() = knowledgeRedirectsMap
    val knowledgeNameChanges = mutableStateListOf<KnowledgeRename>()
    internal val linkedParentsMap = mutableMapOf<String, String>()
    private val linkedParents get() = linkedParentsMap
    val wrongBook = mutableStateListOf<WrongQuestionEntry>()
    val favorites = mutableStateListOf<FavoriteQuestionEntry>()
    val linkedPractices = mutableStateListOf<PracticeSession>()
    val activities = mutableStateListOf<StudyActivity>()
    internal val notesMap = mutableStateMapOf<String, QuestionNote>()
    private val notes get() = notesMap
    var activeBankId by mutableStateOf<String?>(null); private set
    var practiceSession by mutableStateOf<PracticeSession?>(null); private set
    var knowledgePracticeSession by mutableStateOf<PracticeSession?>(null); private set
    var profileName by mutableStateOf(""); private set
    var profileAvatarPath by mutableStateOf<String?>(null); private set
    var profileBackground by mutableStateOf<ProfileBackground>(ProfileBackground.Default); private set
    var themePreferences by mutableStateOf(ThemePreferences()); private set
    var eyeComfortPreferences by mutableStateOf(EyeComfortPreferences()); private set
    var aiPreferences by mutableStateOf(AiPreferences()); private set
    var updatePreferences by mutableStateOf(UpdatePreferences()); private set

    init { loadAndMigrate(); reconcileActiveReviewActivities() }

    /** Queries the SQLite FTS5 index for matching question IDs (empty if no match or blank query). */
    fun searchFtsQuestions(query: String, limit: Int = 200): Set<String> =
        dbStore.searchFts(query, QuizDatabaseStore.TYPE_QUESTION, limit)

    /** Queries the SQLite FTS5 index for matching knowledge entry IDs (empty if no match or blank query). */
    fun searchFtsKnowledge(query: String, limit: Int = 200): Set<String> =
        dbStore.searchFts(query, QuizDatabaseStore.TYPE_KNOWLEDGE, limit)

    internal fun scheduleSearchIndexRefresh() {
        dbStore.rebuildSearchIndexAsync(banks, knowledge)
    }

    internal fun reloadAfterRestore() {
        loadAndMigrate()
        reconcileActiveReviewActivities()
    }

    internal fun updateSessionsAfterDelete(
        activeBankId: String?,
        practice: PracticeSession?,
        knowledgePractice: PracticeSession?,
        linkedPractices: List<PracticeSession>,
        linkedParents: Map<String, String>,
        review: KnowledgeReview?
    ) {
        this.activeBankId = activeBankId
        this.practiceSession = practice
        this.knowledgePracticeSession = knowledgePractice
        this.linkedPractices.clear(); this.linkedPractices.addAll(linkedPractices)
        this.linkedParentsMap.clear(); this.linkedParentsMap.putAll(linkedParents)
        this.knowledgeReview = review
    }

    internal fun setPracticeInternal(s: PracticeSession?, sessionId: String?) {
        if (sessionId == null) practiceSession = s
        else if (sessionId == KNOWLEDGE_PRACTICE_SESSION_ID) knowledgePracticeSession = s
        else {
            val at = linkedPractices.indexOfFirst { it.activitySessionId == sessionId }
            if (s == null) { if (at >= 0) linkedPractices.removeAt(at) }
            else if (at >= 0) linkedPractices[at] = s
        }
    }

    val activeBank: QuizBank? get() = banks.firstOrNull { it.id == activeBankId } ?: banks.firstOrNull()
    val regularBanks: List<QuizBank> get() = banks.filter { it.kind == BankKind.REGULAR }
    fun exampleBank(sectionId: String?): QuizBank? = sectionId?.let { id -> banks.firstOrNull { it.kind == BankKind.EXAMPLE && it.sectionId == id } }
    fun isExampleBank(bankId: String?): Boolean = bankId != null && banks.firstOrNull { it.id == bankId }?.kind == BankKind.EXAMPLE
    fun exampleQuestionCount(sectionId: String): Int = exampleBank(sectionId)?.questions?.size ?: 0
    fun subjectExampleQuestionCount(id: String): Int = banks.filter { it.subjectId == id && it.kind == BankKind.EXAMPLE }.sumOf { it.questions.size }
    fun ensureExampleBank(sectionId: String): QuizBank {
        banks.firstOrNull { it.kind == BankKind.EXAMPLE && it.sectionId == sectionId }?.let { return it }
        val section = knowledgeSections.firstOrNull { it.id == sectionId } ?: error("小节已不存在")
        val bank = ExampleBanks.bankFor(section)
        require(banks.none { it.id == bank.id }) { "例题题库标识冲突，请检查旧数据" }
        commitCatalog(sections = knowledgeSections.toList(), nextBanks = banks.toList() + bank)
        return bank
    }
    /** Finds an existing semantic example copy bound to [knowledgeId], if present. */
    fun findExampleQuestion(knowledgeId: String, prompt: QuestionContent, answer: QuestionContent): QuestionRef? {
        if (!prompt.isValid() || !answer.isValid()) return null
        val resolvedId = resolveKnowledgeId(knowledgeId) ?: return null
        val entry = knowledge.firstOrNull { it.id == resolvedId } ?: return null
        val bank = exampleBank(entry.sectionId) ?: return null
        val match = bank.questions.firstOrNull { q ->
            q.prompt.semanticEquals(prompt) && q.answer.semanticEquals(answer) &&
                noteFor(q.id).blocks.any { it.knowledgeId?.let(::resolveKnowledgeId) == resolvedId }
        } ?: return null
        return QuestionRef(bank.id, bank.name, match)
    }
    /** Removes a generated example copy from its section example bank while preserving ordinary questions. */
    fun removeExampleQuestion(bankId: String, questionId: String) {
        require(isExampleBank(bankId)) { "只能移除例题题库中的例题副本" }
        deleteQuestion(bankId, questionId)
    }
    /**
     * Copies a question into the knowledge's section example bank and binds the copy to that
     * knowledge. Returns the new example, or null when the same content is already an example
     * for this knowledge. The original question and its note are left untouched.
     */
    fun setQuestionAsExample(knowledgeId: String, prompt: QuestionContent, answer: QuestionContent): QuestionRef? {
        val entry = knowledge.firstOrNull { it.id == knowledgeId } ?: error("知识点尚未保存")
        val sectionId = entry.sectionId ?: error("知识点缺少所属小节")
        require(prompt.isValid()) { "请先完整填写题面" }
        require(answer.isValid()) { "请先完整填写参考答案" }
        val blocks = prompt.editBlocks() + answer.editBlocks()
        require(blocks.none { it.kind == NoteBlockKind.MARKDOWN && com.yiqiu.subjectivequiz.ui.MathMarkdown.containsForbiddenImage(it.text) }) { "Markdown 不允许图片语法，请添加图片块" }
        require(blocks.flatMap { it.images }.all { File(it.localPath).isFile && it.originalPath?.let { path -> File(path).isFile } != false }) { "图片文件缺失，请重新选择图片" }
        val bank = ensureExampleBank(sectionId)
        if (findExampleQuestion(knowledgeId, prompt, answer) != null) return null
        val id = UUID.randomUUID().toString()
        val question = Question(id = id, number = nextNumber(bank.id), prompt = prompt, answer = answer)
        saveQuestionWithNote(bank.id, question, QuestionNote(id, blocks = listOf(entry.toBlock())))
        return QuestionRef(bank.id, bank.name, question)
    }
    /** Same copy operation for a question already bound to the knowledge point. */
    fun setQuestionAsExample(knowledgeId: String, ref: QuestionRef): QuestionRef? {
        require(noteFor(ref.question.id).blocks.any { it.knowledgeId == knowledgeId }) { "该题目未关联当前知识点" }
        return setQuestionAsExample(knowledgeId, ref.question.prompt, ref.question.answer)
    }
    fun dismissKnowledgeNameChanges() { check(prefs.edit().remove("knowledge_name_changes180").commit()); knowledgeNameChanges.clear() }
    private fun loadAndMigrate() {
        banks.clear(); subjects.clear(); basicSubjects.clear(); compositeSubjects.clear()
        knowledge.clear(); knowledgeLibraries.clear(); knowledgeChapters.clear(); knowledgeSections.clear(); knowledgeFavorites.clear()
        favorites.clear(); wrongBook.clear(); notes.clear(); activities.clear(); linkedPractices.clear(); linkedParents.clear()
        basicSubjects.addAll(SubjectCatalog.basics(prefs.getString("basic_subjects", null)))
        compositeSubjects.addAll(SubjectCatalog.composites(prefs.getString("composite_subjects", null)))
        rebuildSubjects()
        knowledge.addAll(KnowledgeCodec.decode(prefs.getString("knowledge_entries", null)))
        knowledgeChapters.addAll(KnowledgeLearningCodec.chapters(prefs.getString("knowledge_chapters", null)))
        knowledgeSections.addAll(KnowledgeLearningCodec.sections(prefs.getString("knowledge_sections", null)))
        val parsedBanks = QuestionJsonCodec.parseBanks(prefs.getString(KEY_BANKS, null)).value
        val ensuredBanks = ExampleBanks.ensure(knowledgeSections, parsedBanks)
        val exampleBanksAdded = ensuredBanks != parsedBanks
        banks.addAll(ensuredBanks)
        knowledgeFavorites.addAll(KnowledgeLearningCodec.favorites(prefs.getString("knowledge_favorites", null)))
        QuestionJsonCodec.parseNotes(prefs.getString(KEY_NOTES, null)).forEach { notes[it.questionId] = it }
        favorites.addAll(parseFavorites(prefs.getString(KEY_FAVORITES, null)))
        wrongBook.addAll(parseWrong(prefs.getString(KEY_WRONG, null)))
        activities.addAll(parseActivities(prefs.getString("activities", null)))
        knowledgeRedirects.clear(); knowledgeRedirects.putAll(stringMapFrom(JSONObject(prefs.getString("knowledge_redirects", "{}").orEmpty())))
        practiceSession = parsePractice(prefs.getString(KEY_PRACTICE, null))
        knowledgePracticeSession = parsePractice(prefs.getString(KEY_KNOWLEDGE_PRACTICE, null))
        JSONArray(prefs.getString("linked_practices", "[]")).let { a ->
            for (i in 0 until a.length()) parsePractice(a.getJSONObject(i).toString())?.let(linkedPractices::add)
        }
        linkedParents.putAll(stringMapFrom(JSONObject(prefs.getString("linked_practice_parents", "{}").orEmpty())))
        knowledgeReview = KnowledgeLearningCodec.review(prefs.getString("knowledge_review", null))
        activeBankId = prefs.getString(KEY_ACTIVE_BANK, null)?.takeIf { id -> banks.any { it.id == id } }
        profileName = prefs.getString(KEY_PROFILE_NAME, "").orEmpty()
        profileAvatarPath = prefs.getString(KEY_PROFILE_AVATAR, null)?.takeIf { File(it).isFile }
        profileBackground = parseProfileBackground(prefs.getString(KEY_PROFILE_BACKGROUND, null))
        themePreferences = ThemePreferences.fromHex(prefs.getString(KEY_THEME_SEED, null))
        eyeComfortPreferences = parseEyeComfort(runCatching { JSONObject(prefs.getString(KEY_EYE_COMFORT, "{}").orEmpty()) }.getOrNull())
        aiPreferences = AiPreferences.decode(prefs.getString("ai_preferences", null))
        updatePreferences = UpdatePreferences.decode(prefs.getString(KEY_UPDATE_PREFS, null))
        SubjectCatalog.validate(basicSubjects, compositeSubjects, knowledgeChapters, banks, knowledge, notes.values.toList(), sections = knowledgeSections)
        if (exampleBanksAdded) {
            check(prefs.edit().putString(KEY_BANKS, QuestionJsonCodec.banksToJson(banks)).commit()) { "例题题库初始化失败" }
        }
        scheduleSearchIndexRefresh()
    }
    internal fun rebuildSubjects() {
        subjects.clear(); subjects.addAll(basicSubjects.map { Subject(it.id, it.name) } + compositeSubjects.map { Subject(it.id, it.name) })
        knowledgeLibraries.clear(); knowledgeLibraries.addAll(SubjectCatalog.libraries(basicSubjects))
    }
    fun basicIdsForSubject(id: String?): Set<String> = if (basicSubjects.any { it.id == id }) setOf(id!!)
        else compositeSubjects.firstOrNull { it.id == id }?.basicSubjectIds?.toSet().orEmpty()
    fun librariesForSubject(id: String?): List<KnowledgeLibrary> = if (id == null) knowledgeLibraries.toList()
        else knowledgeLibraries.filter { it.subjectId in basicIdsForSubject(id) }
    fun isComposite(id: String?) = compositeSubjects.any { it.id == id }

    fun updateProfile(name: String, avatarPath: String?) {
        val old = profileAvatarPath
        if (old != null && old != avatarPath && old.contains("${File.separator}profile${File.separator}")) runCatching { File(old).delete() }
        profileName = name
        profileAvatarPath = avatarPath
        prefs.edit().putString(KEY_PROFILE_NAME, name).putString(KEY_PROFILE_AVATAR, avatarPath).apply()
    }

    fun updateThemePreferences(theme: ThemePreferences) {
        check(prefs.edit().putString(KEY_THEME_SEED, theme.seedHex).commit()) { "无法保存主题颜色" }
        themePreferences = theme
    }

    fun updateEyeComfortPreferences(value: EyeComfortPreferences) {
        if (value == eyeComfortPreferences) return
        check(prefs.edit().putString(KEY_EYE_COMFORT, eyeComfortJson(value).toString()).commit()) { "无法保存护眼设置" }
        eyeComfortPreferences = value
    }

    fun updateAppUpdatePreferences(value: UpdatePreferences) {
        if (value == updatePreferences) return
        check(prefs.edit().putString(KEY_UPDATE_PREFS, value.toJson().toString()).commit()) { "无法保存更新设置" }
        updatePreferences = value
    }

    private val backgroundDir get() = File(context.filesDir, StorageNames.BACKGROUND).apply { mkdirs() }
    private fun parseProfileBackground(raw: String?): ProfileBackground = runCatching {
        if (raw.isNullOrBlank()) return@runCatching ProfileBackground.Default
        val value = JSONObject(raw)
        when (value.optString("type")) {
            "preset" -> ProfileBackground.Preset(BackgroundPreset.valueOf(value.getString("preset")))
            "image" -> value.optString("image").takeIf { path ->
                val file = File(path).canonicalFile
                file.isFile && file.path.startsWith(File(context.filesDir, "v13").canonicalPath + File.separator)
            }?.let(ProfileBackground::Image) ?: ProfileBackground.Default
            else -> ProfileBackground.Default
        }
    }.getOrDefault(ProfileBackground.Default)

    fun updateProfileBackground(background: ProfileBackground) {
        if (background is ProfileBackground.Image) {
            val file = File(background.localPath).canonicalFile
            require(file.isFile && file.path.startsWith(File(context.filesDir, "v13").canonicalPath + File.separator)) { "背景图片必须保存在应用私有目录" }
        }
        val previous = profileBackground
        val value = when (background) {
            ProfileBackground.Default -> JSONObject().put("type", "default")
            is ProfileBackground.Preset -> JSONObject().put("type", "preset").put("preset", background.id.name)
            is ProfileBackground.Image -> JSONObject().put("type", "image").put("image", background.localPath)
        }
        check(prefs.edit().putString(KEY_PROFILE_BACKGROUND, value.toString()).commit()) { "无法保存背景设置" }
        profileBackground = background
        if (previous is ProfileBackground.Image && previous.localPath != (background as? ProfileBackground.Image)?.localPath) {
            runCatching { File(previous.localPath).canonicalFile }.getOrNull()?.takeIf { it.parentFile == backgroundDir.canonicalFile }?.delete()
        }
    }

    fun selectBank(id: String) { if (banks.any { it.id == id }) { activeBankId = id; persistAll() } }
    fun createBank(name: String, subjectId: String? = null, chapterId: String? = null, sectionId: String? = null): QuizBank {
        require(name.isNotBlank() && subjects.any { it.id == subjectId }) { "请填写名称并选择科目" }
        val bank = QuizBank(name = name.trim(), subjectId = subjectId, chapterId = chapterId, sectionId = sectionId)
        SubjectCatalog.validate(basicSubjects, compositeSubjects, knowledgeChapters, banks + bank, knowledge, sections = knowledgeSections)
        banks += bank; activeBankId = bank.id; persistAll(); return bank
    }
    fun renameBank(id: String, name: String) {
        val i = banks.indexOfFirst { it.id == id }; if (i < 0) return
        require(banks[i].kind != BankKind.EXAMPLE) { "例题题库名称固定为“${ExampleBanks.NAME}”" }
        banks[i] = banks[i].copy(name = name.trim().ifBlank { "未命名题库" })
        banks[i].questions.forEach { refreshSnapshots(id, it) }
        persistAll()
    }
    fun moveBank(bankId: String, subjectId: String, chapterId: String? = null, sectionId: String? = null) {
        val at = banks.indexOfFirst { it.id == bankId }; require(at >= 0)
        require(banks[at].kind != BankKind.EXAMPLE) { "例题题库不能移动到其他位置" }
        val next = banks.toMutableList().apply { set(at, get(at).copy(subjectId = subjectId, chapterId = chapterId, sectionId = sectionId)) }
        SubjectCatalog.validate(basicSubjects, compositeSubjects, knowledgeChapters, next, knowledge, notes.values.toList(), sections = knowledgeSections)
        banks[at] = next[at]; persistAll()
    }
    fun deleteBank(id: String) {
        val bank = banks.firstOrNull { it.id == id } ?: return
        require(bank.kind != BankKind.EXAMPLE) { "例题题库不能单独删除，请删除整个小节" }
        executeDelete(DeleteTarget.Bank(id))
    }

    fun createBasicSubject(name: String): BasicSubject {
        require(name.isNotBlank()) { "请填写科目名称" }
        val subject = BasicSubject(name = name.trim())
        commitSubjects(basicSubjects.toList() + subject, compositeSubjects.toList()); return subject
    }
    fun createCompositeSubject(name: String, basicIds: List<String>): CompositeSubject {
        val subject = CompositeSubject(name = name.trim(), basicSubjectIds = basicIds.distinct())
        SubjectCatalog.validate(basicSubjects, compositeSubjects + subject, knowledgeChapters, banks, knowledge, sections = knowledgeSections)
        commitSubjects(basicSubjects.toList(), compositeSubjects.toList() + subject); return subject
    }
    fun previewCompositeUpdate(id: String, basicIds: List<String>): CompositeUpdateImpact {
        val removed = basicIdsForSubject(id) - basicIds.toSet()
        if (removed.isEmpty()) return CompositeUpdateImpact()
        val removedNames = basicSubjects.filter { it.id in removed }.map { it.name }
        val removedLibs = removed.map(::subjectKnowledgeLibraryId).toSet()
        val removedKnowledgeIds = knowledge.filter { it.subjectId in removed }.map { it.id }.toSet()
        val compositeBankIds = banks.filter { it.subjectId == id }.map { it.id }.toSet()
        val compositeQuestionIds = banks.filter { it.id in compositeBankIds }.flatMap { it.questions }.map { it.id }.toSet()
        val unlinkedQuestions = compositeQuestionIds.count { qid ->
            notes[qid]?.blocks?.any { it.knowledgeId in removedKnowledgeIds } == true
        }
        var affectedDrafts = 0
        val editorDrafts = JSONObject(prefs.getString("editor_drafts_v7", "{}").orEmpty())
        editorDrafts.keys().forEach { key ->
            val draft = editorDrafts.getJSONObject(key)
            if (draft.optString("bankId") in compositeBankIds) {
                val note = DraftNoteCodec.decode(draft.optJSONArray("notes")?.toString())
                if (note?.blocks?.any { it.knowledgeId in removedKnowledgeIds || it.destinationLibraryId in removedLibs } == true) affectedDrafts++
            }
        }
        prefs.all.filterKeys { it.startsWith("note_draft:") }.forEach { (key, raw) ->
            val qid = key.removePrefix("note_draft:")
            if (qid in compositeQuestionIds) {
                val note = DraftNoteCodec.decode(raw as? String)
                if (note?.blocks?.any { it.knowledgeId in removedKnowledgeIds || it.destinationLibraryId in removedLibs } == true) affectedDrafts++
            }
        }
        return CompositeUpdateImpact(removedNames, unlinkedQuestions, affectedDrafts)
    }
    fun updateCompositeSubject(id: String, name: String, basicIds: List<String>) {
        val cleanedIds = basicIds.distinct()
        val nextComposites = compositeSubjects.map { if (it.id == id) it.copy(name = name.trim(), basicSubjectIds = cleanedIds) else it }
        val removed = basicIdsForSubject(id) - cleanedIds.toSet()
        if (removed.isEmpty()) {
            commitSubjects(basicSubjects.toList(), nextComposites)
            return
        }
        val allowed = cleanedIds.toSet()
        val nextLibraries = SubjectCatalog.libraries(basicSubjects)
        val compositeBanks = banks.filter { it.subjectId == id }.associateBy { it.id }
        val compositeQuestionIds = compositeBanks.values.flatMap { it.questions }.map { it.id }.toSet()
        val nextNotes = notes.toMutableMap()
        compositeQuestionIds.forEach { qid ->
            val old = nextNotes[qid] ?: return@forEach
            val keptBlocks = old.blocks.filter { block ->
                val kid = block.knowledgeId ?: return@filter true
                knowledge.firstOrNull { it.id == kid }?.subjectId in allowed
            }
            if (keptBlocks.isEmpty()) nextNotes.remove(qid) else if (keptBlocks != old.blocks) nextNotes[qid] = old.copy(blocks = keptBlocks)
        }
        SubjectCatalog.validate(basicSubjects, nextComposites, subjectChapters, banks, knowledge, nextNotes.values.toList(), knowledgeSections)
        val edit = prefs.edit().putInt(KEY_SCHEMA, SCHEMA_VERSION)
            .putString("basic_subjects", SubjectCatalog.basics(basicSubjects))
            .putString("composite_subjects", SubjectCatalog.composites(nextComposites))
            .putString(KEY_NOTES, QuestionJsonCodec.notesToJson(nextNotes.values))
        val allowedEntries = knowledge.filter { it.subjectId in allowed }
        val editorDrafts = JSONObject(prefs.getString("editor_drafts_v7", "{}").orEmpty())
        var editorDraftsChanged = false
        val draftOwners = mutableMapOf<String, QuizBank>()
        editorDrafts.keys().asSequence().toList().forEach { key ->
            val draft = editorDrafts.getJSONObject(key)
            val owner = compositeBanks[draft.optString("bankId")] ?: return@forEach
            val qid = draft.optJSONObject("question")?.optString("id").orEmpty()
            if (qid.isNotBlank()) draftOwners[qid] = owner
            val note = DraftNoteCodec.decode(draft.optJSONArray("notes")?.toString()) ?: return@forEach
            val sanitized = cascadeDeleteEngine.sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, knowledgeRedirects, nextLibraries, knowledgeSections)
            if (sanitized != note) {
                draft.put("notes", JSONArray(DraftNoteCodec.encode(sanitized)))
                editorDrafts.put(key, draft)
                editorDraftsChanged = true
            }
        }
        if (editorDraftsChanged) edit.putString("editor_drafts_v7", editorDrafts.toString())
        prefs.getString("active_editor_draft_v1", null)?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()?.let { draft ->
                val owner = compositeBanks[draft.optString("bankId")]
                val note = owner?.let { DraftNoteCodec.decode(draft.optJSONArray("notes")?.toString()) }
                if (owner != null && note != null) {
                    val sanitized = cascadeDeleteEngine.sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, knowledgeRedirects, nextLibraries, knowledgeSections)
                    if (sanitized != note) edit.putString("active_editor_draft_v1", draft.put("notes", JSONArray(DraftNoteCodec.encode(sanitized))).toString())
                }
            }
        }
        prefs.all.filterKeys { it.startsWith("note_draft:") }.forEach { (key, raw) ->
            val qid = key.removePrefix("note_draft:")
            val owner = compositeBanks.values.firstOrNull { b -> b.questions.any { it.id == qid } } ?: draftOwners[qid] ?: return@forEach
            val note = DraftNoteCodec.decode(raw as? String) ?: return@forEach
            val sanitized = cascadeDeleteEngine.sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, knowledgeRedirects, nextLibraries, knowledgeSections)
            if (sanitized != note) edit.putString(key, DraftNoteCodec.encode(sanitized).toString())
        }
        check(edit.commit()) { "科目保存失败，请重试" }
        compositeSubjects.clear(); compositeSubjects.addAll(nextComposites)
        notes.clear(); notes.putAll(nextNotes)
        rebuildSubjects()
    }
    fun renameSubject(id: String, name: String) {
        require(name.isNotBlank()) { "请填写名称" }
        commitSubjects(basicSubjects.map { if (it.id == id) it.copy(name = name.trim()) else it },
            compositeSubjects.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }
    private fun commitSubjects(basics: List<BasicSubject>, composites: List<CompositeSubject>) {
        SubjectCatalog.validate(basics, composites, subjectChapters, banks, knowledge, notes.values.toList(), knowledgeSections)
        check(prefs.edit().putInt(KEY_SCHEMA, SCHEMA_VERSION).putString("basic_subjects", SubjectCatalog.basics(basics))
            .putString("composite_subjects", SubjectCatalog.composites(composites)).commit()) { "科目保存失败，请重试" }
        basicSubjects.clear(); basicSubjects.addAll(basics)
        compositeSubjects.clear(); compositeSubjects.addAll(composites)
        rebuildSubjects()
    }
    fun deleteSubject(id: String) {
        if (basicSubjects.none { it.id == id } && compositeSubjects.none { it.id == id }) return
        executeDelete(DeleteTarget.Subject(id))
    }

    fun previewDelete(target: DeleteTarget): DeleteImpact? = cascadeDeleteEngine.previewDelete(target)

    fun executeDelete(target: DeleteTarget): DeleteImpact? = cascadeDeleteEngine.executeDelete(target)
    fun subjectPath(id: String?): String = subjects.firstOrNull { it.id == id }?.name.orEmpty()
    fun bankPath(id: String): String = banks.firstOrNull { it.id == id }?.let { bank ->
        listOfNotNull(subjectPath(bank.subjectId), knowledgeChapters.firstOrNull { it.id == bank.chapterId }?.name ?: if (isComposite(bank.subjectId)) null else "综合部分", knowledgeSections.firstOrNull { it.id == bank.sectionId }?.name).joinToString(" / ")
    }.orEmpty()
    fun bankDisplayName(bank: QuizBank): String = bankPath(bank.id) + " / " + bank.name
    /** A human-readable bank label for cross-bank collections; example banks use their section. */
    fun bankListName(bankId: String): String = banks.firstOrNull { it.id == bankId }?.let { bank ->
        if (bank.kind != BankKind.EXAMPLE) bank.name
        else knowledgeSections.firstOrNull { it.id == bank.sectionId }?.name ?: ExampleBanks.NAME
    }.orEmpty()
    fun subjectQuestionCount(id: String): Int = banks.filter { it.subjectId == id }.sumOf { it.questions.size }
    fun subjectBankCount(id: String): Int = banks.count { it.subjectId == id && it.kind == BankKind.REGULAR }
    fun rootSubject(id: String?): String? = id?.takeIf { selected -> subjects.any { it.id == selected } }
    fun knowledgeScope(bankId: String): String? = banks.firstOrNull { it.id == bankId }?.subjectId
    fun scopeName(id: String?): String = knowledgeLibraries.firstOrNull { it.id == id }?.name ?: subjects.firstOrNull { it.id == id }?.name ?: "知识库"
    fun knowledgeFor(scope: String?, archived: Boolean = false): List<KnowledgeEntry> = if (knowledgeLibraries.any { it.id == scope }) knowledgeInLibrary(requireNotNull(scope))
        else knowledge.filter { it.subjectId in basicIdsForSubject(scope) }
    fun defaultLibraryForBank(bankId: String): String? = banks.firstOrNull { it.id == bankId }?.let { librariesForSubject(it.subjectId).singleOrNull()?.id }
    fun libraryForBank(bankId: String): String = defaultLibraryForBank(bankId).orEmpty()
    fun libraryName(id: String): String = knowledgeLibraries.firstOrNull { it.id == id }?.name ?: "知识库"
    fun knowledgeInLibrary(id: String, includeInherited: Boolean = true): List<KnowledgeEntry> {
        if (knowledgeLibraries.none { it.id == id }) return emptyList()
        val ids = if (includeInherited) KnowledgeLibraryGraph.includedIds(knowledgeLibraries, id) else setOf(id)
        return knowledge.filter { it.libraryId in ids }
    }
    fun librariesIn(parentId: String?): List<KnowledgeLibrary> = if (parentId == null) knowledgeLibraries.toList() else emptyList()
    @JvmOverloads
    fun createKnowledge(libraryId: String, title: String, markdown: String, kind: NoteBlockKind = NoteBlockKind.MARKDOWN, images: List<QuestionImage> = emptyList(), sectionId: String? = null, id: String = UUID.randomUUID().toString(), contentBlocks: List<KnowledgeContentBlock> = emptyList(), prerequisiteIds: List<String> = emptyList()): KnowledgeEntry {
        require(contentBlocks.isEmpty() || contentBlocks.all { it.hasContent() }) { "请填写每个笔记块的内容，或删除空块" }
        val library = knowledgeLibraries.firstOrNull { it.id == libraryId } ?: error("请先从题库页创建基础科目")
        require(sectionId != null && knowledgeSections.any { it.id == sectionId && it.libraryId == libraryId }) { "请选择知识点所在小节" }
        val prerequisites = prerequisiteIds.distinct()
        val entry = KnowledgeEntry(contentBlocks = contentBlocks, id = id, subjectId = library.subjectId, title = title.trim(), markdown = markdown, kind = kind, images = images, libraryId = libraryId, sectionId = sectionId, originKind = KnowledgeOriginKind.INDEPENDENT, order = (knowledge.filter { it.libraryId == libraryId && it.sectionId == sectionId }.maxOfOrNull { it.order } ?: -1) + 1, prerequisiteIds = prerequisites).let { if (contentBlocks.isEmpty()) it else it.withContent(contentBlocks) }
        knowledge.firstOrNull { it.id == id }?.let { old ->
            if (old.libraryId == libraryId && old.title == entry.title && old.markdown == entry.markdown && old.kind == entry.kind && old.images == entry.images && old.sectionId == sectionId && old.contentBlocks == contentBlocks && old.prerequisiteIds == prerequisites) return old
            throw KnowledgeConflict(id)
        }
        KnowledgeNames.validate(knowledge.toList() + entry)
        KnowledgeLearningCodec.validate(knowledgeChapters, knowledge.toList() + entry, knowledgeLibraries, knowledgeFavorites, sections = knowledgeSections)
        require(entry.title.isNotBlank() && entry.toBlock().hasContent()) { "请填写名称和内容" }
        val next = knowledge.toList() + entry
        val nextActivities = withKnowledgeEntries(next)
        check(prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(next))
            .putString("activities", activitiesToJson(nextActivities).toString()).commit()) { "知识保存失败" }
        knowledge.add(entry); replaceActivities(nextActivities); return entry
    }
    /** Canonical entry, activity, parent draft and editor stack commit together. */
    fun commitKnowledgeDraft(draftId: String, action: KnowledgeSaveAction = KnowledgeSaveAction.STAY): KnowledgeEntry {
        val store = KnowledgeDraftStore(context)
        val drafts = store.all().toMutableMap()
        val draft = drafts[draftId] ?: error("知识草稿不存在")
        require(draft.complete()) { "请填写名称、位置和每个笔记块的内容" }
        val library = knowledgeLibraries.firstOrNull { it.id == draft.libraryId } ?: error("科目已不存在")
        require(knowledgeSections.any { it.id == draft.sectionId && it.libraryId == library.id }) { "小节已不存在，请重新选择" }
        val previous = knowledge.firstOrNull { it.id == draft.id }
        if (previous == null && draft.baseRevision != null) throw KnowledgeConflict(draft.id)
        val base = previous ?: KnowledgeEntry(id = draft.id, subjectId = library.subjectId, title = draft.title.trim(), markdown = draft.text,
            libraryId = library.id, sectionId = draft.sectionId, originKind = KnowledgeOriginKind.INDEPENDENT,
            order = (knowledge.filter { it.sectionId == draft.sectionId }.maxOfOrNull { it.order } ?: -1) + 1)
        require(previous == null || previous.libraryId == draft.libraryId) { "已有知识不能改变所属科目" }
        var candidate = base.copy(title = draft.title.trim(), markdown = draft.text, kind = draft.kind, images = draft.images,
            contentBlocks = draft.contentBlocks, sectionId = draft.sectionId, prerequisiteIds = draft.prerequisiteIds, needsNaming = false)
        if (candidate.contentBlocks.isNotEmpty()) candidate = candidate.withContent(candidate.contentBlocks)
        val changed = previous != null && candidate != previous
        if (previous != null && changed && draft.baseRevision != previous.revision) throw KnowledgeConflict(draft.id)
        val entry = if (changed) candidate.copy(revision = previous!!.revision + 1, updatedAt = System.currentTimeMillis()) else candidate
        val next = knowledge.filterNot { it.id == entry.id } + entry
        KnowledgeNames.validate(next)
        KnowledgeLearningCodec.validate(knowledgeChapters, next, knowledgeLibraries, knowledgeFavorites, sections = knowledgeSections)
        draft.parentKnowledgeId?.let { parentId ->
            val parent = drafts[parentId] ?: error("母知识点草稿不存在")
            require(parent.libraryId == entry.libraryId) { "前置知识必须属于母知识点的科目" }
            val linked = (parent.prerequisiteIds + entry.id).distinct()
            val parentEntry = (next.firstOrNull { it.id == parentId } ?: KnowledgeEntry(id=parentId,title="草稿",markdown="",libraryId=parent.libraryId.orEmpty())).copy(prerequisiteIds=linked)
            KnowledgePrerequisites.validate(next.filterNot { it.id == parentId } + parentEntry)
            drafts[parentId] = parent.copy(prerequisiteIds = linked, updatedAt = System.currentTimeMillis())
        }
        var history = store.stack()
        require(history.lastOrNull() == draft.id) { "只允许保存当前编辑层" }
        when (action) {
            KnowledgeSaveAction.STAY -> drafts[draft.id] = draft.copy(baseRevision=entry.revision,updatedAt=System.currentTimeMillis())
            KnowledgeSaveAction.RETURN -> { drafts.remove(draft.id); history = history.dropLast(1) }
            KnowledgeSaveAction.NEXT -> {
                drafts.remove(draft.id)
                val empty = KnowledgeEditorDraft(libraryId=entry.libraryId,sectionId=entry.sectionId,origin=draft.origin,parentKnowledgeId=draft.parentKnowledgeId,returnToDraftId=draft.returnToDraftId)
                drafts[empty.id]=empty; history=history.dropLast(1)+empty.id
            }
        }
        val nextActivities = withKnowledgeEntries(next)
        val edit = prefs.edit().putString("knowledge_entries",KnowledgeCodec.encode(next)).putString("activities",activitiesToJson(nextActivities).toString())
        KnowledgeDraftStore.stage(edit,drafts,history,history.lastOrNull() ?: draft.id)
        val rollbackKeys=listOf("knowledge_entries","activities",KnowledgeDraftStore.MAP,KnowledgeDraftStore.STACK,KnowledgeDraftStore.ACTIVE,"active_learning_editor","knowledge_editor_draft")
        val before=rollbackKeys.associateWith { prefs.getString(it,null) }
        if(!edit.commit()) {
            val rollback=prefs.edit();before.forEach { (key,value)->if(value==null) rollback.remove(key) else rollback.putString(key,value) };rollback.commit()
            error("保存失败，草稿已保留，请重试")
        }
        knowledge.clear(); knowledge.addAll(next); replaceActivities(nextActivities)
        return entry
    }

    fun knowledgeTags(questionId: String): List<KnowledgeTag> = noteFor(questionId).blocks.mapNotNull { block ->
        knowledge.firstOrNull { it.id == block.knowledgeId && !it.needsNaming }?.let { KnowledgeTag(it.id, it.title, it.libraryId) }
    }.distinctBy { it.id }
    fun resolveKnowledgeId(id: String) = KnowledgeDraftSync.resolveId(id, knowledge.toList(), knowledgeRedirects)
    fun reconcileKnowledge(note: QuestionNote) = KnowledgeDraftSync.reconcile(note, knowledge.toList(), knowledgeRedirects)
    fun knowledgeReferences(id: String): List<QuestionRef> {
        val target = resolveKnowledgeId(id) ?: return emptyList()
        return banks.flatMap { b -> b.questions.filter { q -> notes[q.id]?.blocks?.any { block ->
            block.knowledgeId?.let(::resolveKnowledgeId) == target } == true }.map { QuestionRef(b.id, b.name, it) } }
            .distinctBy { it.question.id }
            .sortedWith(compareBy<QuestionRef>(
                { if (isExampleBank(it.bankId)) 0 else 1 },
                { it.question.number.toIntOrNull() ?: Int.MAX_VALUE },
                { it.question.number }
            ))
    }
    fun sharedChanges(note: QuestionNote): List<KnowledgeEntry> = note.blocks.mapNotNull { block ->
        knowledge.firstOrNull { it.id == block.knowledgeId && block.hasContent() && (it.markdown != block.text || it.title != block.title.trim() || it.kind != block.kind || it.images != block.images || it.contentBlocks != block.contentBlocks || it.prerequisiteIds != block.prerequisiteIds.distinct()) }
    }.distinctBy { it.id }
    private fun prepareNote(note: QuestionNote, bank: QuizBank?, libraryId: String?, legacy: Boolean, number: String? = null): KnowledgeChanges.Prepared {
        var entries = knowledge.toList()
        val reconciled = reconcileKnowledge(note).note
        val blocks = reconciled.blocks.map { block ->
            if (!block.hasContent() && block.knowledgeId == null) return@map block
            val old = block.knowledgeId?.let { id -> entries.firstOrNull { it.id == id } }
            val selected = old?.libraryId ?: block.destinationLibraryId ?: libraryId ?: bank?.let { defaultLibraryForBank(it.id) }
            val lib = knowledgeLibraries.firstOrNull { it.id == selected }
            require(lib != null) { "请选择每个新知识点所在的基础科目" }
            require(bank == null || lib.subjectId in basicIdsForSubject(bank.subjectId)) { "请选择当前科目包含的基础科目知识" }
            val section = old?.sectionId ?: block.destinationSectionId ?: bank?.sectionId
            require(section != null && knowledgeSections.any { it.id == section && it.libraryId == lib.id && (old != null || bank?.chapterId == null || it.chapterId == bank.chapterId) }) { "请选择“${block.title.ifBlank { "新知识点" }}”所在小节" }
            val prepared = KnowledgeChanges.prepare(QuestionNote(note.questionId, listOf(block)), entries, lib.subjectId, legacy = false, libraryId = lib.id)
            val linked = prepared.note.blocks.single()
            val oldIds = entries.map { it.id }.toSet()
            entries = prepared.entries.map { e -> if (e.id in oldIds) e else e.copy(sectionId = section,
                order = (entries.filter { it.sectionId == section }.maxOfOrNull { it.order } ?: -1) + 1,
                originKind = KnowledgeOriginKind.QUESTION,
                origins = bank?.let { listOf(KnowledgeOrigin(it.id, note.questionId, it.name, number ?: it.questions.firstOrNull { q -> q.id == note.questionId }?.number.orEmpty())) }.orEmpty()) }
            linked
        }.filter { it.hasContent() || it.knowledgeId != null }
        KnowledgeNames.validate(entries)
        KnowledgeLearningCodec.validate(knowledgeChapters, entries, knowledgeLibraries, knowledgeFavorites, sections = knowledgeSections)
        return KnowledgeChanges.Prepared(note.copy(blocks = blocks), entries)
    }
    /** Update canonical shared entries while leaving newly authored knowledge unpublished in the question draft. */
    fun syncExistingKnowledge(note: QuestionNote): QuestionNote {
        val reconciled = reconcileKnowledge(note).note
        require(reconciled.blocks.none { it.syncConflict }) { "共享知识已变化，请处理冲突后保存" }
        val shared = reconciled.copy(blocks = reconciled.blocks.filter { it.knowledgeId != null })
        val prepared = if (shared.blocks.isEmpty()) KnowledgeChanges.Prepared(shared, knowledge.toList()) else prepareNote(shared, null, null, false)
        check(prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(prepared.entries)).commit()) { "共享知识保存失败" }
        knowledge.clear(); knowledge.addAll(prepared.entries)
        return reconcileKnowledge(reconciled).note
    }
    private fun scrubDeletedDraftReferences(edit: android.content.SharedPreferences.Editor, deleted: Set<String>) {
        if (deleted.isEmpty()) return
        val before = knowledge.associateBy { it.id }
        val remaining = knowledge.filterNot { it.id in deleted }
        val redirects = knowledgeRedirects.filterNot { it.key in deleted || it.value in deleted }
        fun clean(value: Any?): Any? = when (value) {
            is JSONObject -> if (value.has("questionId") && value.optJSONArray("blocks") != null) {
                val original = DraftNoteCodec.decode(JSONArray().put(value).toString())!!
                val based = original.copy(blocks = original.blocks.map { block ->
                    val old = before[block.knowledgeId]
                    if (block.syncBaseline == null && old?.revision == block.knowledgeRevision) block.copy(syncBaseline = old.baseline()) else block })
                DraftNoteCodec.objectValue(KnowledgeDraftSync.reconcile(based, remaining, redirects).note)
            } else JSONObject().also { result -> value.keys().forEach { key -> result.put(key, clean(value.opt(key))) } }
            is JSONArray -> JSONArray().also { result -> for (i in 0 until value.length()) result.put(clean(value.opt(i))) }
            else -> value
        }
        prefs.all.filterKeys { it.startsWith("note_draft:") || it == "editor_drafts_v7" || it == "active_editor_draft_v1" }.forEach { (key, value) ->
            (value as? String)?.let { raw ->
                val parsed: Any = if (raw.trimStart().startsWith("[")) JSONArray(raw) else JSONObject(raw)
                edit.putString(key, clean(parsed).toString())
            }
        }
    }
    fun publishNote(note: QuestionNote, libraryId: String? = null): QuestionNote {
        val bank = banks.firstOrNull { b -> b.questions.any { it.id == note.questionId } } ?: error("题目不存在")
        val prepared = prepareNote(note, bank, libraryId, legacy = false)
        val nextNotes = notes.toMutableMap().apply { if (prepared.note.blocks.isEmpty()) remove(note.questionId) else put(note.questionId, prepared.note.copy(updatedAt = System.currentTimeMillis())) }
        val nextActivities = withKnowledgeEntries(prepared.entries)
        check(prefs.edit().putString(KEY_NOTES, QuestionJsonCodec.notesToJson(nextNotes.values))
            .putString("knowledge_entries", KnowledgeCodec.encode(prepared.entries))
            .putString("activities", activitiesToJson(nextActivities).toString()).commit()) { "知识保存失败" }
        notes.clear(); notes.putAll(nextNotes); knowledge.clear(); knowledge.addAll(prepared.entries)
        replaceActivities(nextActivities)
        return noteFor(note.questionId)
    }
    fun saveKnowledge(entry: KnowledgeEntry) {
        require(entry.contentBlocks.isEmpty() || entry.contentBlocks.all { it.hasContent() }) { "请填写每个笔记块的内容，或删除空块" }
        val at = knowledge.indexOfFirst { it.id == entry.id }; require(at >= 0)
        val old = knowledge[at]; if (old.revision != entry.revision) throw KnowledgeConflict(entry.id)
        require(entry.libraryId == old.libraryId) { "编辑知识不能改变所属知识库" }
        require(entry.title.isNotBlank() && entry.toBlock().hasContent()) { "请填写名称和内容" }
        require(knowledgeLibraries.any { it.id == entry.libraryId }) { "知识库已不存在" }
        require(entry.kind != NoteBlockKind.IMAGES || !entry.needsNaming || entry.title.trim() != old.title) { "请为图片知识填写名称" }
        val next = knowledge.toMutableList().apply { set(at, entry.copy(title = entry.title.trim(), archived = false, revision = old.revision + 1, updatedAt = System.currentTimeMillis(), needsNaming = old.needsNaming && entry.title.trim() == old.title)) }
        KnowledgeNames.validate(next)
        KnowledgeLearningCodec.validate(knowledgeChapters, next, knowledgeLibraries, knowledgeFavorites, sections = knowledgeSections)
        check(prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(next)).commit())
        knowledge.clear(); knowledge.addAll(next)
    }
    fun archiveKnowledge(id: String, archived: Boolean) {
        val at = knowledge.indexOfFirst { it.id == id }; if (at < 0) return
        saveKnowledge(knowledge[at].copy(archived = archived))
    }
    fun reloadKnowledge(note: QuestionNote): QuestionNote {
        val live = knowledge.associateBy { it.id }
        val seen = mutableSetOf<String>()
        val directIds = note.blocks.mapNotNull { it.knowledgeId }.filter { it in live }.toSet()
        return note.copy(blocks = note.blocks.mapNotNull { block ->
            val id = block.knowledgeId ?: return@mapNotNull block
            val target = live[id] ?: knowledgeRedirects[id]?.let(live::get) ?: return@mapNotNull null
            if (id !in live && target.id in directIds || !seen.add(target.id)) null else target.toBlock(block.id)
        })
    }

    fun deleteKnowledge(id: String) = removeKnowledge(id, null)
    fun mergeKnowledge(sourceId: String, targetId: String) = removeKnowledge(sourceId, targetId)
    private fun removeKnowledge(id: String, targetId: String?) {
        val source = knowledge.firstOrNull { it.id == id } ?: error("知识已不存在")
        val target = targetId?.let { selected -> knowledge.firstOrNull { it.id == selected } ?: error("保留的知识已不存在") }
        require(target == null || target.id != id && target.libraryId == source.libraryId) { "请选择同一知识库中的其他知识" }
        if (target != null) { mergeKnowledgeBatch(mapOf(id to target.id), mapOf(id to source.revision, target.id to target.revision)); return }
        executeDelete(DeleteTarget.Knowledge(id))
    }

    fun updateAiPreferences(value: AiPreferences) {
        check(prefs.edit().putString("ai_preferences", value.json().toString()).commit()); aiPreferences = value
    }
    private fun persistLearning() {
        check(prefs.edit().putString("knowledge_chapters", KnowledgeLearningCodec.chapters(knowledgeChapters))
            .putString("knowledge_sections", KnowledgeLearningCodec.sections(knowledgeSections))
            .putString("knowledge_favorites", KnowledgeLearningCodec.favorites(knowledgeFavorites)).commit()) { "知识数据保存失败" }
    }
    fun isKnowledgeFavorite(id: String) = knowledgeFavorites.any { it.knowledgeId == id }
    fun toggleKnowledgeFavorite(id: String) {
        require(knowledge.any { it.id == id }) { "知识点已不存在" }
        val next = if (isKnowledgeFavorite(id)) knowledgeFavorites.filterNot { it.knowledgeId == id } else knowledgeFavorites.toList() + KnowledgeFavorite(id)
        check(prefs.edit().putString("knowledge_favorites", KnowledgeLearningCodec.favorites(next)).commit()) { "收藏保存失败" }
        knowledgeFavorites.clear(); knowledgeFavorites.addAll(next)
    }
    fun knowledgeSubject(id: String): String? = knowledge.firstOrNull { it.id == id }?.libraryId?.let { lib -> knowledgeLibraries.firstOrNull { it.id == lib }?.subjectId }
    fun createSubjectChapter(subjectId: String, number: String, title: String): SubjectChapter {
        require(basicSubjects.any { it.id == subjectId }) { "请选择基础科目" }
        val chapter = SubjectChapter(basicSubjectId = subjectId, number = number.trim(), title = title.trim(),
            order = (subjectChapters.filter { it.basicSubjectId == subjectId }.maxOfOrNull { it.order } ?: -1) + 1)
        commitCatalog(chapters = subjectChapters.toList() + chapter)
        return chapter
    }
    fun createChapter(libraryId: String, number: String, title: String): SubjectChapter =
        createSubjectChapter(knowledgeLibraries.firstOrNull { it.id == libraryId }?.subjectId ?: error("基础科目不存在"), number, title)
    fun createChapter(libraryId: String, name: String): SubjectChapter =
        createChapter(libraryId, ((subjectChapters.filter { it.libraryId == libraryId }.maxOfOrNull { it.order } ?: -1) + 1).toString(), name)
    fun updateChapter(chapter: SubjectChapter) {
        require(subjectChapters.any { it.id == chapter.id && it.basicSubjectId == chapter.basicSubjectId }) { "章节不存在或科目不能更改" }
        commitCatalog(chapters = subjectChapters.map { if (it.id == chapter.id) chapter.copy(number = chapter.number.trim(), title = chapter.title.trim()) else it })
    }
    fun updateSubjectChapter(chapter: SubjectChapter) = updateChapter(chapter)
    fun reorderChapters(libraryId: String, ids: List<String>) {
        require(knowledgeLibraries.any { it.id == libraryId }) { "科目已不存在" }
        exactOrder(ids, subjectChapters.filter { it.libraryId == libraryId }.map { it.id })
        val positions = ids.withIndex().associate { it.value to it.index }
        commitCatalog(chapters = subjectChapters.map { c -> positions[c.id]?.let { c.copy(order = it) } ?: c })
    }
    fun moveChapter(id: String, parentId: String?, index: Int) {
        require(parentId == null) { "章节只归属基础科目" }
        val old = subjectChapters.first { it.id == id }
        val ids = subjectChapters.filter { it.libraryId == old.libraryId && it.id != id }.sortedBy { it.order }.map { it.id }.toMutableList()
        ids.add(index.coerceIn(0, ids.size), id); reorderChapters(old.libraryId, ids)
    }
    fun deleteChapter(id: String) {
        if (subjectChapters.none { it.id == id }) return
        executeDelete(DeleteTarget.Chapter(id))
    }
    fun createSection(chapterId: String, number: String, title: String): SubjectSection {
        val chapter = subjectChapters.firstOrNull { it.id == chapterId } ?: error("章节已不存在")
        val section = SubjectSection(basicSubjectId = chapter.basicSubjectId, chapterId = chapterId, number = number.trim(), title = title.trim(),
            order = (knowledgeSections.filter { it.chapterId == chapterId }.maxOfOrNull { it.order } ?: -1) + 1)
        val example = ExampleBanks.bankFor(section)
        commitCatalog(sections = knowledgeSections.toList() + section, nextBanks = banks.toList() + example)
        return section
    }
    fun updateSection(section: SubjectSection) {
        require(knowledgeSections.any { it.id == section.id && it.basicSubjectId == section.basicSubjectId && it.chapterId == section.chapterId }) { "小节不存在，移动小节请使用移动操作" }
        commitCatalog(sections = knowledgeSections.map { if (it.id == section.id) section.copy(number = section.number.trim(), title = section.title.trim()) else it })
    }
    fun reorderSections(chapterId: String, ids: List<String>) {
        require(subjectChapters.any { it.id == chapterId }) { "章节已不存在" }
        exactOrder(ids, knowledgeSections.filter { it.chapterId == chapterId }.map { it.id })
        val positions = ids.withIndex().associate { it.value to it.index }
        commitCatalog(sections = knowledgeSections.map { c -> positions[c.id]?.let { c.copy(order = it) } ?: c })
    }
    fun moveSection(id: String, targetChapterId: String, targetIndex: Int = Int.MAX_VALUE) {
        val old = knowledgeSections.firstOrNull { it.id == id } ?: error("小节已不存在")
        val target = subjectChapters.firstOrNull { it.id == targetChapterId } ?: error("目标章节已不存在")
        require(target.basicSubjectId == old.basicSubjectId) { "小节只能在同一基础科目内移动" }
        val peers = knowledgeSections.filter { it.id != id && it.chapterId == targetChapterId }.sortedBy { it.order }.toMutableList()
        peers.add(targetIndex.coerceIn(0, peers.size), old.copy(chapterId = targetChapterId))
        val moved = peers.mapIndexed { index, section -> section.copy(order = index) }
        val next = knowledgeSections.filter { it.id != id && it.chapterId != targetChapterId }.groupBy { it.chapterId }.values.flatMap { group -> group.sortedBy { it.order }.mapIndexed { index, section -> section.copy(order = index) } } + moved
        commitCatalog(sections = next, nextBanks = banks.map { if (it.sectionId == id) it.copy(chapterId = targetChapterId) else it })
    }
    fun deleteSection(id: String) {
        if (knowledgeSections.none { it.id == id }) return
        executeDelete(DeleteTarget.Section(id))
    }
    private fun exactOrder(ids: List<String>, peers: List<String>) {
        require(ids.size == peers.size && ids.toSet().size == ids.size && ids.toSet() == peers.toSet()) { "内容已变更，请重新打开排序" }
    }
    private fun commitCatalog(chapters: List<SubjectChapter> = subjectChapters.toList(), sections: List<SubjectSection> = knowledgeSections.toList(), nextBanks: List<QuizBank> = banks.toList()) {
        SubjectCatalog.validate(basicSubjects, compositeSubjects, chapters, nextBanks, knowledge, notes.values.toList(), sections)
        check(prefs.edit().putString("knowledge_chapters", KnowledgeLearningCodec.chapters(chapters))
            .putString("knowledge_sections", KnowledgeLearningCodec.sections(sections)).putString(KEY_BANKS, QuestionJsonCodec.banksToJson(nextBanks)).commit()) { "目录保存失败，请重试" }
        subjectChapters.clear(); subjectChapters.addAll(chapters)
        knowledgeSections.clear(); knowledgeSections.addAll(sections)
        banks.clear(); banks.addAll(nextBanks)
    }
    fun reorderKnowledge(sectionId: String, ids: List<String>) {
        require(knowledgeSections.any { it.id == sectionId }) { "小节已不存在" }
        exactOrder(ids, knowledge.filter { it.sectionId == sectionId }.map { it.id })
        val positions = ids.withIndex().associate { it.value to it.index }
        val next = knowledge.map { e -> positions[e.id]?.let { e.copy(order = it) } ?: e }
        KnowledgeLearningCodec.validate(subjectChapters, next, knowledgeLibraries, knowledgeFavorites, knowledgeSections)
        check(prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(next)).commit()) { "顺序保存失败，请重试" }
        knowledge.clear(); knowledge.addAll(next)
    }
    fun placeKnowledge(id: String, sectionId: String?, index: Int = Int.MAX_VALUE) {
        val old = knowledge.first { it.id == id }
        require(knowledgeSections.any { it.id == sectionId && it.libraryId == old.libraryId }) { "请选择同一基础科目的有效小节" }
        val peers = knowledge.filter { it.sectionId == sectionId && it.id != id }.sortedBy { it.order }.toMutableList()
        peers.add(index.coerceIn(0, peers.size), old.copy(sectionId = sectionId))
        val positions = peers.mapIndexed { i, e -> e.id to e.copy(order = i) }.toMap()
        val next = knowledge.map { positions[it.id] ?: it }.groupBy { it.sectionId }.values.flatMap { group -> group.sortedBy { it.order }.mapIndexed { i, e -> e.copy(order = i) } }
        KnowledgeLearningCodec.validate(subjectChapters, next, knowledgeLibraries, knowledgeFavorites, knowledgeSections)
        check(prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(next)).commit()) { "位置保存失败，请重试" }
        knowledge.clear(); knowledge.addAll(next)
    }
    fun addOrigin(id: String, ref: QuestionRef) {
        val old = knowledge.first { it.id == id }
        require(knowledgeReferences(id).any { it.bankId == ref.bankId && it.question.id == ref.question.id }) { "请选择当前关联题目" }
        saveKnowledge(old.copy(originKind = KnowledgeOriginKind.QUESTION, origins = (old.origins + KnowledgeOrigin(ref.bankId, ref.question.id, ref.bankName, ref.question.number)).distinctBy { it.bankId to it.questionId }))
    }
    fun startKnowledgeReview(ids: List<String>, random: Boolean, scope: String, endless: Boolean = false): Boolean {
        val live = ids.distinct().filter { id -> knowledge.any { it.id == id } }
        if (live.isEmpty()) return false
        persistKnowledgeReview(KnowledgeReview(ids = if (random && !endless) live.shuffled() else live,
            index = if (endless) live.indices.random() else 0, random = random, scope = scope, endless = endless)); return true
    }
    private fun persistKnowledgeReview(value: KnowledgeReview) {
        check(prefs.edit().putString("knowledge_review", KnowledgeLearningCodec.review(value)).commit()) { "复习进度保存失败" }
        knowledgeReview = value
    }
    /** Position and contribution commit together, so failed writes and repeated taps cannot duplicate credit. */
    private fun commitKnowledgeReview(next: KnowledgeReview, countCurrent: Boolean) {
        val current = requireNotNull(knowledgeReview)
        val id = current.ids[current.index]
        val eventId = if (current.endless) "knowledge-review:${current.id}:draw:${current.reviewedCount}"
            else "knowledge-review:${current.id}:$id"
        val event = StudyActivity(eventId, today().toString(), 1, "knowledge_review")
        val nextActivities = if (countCurrent && knowledge.any { it.id == id } && activities.none { it.id == eventId })
            activities.toList() + event else activities.toList()
        val progress = next.copy(reviewedCount = Math.addExact(current.reviewedCount, (nextActivities.size - activities.size).toLong()))
        check(prefs.edit().putString("knowledge_review", KnowledgeLearningCodec.review(progress))
            .putString("activities", activitiesToJson(nextActivities).toString()).commit()) { "复习进度保存失败，请重试" }
        knowledgeReview = progress; replaceActivities(nextActivities)
    }
    fun moveKnowledgeReview(index: Int) {
        knowledgeReview?.takeUnless { it.completed }?.let {
            val target = index.coerceIn(0, it.ids.lastIndex)
            commitKnowledgeReview(it.copy(index = target, linkedId = null), !it.endless && target > it.index)
        }
    }
    fun nextKnowledgeReview() {
        val review = knowledgeReview?.takeUnless { it.completed } ?: return
        if (!review.endless) {
            if (review.index == review.ids.lastIndex) completeKnowledgeReview() else moveKnowledgeReview(review.index + 1)
            return
        }
        val live = review.ids.indices.filter { at -> knowledge.any { it.id == review.ids[at] } }
        if (live.isEmpty()) { completeKnowledgeReview(); return }
        val choices = live.filter { it != review.index }.ifEmpty { live }
        commitKnowledgeReview(review.copy(index = choices.random(), linkedId = null), true)
    }
    fun setKnowledgeReviewMode(endless: Boolean) {
        knowledgeReview?.let { if (it.endless != endless) persistKnowledgeReview(it.copy(endless = endless)) }
    }
    fun completeKnowledgeReview() {
        knowledgeReview?.takeUnless { it.completed }?.let { commitKnowledgeReview(it.copy(completed = true, linkedId = null), true) }
    }
    fun clearReviewLinked() { knowledgeReview?.let { persistKnowledgeReview(it.copy(linkedId = null)) } }
    fun openReviewQuestion(bankId: String, questionId: String): String {
        val review = requireNotNull(knowledgeReview)
        val ref = requireNotNull(liveQuestion(bankId, questionId)); require(ref.question.isReady())
        val child = PracticeSession(listOf(ref), SessionSource.KNOWLEDGE)
        val next = review.copy(linkedId = child.activitySessionId)
        check(prefs.edit().putString("knowledge_review", KnowledgeLearningCodec.review(next))
            .putString("linked_practices", linkedJson(linkedPractices.toList() + child)).commit())
        linkedPractices.add(child); knowledgeReview = next; return child.activitySessionId
    }
    /** User-confirmed updates; workers never write canonical knowledge. */
    fun saveKnowledgePage(ref:QuestionRef,note:QuestionNote,blockId:String,sources:Set<String> = emptySet(),versions:Map<String,Int> = emptyMap()):KnowledgeEntry {
        requireKnowledgeOwner(ref,note)
        val block=note.blocks.first {it.id==blockId}
        val candidate=prepareKnowledgePage(ref,note,block)
        val id=candidate.id;val lib=candidate.libraryId
        val previous=knowledge.firstOrNull {it.id==id}
        val alreadyLinked = banks.none { b -> b.questions.any { it.id == note.questionId } } ||
            notes[note.questionId]?.blocks?.any { it.knowledgeId == id } == true
        if (sources.isEmpty() && previous != null && previous.baseline().matches(block) && alreadyLinked) return previous
        require(sources.all {it!=id && knowledge.any {e->e.id==it && e.libraryId==lib}}){"请选择同科目其他知识"}
        commitKnowledgeMutation(sources.associateWith {id},versions+listOfNotNull(previous?.let {it.id to it.revision}).toMap(),candidate,note,block.id)
        return knowledge.first {it.id==id}
    }
    private fun requireKnowledgeOwner(ref:QuestionRef,note:QuestionNote) {
        require(ref.question.id==note.questionId && (banks.any {b->b.questions.any {it.id==note.questionId}} || EditorDraftStore(context).read(ref.bankId,note.questionId)!=null)){"题目草稿已不存在，请重新打开录入页"}
    }

    /** Only new, incomplete pages may be discarded; edits to existing entries are never dropped. */
    fun isCompleteKnowledgePage(ref:QuestionRef,block:NoteBlock):Boolean {
        val bank=banks.firstOrNull {it.id==ref.bankId} ?: return false
        val lib=block.destinationLibraryId ?: defaultLibraryForBank(bank.id)
        val section=block.destinationSectionId ?: bank.sectionId
        return block.title.isNotBlank() && block.hasContent() && block.content().all {it.hasContent()} &&
            knowledgeLibraries.any {it.id==lib && it.subjectId in basicIdsForSubject(bank.subjectId)} &&
            knowledgeSections.any {it.id==section && it.libraryId==lib} &&
            block.content().none {it.kind==NoteBlockKind.MARKDOWN && com.yiqiu.subjectivequiz.ui.MathMarkdown.containsForbiddenImage(it.text)}
    }

    private fun prepareKnowledgePage(ref:QuestionRef,note:QuestionNote,block:NoteBlock):KnowledgeEntry {
        require(block.title.isNotBlank() && block.hasContent() && block.content().all {it.hasContent()}){"请填写名称及每个笔记块"}
        require(!block.syncConflict){"知识有冲突，请重新载入或另存为独立知识"}
        val bank=banks.first {it.id==ref.bankId};val previous=block.knowledgeId?.let {id->knowledge.firstOrNull {it.id==id} ?: throw KnowledgeConflict(id)}
        if(previous!=null && previous.revision!=block.knowledgeRevision)throw KnowledgeConflict(previous.id)
        val lib=previous?.libraryId ?: block.destinationLibraryId ?: defaultLibraryForBank(bank.id) ?: error("请选择科目")
        val section=previous?.sectionId ?: block.destinationSectionId ?: bank.sectionId
        require(section!=null && knowledgeSections.any {it.id==section && it.libraryId==lib}){"请选择知识所在小节"}
        require(knowledgeLibraries.first {it.id==lib}.subjectId in basicIdsForSubject(bank.subjectId)){"科目不匹配"}
        val id=previous?.id ?: draftKnowledgeId(note.questionId,block.id)
        var candidate=(previous ?: KnowledgeEntry(id=id,title=block.title,markdown=block.text,subjectId=knowledgeLibraries.first {it.id==lib}.subjectId,libraryId=lib,sectionId=section,order=(knowledge.filter {it.sectionId==section}.maxOfOrNull {it.order} ?: -1)+1,originKind=KnowledgeOriginKind.INDEPENDENT)).withContent(block.content()).copy(title=block.title.trim(),needsNaming=false,prerequisiteIds=block.prerequisiteIds.distinct(),revision=(previous?.revision?.plus(1) ?: 1))
        if(bank.questions.any {it.id==note.questionId})candidate=candidate.copy(originKind=KnowledgeOriginKind.QUESTION,origins=(candidate.origins+KnowledgeOrigin(bank.id,note.questionId,bank.name,ref.question.number)).distinctBy {it.bankId to it.questionId})
        return candidate
    }

    /** Publish the whole question's knowledge in one commit, without publishing the question itself. */
    fun saveKnowledgePages(ref:QuestionRef,note:QuestionNote,strictNewPages:Boolean=false):QuestionNote {
        if(strictNewPages)note.blocks.forEachIndexed {i,b->require(b.knowledgeId!=null || b.title.isBlank() && b.content().all {it.entirelyEmpty()} || isCompleteKnowledgePage(ref,b)){"第 ${i+1} 条知识的名称、位置或笔记内容未填写完整"}}
        requireKnowledgeOwner(ref,note)
        if(strictNewPages)note.blocks.forEach {b->
            require(b.content().none {it.kind==NoteBlockKind.MARKDOWN && com.yiqiu.subjectivequiz.ui.MathMarkdown.containsForbiddenImage(it.text)}) {"Markdown 不允许图片语法，请添加图片块"}
            require(b.content().flatMap {it.images}.all {File(it.localPath).isFile && (it.originalPath==null || File(it.originalPath).isFile)}) {"图片文件缺失，请重新选择"}
        }
        val retained=note.copy(blocks=note.blocks.filter {it.knowledgeId!=null || isCompleteKnowledgePage(ref,it)})
        val sectionOffsets=mutableMapOf<String?,Int>()
        val candidates=retained.blocks.filter {b->b.syncConflict || knowledge.firstOrNull {it.id==b.knowledgeId}?.baseline()?.matches(b)!=true}
            .associate {b->val e=prepareKnowledgePage(ref,retained,b);val offset=if(b.knowledgeId==null)sectionOffsets.getOrDefault(e.sectionId,0) else 0
                if(b.knowledgeId==null)sectionOffsets[e.sectionId]=offset+1
                b.id to e.copy(order=e.order+offset)}
        val revisions=candidates.values.mapNotNull {e->knowledge.firstOrNull {it.id==e.id}?.let {it.id to it.revision}}.toMap()
        commitKnowledgeMutation(emptyMap(),revisions,owner=retained,pageCandidates=candidates)
        return NoteDraftStore(context).read(note.questionId) ?: retained
    }

    fun mergeIntoKnowledgeDraft(id:String,sources:Set<String>,versions:Map<String,Int>) {
        val d=KnowledgeDraftStore(context).read(id) ?: error("草稿不存在");require(d.complete()){"请先补全当前知识"}
        val old=knowledge.firstOrNull {it.id==id};if(old!=null && d.baseRevision!=old.revision)throw KnowledgeConflict(id)
        val candidate=(old ?: KnowledgeEntry(id=id,title=d.title,markdown=d.text,libraryId=d.libraryId!!,subjectId=knowledgeLibraries.first {it.id==d.libraryId}.subjectId,sectionId=d.sectionId,originKind=KnowledgeOriginKind.INDEPENDENT)).withContent(d.contentBlocks.ifEmpty {listOf(KnowledgeContentBlock("legacy",d.kind,d.text,d.images))}).copy(title=d.title.trim(),needsNaming=false,prerequisiteIds=d.prerequisiteIds,revision=old?.revision?.plus(1) ?: 1)
        require(sources.all {source->source!=id && knowledge.any {it.id==source && it.libraryId==candidate.libraryId} && source !in KnowledgeDraftStore(context).stack()}){"不能合并当前编辑层级中的知识"}
        commitKnowledgeMutation(sources.associateWith {id},versions+listOfNotNull(old?.let {it.id to it.revision}).toMap(),candidate,draftId=id)
    }
    fun imageIsReferenced(path:String):Boolean {
        fun has(v:Any?):Boolean=when(v){is JSONObject->v.keys().asSequence().any {key->val x=v.opt(key);(key=="localPath" || key=="originalPath") && x==path || has(x)};is JSONArray->(0 until v.length()).any {has(v.opt(it))};else->false}
        return prefs.all.any {(key,value)->value is String && runCatching {if(value.startsWith("{"))has(JSONObject(value)) else if(value.startsWith("["))has(JSONArray(value)) else false}.getOrDefault(false)}
    }
    fun mergeKnowledgeBatch(mapping: Map<String,String>,revisions:Map<String,Int>)=commitKnowledgeMutation(mapping,revisions)

    private fun commitKnowledgeMutation(mapping:Map<String,String>,revisions:Map<String,Int>,candidate:KnowledgeEntry?=null,
        owner:QuestionNote?=null,blockId:String?=null,draftId:String?=null,pageCandidates:Map<String,KnowledgeEntry>?=null) {

        require((mapping.isNotEmpty() || candidate!=null || pageCandidates!=null) && mapping.keys.none { it in mapping.values }) { "合并目标不能同时被删除" }

        val submitted=listOfNotNull(candidate)+pageCandidates.orEmpty().values
        val involved = mapping.keys + mapping.values + submitted.map {it.id}

        require(involved.filter {id->knowledge.any {it.id==id}}.all { id -> knowledge.firstOrNull { it.id == id }?.revision == revisions[id] && revisions[id] != null }) { "知识已有修改，请重新分析" }

        val initial=knowledge.toList();val proposed=initial.filterNot {e->submitted.any {it.id==e.id}}+submitted
        val live = proposed.associateBy { it.id }

        require(mapping.all { (source, target) -> source != target && source in live && target in live && live[source]?.libraryId==live[target]?.libraryId }) { "合并知识不存在" }

        val drafts = prefs.all.filterKeys { it.startsWith("note_draft:") || it == "editor_drafts_v7" }.mapNotNull { (key, value) ->

            (value as? String)?.let { key to if (it.trimStart().startsWith("[")) JSONArray(it) else JSONObject(it) }

        }

        val entries = proposed.filterNot { it.id in mapping }.map { target ->

            val sources = mapping.filterValues { it == target.id }.keys.mapNotNull(live::get)

            if (sources.isEmpty()) target else target.copy(origins = (target.origins + sources.flatMap { it.origins }).distinctBy { it.bankId to it.questionId },

                originKind = if (target.origins.isNotEmpty() || sources.any { it.origins.isNotEmpty() }) KnowledgeOriginKind.QUESTION else target.originKind, revision = target.revision + 1,
                prerequisiteIds=(target.prerequisiteIds+sources.flatMap {it.prerequisiteIds}).distinct())

        }

        val linkedEntries = entries.map { e ->
            val prerequisites=e.prerequisiteIds.map { mapping[it] ?: it }.filterNot {it==e.id}.distinct()
            if(prerequisites==e.prerequisiteIds) e else e.copy(prerequisiteIds=prerequisites,revision=e.revision+if(e.id in mapping.values) 0 else 1,updatedAt=System.currentTimeMillis())
        }
        KnowledgeNames.validate(linkedEntries)
        KnowledgePrerequisites.validate(linkedEntries)
        val targets = linkedEntries.associateBy { it.id }

        fun swap(note: QuestionNote): QuestionNote {

            val originalTargets = note.blocks.mapNotNull { it.knowledgeId }.filter { it in mapping.values }.toSet()

            val seen = mutableSetOf<String>()

            return note.copy(blocks = note.blocks.mapNotNull { block ->

                val id = block.knowledgeId ?: return@mapNotNull block

                val destination = mapping[id] ?: id

                if (id in mapping && destination in originalTargets || !seen.add(destination)) null

                else if (id in involved) targets.getValue(destination).toBlock(block.id) else block

            })

        }

        val nextNotes = notes.mapValues { swap(it.value) }.toMutableMap()
        if(owner!=null && blockId!=null && candidate!=null && banks.any {b->b.questions.any {it.id==owner.questionId}}) {
            val base=nextNotes[owner.questionId] ?: QuestionNote(owner.questionId)
            val replacement = candidate.toBlock(blockId)
            var replaced = false
            val updatedBlocks = buildList {
                base.blocks.forEach { existingBlock ->
                    if (existingBlock.id == blockId || existingBlock.knowledgeId == candidate.id) {
                        if (!replaced) { add(replacement); replaced = true }
                    } else add(existingBlock)
                }
                if (!replaced) add(replacement)
            }
            nextNotes[owner.questionId]=base.copy(updatedAt=System.currentTimeMillis(),blocks=updatedBlocks)
        }

        if(owner!=null && pageCandidates!=null && banks.any {b->b.questions.any {it.id==owner.questionId}}) {
            val savedBlocks = owner.blocks.map {b->pageCandidates[b.id]?.toBlock(b.id) ?: b}.distinctBy {it.knowledgeId ?: it.id}
            if (savedBlocks.isEmpty()) nextNotes.remove(owner.questionId)
            else nextNotes[owner.questionId] = owner.copy(updatedAt=System.currentTimeMillis(), blocks=savedBlocks)
        }

        val redirects = knowledgeRedirects.mapValues {mapping[it.value] ?: it.value}.toMutableMap().apply {putAll(mapping)}
        fun rewriteNote(note:QuestionNote)=KnowledgeDraftSync.reconcile(note,linkedEntries,redirects).note
        fun rewrite(value:Any?):Any?=when(value){
            is JSONObject -> JSONObject(value.toString()).also {out->out.keys().asSequence().toList().forEach {key->
                val v=out.opt(key)
                if(key=="notes" && v is JSONArray) out.put(key,JSONArray(DraftNoteCodec.encode(rewriteNote(DraftNoteCodec.decode(v.toString()) ?: error("草稿无效")))))
                else out.put(key,rewrite(v))
            }}
            is JSONArray -> if(value.length()>0 && value.optJSONObject(0)?.has("questionId")==true) JSONArray().apply {
                for(i in 0 until value.length()){val n=DraftNoteCodec.decode(JSONArray().put(value.getJSONObject(i)).toString()) ?: error("草稿无效");put(JSONArray(DraftNoteCodec.encode(rewriteNote(n))).getJSONObject(0))}
            } else JSONArray().apply {for(i in 0 until value.length())put(rewrite(value.opt(i)))}
            else->value
        }

        val favorites = knowledgeFavorites.map { it.copy(knowledgeId = mapping[it.knowledgeId] ?: it.knowledgeId) }.distinctBy { it.knowledgeId }
        KnowledgeLearningCodec.validate(knowledgeChapters,linkedEntries,knowledgeLibraries,favorites,sections=knowledgeSections)



        val review = knowledgeReview?.let { old ->

            val current = old.ids.getOrNull(old.index)?.let { mapping[it] ?: it }

            val ids = old.ids.map { mapping[it] ?: it }.distinct(); old.copy(ids = ids, index = ids.indexOf(current).coerceAtLeast(0))

        }

        val knowledgePractice = knowledgePracticeSession?.let { old -> old.copy(selectedKnowledgeIds = old.selectedKnowledgeIds.map { mapping[it] ?: it }.toSet()) }

        val updatedPractice=practiceSession?.let {it.copy(selectedKnowledgeIds=it.selectedKnowledgeIds.map {id->mapping[id] ?: id}.toSet())}
        val updatedLinked=linkedPractices.map {it.copy(selectedKnowledgeIds=it.selectedKnowledgeIds.map {id->mapping[id] ?: id}.toSet())}
        val edit = prefs.edit().putString("knowledge_entries", KnowledgeCodec.encode(linkedEntries)).putString(KEY_NOTES, QuestionJsonCodec.notesToJson(nextNotes.values))

            .putString("knowledge_favorites", KnowledgeLearningCodec.favorites(favorites)).putString("knowledge_redirects", JSONObject(redirects.toMap()).toString())

        updatedPractice?.let {edit.putString(KEY_PRACTICE,practiceJson(it).toString())}
        edit.putString("linked_practices",linkedJson(updatedLinked))
        review?.let { edit.putString("knowledge_review", KnowledgeLearningCodec.review(it)) }

        knowledgePractice?.let { edit.putString(KEY_KNOWLEDGE_PRACTICE, practiceJson(it).toString()) }

        drafts.forEach { edit.putString(it.first, rewrite(it.second).toString()) }
        if(owner!=null && (pageCandidates!=null || blockId!=null && candidate!=null)){
            val rewritten=rewriteNote(owner.copy(blocks=owner.blocks.map {b->pageCandidates?.get(b.id)?.toBlock(b.id) ?: if(b.id==blockId && candidate!=null)candidate.toBlock(b.id) else b}))
            edit.putString("note_draft:${owner.questionId}",DraftNoteCodec.encode(rewritten))
            val raw=JSONObject(prefs.getString("editor_drafts_v7","{}").orEmpty())
            raw.keys().forEach {key->val frame=raw.getJSONObject(key);if(frame.getJSONObject("question").getString("id")==owner.questionId)frame.put("notes",JSONArray(DraftNoteCodec.encode(rewritten))) else raw.put(key,rewrite(frame))}
            edit.putString("editor_drafts_v7",raw.toString())
        }
        KnowledgeDraftStore(context).rewriteReferences(edit, linkedEntries.map { it.id }.toSet(), mapping)

        val kd=KnowledgeDraftStore(context);val originalDrafts=kd.all();val draftMap=originalDrafts.mapValues {(_,d)->d.copy(parentKnowledgeId=d.parentKnowledgeId?.let {if(it in originalDrafts)it else mapping[it] ?: it},prerequisiteIds=d.prerequisiteIds.map {mapping[it] ?: it}.distinct().filterNot {it==d.id})}.toMutableMap()
        if(draftId!=null && candidate!=null){
            val d=draftMap.getValue(draftId);draftMap[draftId]=d.copy(baseRevision=targets.getValue(candidate.id).revision,prerequisiteIds=targets.getValue(candidate.id).prerequisiteIds)
            d.parentKnowledgeId?.let {parent->val mother=draftMap.getValue(parent);draftMap[parent]=mother.copy(prerequisiteIds=(mother.prerequisiteIds+candidate.id).distinct())}
        }
        draftMap.values.forEach {d->if(d.prerequisiteIds.isNotEmpty()){val e=(targets[d.id] ?: KnowledgeEntry(id=d.id,title="草稿",markdown="",libraryId=d.libraryId.orEmpty())).copy(prerequisiteIds=d.prerequisiteIds);KnowledgePrerequisites.validate(linkedEntries.filterNot {it.id==d.id}+e)}}
        KnowledgeDraftStore.stage(edit,draftMap,kd.stack(),kd.read()?.id,activate=false)
        val nextActivities=withKnowledgeEntries(linkedEntries);edit.putString("activities",activitiesToJson(nextActivities).toString())
        val before=prefs.all.toMap()
        if(!edit.commit()) {val rollback=prefs.edit().clear();before.forEach {(k,v)->when(v){is String->rollback.putString(k,v);is Int->rollback.putInt(k,v);is Long->rollback.putLong(k,v);is Boolean->rollback.putBoolean(k,v);is Float->rollback.putFloat(k,v);is Set<*>->rollback.putStringSet(k,v.filterIsInstance<String>().toSet())}};rollback.commit();error("保存失败，输入已保留")}
        replaceActivities(nextActivities)

        knowledge.clear(); knowledge.addAll(linkedEntries); notes.clear(); notes.putAll(nextNotes); knowledgeFavorites.clear(); knowledgeFavorites.addAll(favorites)

        knowledgeRedirects.clear(); knowledgeRedirects.putAll(redirects); knowledgeReview = review; knowledgePracticeSession = knowledgePractice;practiceSession=updatedPractice;linkedPractices.clear();linkedPractices.addAll(updatedLinked)

    }

    fun currentQuestion(ref: QuestionRef): QuestionRef = banks.firstOrNull { it.id == ref.bankId }?.let { b ->
        b.questions.firstOrNull { it.id == ref.question.id }?.let { ref.copy(bankName = b.name, question = it) }
    } ?: ref
    fun noteFor(questionId: String): QuestionNote = (notes[questionId] ?: QuestionNote(questionId)).let { n -> n.copy(blocks = n.blocks.map { it.knowledgeId?.let(::resolveKnowledgeId)?.let { id -> knowledge.firstOrNull { e -> e.id == id }?.toBlock(it.id) } ?: it }) }
    /** Immutable persisted baseline for reconciling an open note draft with live knowledge titles. */
    fun storedNote(questionId: String): QuestionNote? = notes[questionId]
    fun hasNote(questionId: String): Boolean = notes[questionId]?.isBlank() == false
    fun updateNote(note: QuestionNote, libraryId: String? = null) {
        val bank = banks.firstOrNull { b -> b.questions.any { it.id == note.questionId } }
        val prepared = prepareNote(note, bank, libraryId, legacy = true)
        if (note.blocks.isEmpty()) notes.remove(note.questionId) else notes[note.questionId] = prepared.note.copy(updatedAt = System.currentTimeMillis())
        knowledge.clear(); knowledge.addAll(prepared.entries)
        persistAll()
    }

    /** The question and its draft note are committed together. Existing questions never create an entry event. */
    fun saveQuestionWithNote(bankId: String, question: Question, note: QuestionNote, requireTitles: Boolean = false, libraryId: String? = null) {
        saveQuestionWithNoteAndExamples(bankId, question, note, emptySet(), requireTitles, libraryId)
    }

    /** Atomically commits the question, its knowledge pages, and any staged section example copies. */
    fun saveQuestionWithNoteAndExamples(
        bankId: String,
        question: Question,
        note: QuestionNote,
        exampleBlockIds: Set<String>,
        requireTitles: Boolean = false,
        libraryId: String? = null
    ): QuestionSaveWithExamplesResult {
        val bi = banks.indexOfFirst { it.id == bankId }; require(bi >= 0) { "题库已不存在，请保存到其他题库" }
        val bank = banks[bi]; val qi = bank.questions.indexOfFirst { it.id == question.id }
        val prepared = prepareNote(note.copy(questionId = question.id), bank, libraryId, legacy = !requireTitles, number = question.number)
        val qs = bank.questions.toMutableList().apply { if (qi >= 0) set(qi, question) else add(question) }
        val nextBanks = banks.toMutableList().apply { set(bi, bank.copy(questions = qs)) }
        val now = System.currentTimeMillis()
        val nextNotes = notes.toMutableMap().apply { if (prepared.note.blocks.isEmpty()) remove(question.id) else put(question.id, prepared.note.copy(updatedAt = now)) }
        var createdExamples = 0
        var alreadyExampleCount = 0
        if (exampleBlockIds.isNotEmpty() && bank.kind == BankKind.REGULAR) {
            val handledKnowledge = mutableSetOf<String>()
            val targetEntries = prepared.note.blocks.mapNotNull { block ->
                if (block.id !in exampleBlockIds) return@mapNotNull null
                val resolved = block.knowledgeId?.let { KnowledgeDraftSync.resolveId(it, prepared.entries, knowledgeRedirects) } ?: return@mapNotNull null
                if (!handledKnowledge.add(resolved)) return@mapNotNull null
                prepared.entries.firstOrNull { it.id == resolved }
            }
            if (targetEntries.isNotEmpty()) {
                require(question.prompt.isValid()) { "请先完整填写题面" }
                require(question.answer.isValid()) { "请先完整填写参考答案" }
                val contentBlocks = question.prompt.editBlocks() + question.answer.editBlocks()
                require(contentBlocks.none { it.kind == NoteBlockKind.MARKDOWN && com.yiqiu.subjectivequiz.ui.MathMarkdown.containsForbiddenImage(it.text) }) { "Markdown 不允许图片语法，请添加图片块" }
                require(contentBlocks.flatMap { it.images }.all { File(it.localPath).isFile && it.originalPath?.let { path -> File(path).isFile } != false }) { "图片文件缺失，请重新选择图片" }
                targetEntries.forEach { entry ->
                    val sectionId = entry.sectionId ?: error("知识点缺少所属小节")
                    var exBankIndex = nextBanks.indexOfFirst { it.kind == BankKind.EXAMPLE && it.sectionId == sectionId }
                    if (exBankIndex < 0) {
                        val section = knowledgeSections.firstOrNull { it.id == sectionId } ?: error("小节已不存在")
                        val createdBank = ExampleBanks.bankFor(section)
                        require(nextBanks.none { it.id == createdBank.id }) { "例题题库标识冲突，请检查旧数据" }
                        nextBanks.add(createdBank)
                        exBankIndex = nextBanks.lastIndex
                    }
                    val exBank = nextBanks[exBankIndex]
                    val exists = exBank.questions.any { q ->
                        q.prompt.semanticEquals(question.prompt) && q.answer.semanticEquals(question.answer) &&
                            nextNotes[q.id]?.blocks?.any { b -> b.knowledgeId?.let { KnowledgeDraftSync.resolveId(it, prepared.entries, knowledgeRedirects) } == entry.id } == true
                    }
                    if (exists) {
                        alreadyExampleCount++
                    } else {
                        val nextNum = ((exBank.questions.mapNotNull { it.number.toIntOrNull() }.maxOrNull() ?: 0) + 1).toString()
                        val copyId = UUID.randomUUID().toString()
                        val copy = Question(id = copyId, number = nextNum, prompt = question.prompt, answer = question.answer)
                        nextBanks[exBankIndex] = exBank.copy(questions = exBank.questions + copy)
                        nextNotes[copyId] = QuestionNote(copyId, blocks = listOf(entry.toBlock()), updatedAt = now)
                        createdExamples++
                    }
                }
            }
        }
        SubjectCatalog.validate(basicSubjects, compositeSubjects, knowledgeChapters, nextBanks, prepared.entries, nextNotes.values.toList(), sections = knowledgeSections)
        val drafts = JSONObject(prefs.getString("editor_drafts_v7", "{}").orEmpty()).apply { remove("$bankId:${question.id}") }
        val nextActivities = withKnowledgeEntries(prepared.entries)
        check(prefs.edit().putString(KEY_BANKS, QuestionJsonCodec.banksToJson(nextBanks))
            .putString(KEY_NOTES, QuestionJsonCodec.notesToJson(nextNotes.values))
            .putString("editor_drafts_v7", drafts.toString())
            .putString("knowledge_entries", KnowledgeCodec.encode(prepared.entries))
            .putString("activities", activitiesToJson(nextActivities).toString()).commit()) { "题目保存失败" }
        banks.clear(); banks.addAll(nextBanks)
        knowledge.clear(); knowledge.addAll(prepared.entries)
        replaceActivities(nextActivities)
        notes.clear(); notes.putAll(nextNotes)
        refreshSnapshots(bankId, question)
        practiceSession?.let { session ->
            practiceSession = session.copy(questions = session.questions.map { ref ->
                if (ref.bankId == bankId && ref.question.id == question.id && question.id !in session.committed)
                    ref.copy(question = question, bankName = bank.name) else ref
            })
        }
        knowledgePracticeSession?.let { session -> knowledgePracticeSession = session.copy(questions = session.questions.map { ref ->
            if (ref.bankId == bankId && ref.question.id == question.id && question.id !in session.committed) ref.copy(question = question, bankName = bank.name) else ref
        }) }
        pruneKnowledgePractice()
        if (qi < 0) addActivity(StudyActivity("entry:${question.id}", today().toString(), 1, "entry"))
        persistAll()
        return QuestionSaveWithExamplesResult(createdExamples, alreadyExampleCount)
    }

    fun saveQuestion(bankId: String, question: Question) {
        saveQuestionWithNote(bankId, question, noteFor(question.id))
    }
    fun deleteQuestion(bankId: String, questionId: String) {
        if (banks.none { it.id == bankId && it.questions.any { q -> q.id == questionId } }) return
        executeDelete(DeleteTarget.Question(bankId, questionId))
    }
    fun nextNumber(bankId: String): String = ((banks.firstOrNull { it.id == bankId }?.questions?.mapNotNull { it.number.toIntOrNull() }?.maxOrNull() ?: 0) + 1).toString()

    fun toggleFavorite(ref: QuestionRef) = practiceManager.toggleFavorite(ref)
    fun removeFavorite(ref: QuestionRef) = practiceManager.removeFavorite(ref)
    fun removeWrongEntry(ref: QuestionRef) = practiceManager.removeWrongEntry(ref)
    fun isFavorite(ref: QuestionRef) = practiceManager.isFavorite(ref)

    fun startPractice(
        bankIds: Set<String>,
        count: Int,
        random: Boolean,
        source: SessionSource = SessionSource.PRACTICE,
        subjectFilter: String? = null,
        perSection: Boolean = false
    ): Boolean = practiceManager.startPractice(bankIds, count, random, source, subjectFilter, perSection)

    fun liveQuestion(bankId: String, questionId: String): QuestionRef? = practiceManager.liveQuestion(bankId, questionId)
    fun knowledgeQuestions(ids: Set<String>, matchAll: Boolean = false): List<QuestionRef> = practiceManager.knowledgeQuestions(ids, matchAll)
    fun knowledgePracticePool(ids: Set<String>, matchAll: Boolean = false) = practiceManager.knowledgeQuestions(ids, matchAll)
    fun startKnowledgePractice(ids: Set<String>, matchAll: Boolean = false, count: Int = 20, random: Boolean = true): Boolean =
        practiceManager.startKnowledgePractice(ids, matchAll, count, random)
    private fun pruneKnowledgePractice() = practiceManager.pruneKnowledgePractice()
    fun practiceFor(sessionId: String? = null): PracticeSession? = practiceManager.practiceFor(sessionId)
    fun openLinkedPractice(bankId: String, questionId: String, parentSessionId: String? = null): String =
        practiceManager.openLinkedPractice(bankId, questionId, parentSessionId)
    fun linkedChildFor(parent: String) = practiceManager.linkedChildFor(parent)
    fun revealPractice(sessionId: String? = null) = practiceManager.revealPractice(sessionId)
    fun gradePractice(correct: Boolean, sessionId: String? = null) = practiceManager.gradePractice(correct, sessionId)
    fun movePractice(target: Int, sessionId: String? = null): Boolean = practiceManager.movePractice(target, sessionId)
    fun closePractice(sessionId: String? = null): Boolean = practiceManager.closePractice(sessionId)

    private fun addActivity(activity: StudyActivity) = practiceManager.addActivity(activity)
    private fun withKnowledgeEntries(entries: List<KnowledgeEntry>): List<StudyActivity> = practiceManager.withKnowledgeEntries(entries)
    private fun replaceActivities(next: List<StudyActivity>) = practiceManager.replaceActivities(next)
    private fun reconcileActiveReviewActivities() = practiceManager.reconcileActiveReviewActivities()
    fun dailyActivityCounts(): Map<java.time.LocalDate, Int> = practiceManager.dailyActivityCounts()
    fun dailyActivityBreakdown(): Map<java.time.LocalDate, StudyDayStats> = practiceManager.dailyActivityBreakdown()
    /** Camera output lives only in cache/camera; scanned images are in filesDir and are not touched here. */
    fun clearTemporaryImageCache(): Int = practiceManager.clearTemporaryImageCache()

    fun exportBackup(output: OutputStream) = backupManager.exportBackup(output)
    fun importBackup(uri: Uri) = backupManager.importBackup(uri)
    fun importBackup(input: InputStream) = backupManager.importBackup(input)

    private fun refreshSnapshots(bankId: String, q: Question) {
        val b = banks.firstOrNull { it.id == bankId } ?: return
        favorites.indices.filter { favorites[it].bankId == bankId && favorites[it].question.id == q.id }.forEach { favorites[it] = favorites[it].copy(bankName = b.name, question = q) }
        wrongBook.indices.filter { wrongBook[it].bankId == bankId && wrongBook[it].question.id == q.id }.forEach { wrongBook[it] = wrongBook[it].copy(bankName = b.name, question = q) }
    }

    internal fun persistAll(extra: ((android.content.SharedPreferences.Editor) -> Unit)? = null) {
        SubjectCatalog.validate(basicSubjects, compositeSubjects, knowledgeChapters, banks, knowledge, notes.values.toList(), sections = knowledgeSections)
        val edit = prefs.edit().putInt(KEY_SCHEMA, SCHEMA_VERSION)
            .putString("basic_subjects", SubjectCatalog.basics(basicSubjects)).putString("composite_subjects", SubjectCatalog.composites(compositeSubjects))
            .putString(KEY_BANKS, QuestionJsonCodec.banksToJson(banks)).putString(KEY_NOTES, QuestionJsonCodec.notesToJson(notes.values))
            .putString("knowledge_entries", KnowledgeCodec.encode(knowledge)).putString("knowledge_chapters", KnowledgeLearningCodec.chapters(knowledgeChapters))
            .putString("knowledge_sections", KnowledgeLearningCodec.sections(knowledgeSections))
            .putString("knowledge_favorites", KnowledgeLearningCodec.favorites(knowledgeFavorites)).putString("knowledge_redirects", JSONObject(knowledgeRedirects.toMap()).toString())
            .putString("ai_preferences", aiPreferences.json().toString()).putString(KEY_ACTIVE_BANK, activeBankId)
            .putString(KEY_FAVORITES, favoritesToJson(favorites).toString()).putString(KEY_WRONG, wrongToJson(wrongBook).toString())
            .putString("activities", activitiesToJson(activities).toString())
        extra?.invoke(edit)
        check(edit.commit()) { "数据保存失败" }
        persistPractice(); persistPractice(KNOWLEDGE_PRACTICE_SESSION_ID); persistLinked()
        scheduleSearchIndexRefresh()
    }

    internal fun persistLinked() { prefs.edit().putString("linked_practices", linkedJson(linkedPractices)).apply() }
    internal fun persistPractice(sessionId: String? = null) {
        if (sessionId == KNOWLEDGE_PRACTICE_SESSION_ID) {
            val s = knowledgePracticeSession
            prefs.edit().apply { if (s == null || s.completed) remove(KEY_KNOWLEDGE_PRACTICE) else putString(KEY_KNOWLEDGE_PRACTICE, practiceJson(s).toString()) }.apply(); return
        }
        if (sessionId != null) { persistLinked(); return }
        val s = practiceSession
        prefs.edit().apply { if (s == null || s.completed) remove(KEY_PRACTICE) else putString(KEY_PRACTICE, practiceJson(s).toString()) }.apply()
    }

    companion object {
        internal const val KEY_PRACTICE = "practice_session"
        internal const val KEY_KNOWLEDGE_PRACTICE = "knowledge_practice_session"
        internal const val PREFS = StorageNames.PREFS
        internal const val SCHEMA_VERSION = 13
        internal const val KEY_SCHEMA = "schema_version"
        internal const val KEY_BANKS = "banks"
        internal const val KEY_NOTES = "question_notes"
        internal const val KEY_ACTIVE_BANK = "active_bank_id"
        internal const val KEY_FAVORITES = "favorite_questions"
        internal const val KEY_WRONG = "wrong_book"
        internal const val KEY_PROFILE_NAME = "profile_name"
        internal const val KEY_PROFILE_AVATAR = "profile_avatar"
        internal const val KEY_PROFILE_BACKGROUND = "profile_background"
        internal const val KEY_THEME_SEED = "theme_seed_color"
        internal const val KEY_EYE_COMFORT = "eye_comfort"
        internal const val KEY_UPDATE_PREFS = "update_preferences"
    }
}

