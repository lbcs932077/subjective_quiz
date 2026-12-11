package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.favoritesToJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.linkedJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.practiceJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.wrongToJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic cascade delete engine: computes exact impact preview, validates catalog & learning
 * invariants prior to commit, updates SQLite + draft preferences atomically, and garbage-collects
 * orphaned images after commit succeeds.
 */
internal class QuizCascadeDeleteEngine(private val repo: QuizRepository) {

    private data class CascadeDeletePlan(
        val impact: DeleteImpact,
        val isContainerDelete: Boolean,
        val nextBasics: List<BasicSubject>,
        val nextComposites: List<CompositeSubject>,
        val nextChapters: List<SubjectChapter>,
        val nextSections: List<SubjectSection>,
        val nextBanks: List<QuizBank>,
        val nextNotes: Map<String, QuestionNote>,
        val nextEntries: List<KnowledgeEntry>,
        val nextRedirects: Map<String, String>,
        val nextKnowledgeFavorites: List<KnowledgeFavorite>,
        val nextFavorites: List<FavoriteQuestionEntry>,
        val nextWrong: List<WrongQuestionEntry>,
        val nextActiveBankId: String?,
        val nextPractice: PracticeSession?,
        val nextKnowledgePractice: PracticeSession?,
        val nextLinkedPractices: List<PracticeSession>,
        val nextLinkedParents: Map<String, String>,
        val nextReview: KnowledgeReview?,
        val deletedBankIds: Set<String>,
        val deletedQuestionIds: Set<String>,
        val deletedLibraryIds: Set<String>,
        val deletedSectionIds: Set<String>,
        val nextEditorDraftsJson: String,
        val clearActiveEditorV7: Boolean,
        val removeActiveEditorV1: Boolean,
        val updatedActiveEditorV1: String?,
        val removedNoteDraftKeys: Set<String>,
        val updatedNoteDrafts: Map<String, String>,
        val removedQuestionUiKeys: Set<String>,
        val clearActiveNoteV7: Boolean,
        val clearActiveLearningEditorType: String?,
        val knowledgeDraftPlan: KnowledgeDraftStore.CascadeDraftResult?,
        val candidateImagePaths: Set<String>
    )

    fun previewDelete(target: DeleteTarget): DeleteImpact? = buildDeletePlan(target)?.impact

    fun executeDelete(target: DeleteTarget): DeleteImpact? {
        val plan = buildDeletePlan(target) ?: return null
        SubjectCatalog.validate(plan.nextBasics, plan.nextComposites, plan.nextChapters, plan.nextBanks, plan.nextEntries, plan.nextNotes.values.toList(), sections = plan.nextSections)
        KnowledgeLearningCodec.validate(plan.nextChapters, plan.nextEntries, SubjectCatalog.libraries(plan.nextBasics), plan.nextKnowledgeFavorites, sections = plan.nextSections)

        val edit = repo.storage.edit().putInt(QuizRepository.KEY_SCHEMA, QuizRepository.SCHEMA_VERSION)
            .putString("basic_subjects", SubjectCatalog.basics(plan.nextBasics))
            .putString("composite_subjects", SubjectCatalog.composites(plan.nextComposites))
            .putString("knowledge_chapters", KnowledgeLearningCodec.chapters(plan.nextChapters))
            .putString("knowledge_sections", KnowledgeLearningCodec.sections(plan.nextSections))
            .putString(QuizRepository.KEY_BANKS, QuestionJsonCodec.banksToJson(plan.nextBanks))
            .putString(QuizRepository.KEY_NOTES, QuestionJsonCodec.notesToJson(plan.nextNotes.values))
            .putString("knowledge_entries", KnowledgeCodec.encode(plan.nextEntries))
            .putString("knowledge_redirects", JSONObject(plan.nextRedirects.toMap()).toString())
            .putString("knowledge_favorites", KnowledgeLearningCodec.favorites(plan.nextKnowledgeFavorites))
            .putString(QuizRepository.KEY_FAVORITES, favoritesToJson(plan.nextFavorites).toString())
            .putString(QuizRepository.KEY_WRONG, wrongToJson(plan.nextWrong).toString())
            .putString(QuizRepository.KEY_ACTIVE_BANK, plan.nextActiveBankId)
            .putString("linked_practices", linkedJson(plan.nextLinkedPractices))
            .putString("linked_practice_parents", JSONObject(plan.nextLinkedParents.toMap()).toString())
            .putString("editor_drafts_v7", plan.nextEditorDraftsJson)

        if (plan.nextPractice == null || plan.nextPractice.completed) edit.remove(QuizRepository.KEY_PRACTICE)
        else edit.putString(QuizRepository.KEY_PRACTICE, practiceJson(plan.nextPractice).toString())
        if (plan.nextKnowledgePractice == null || plan.nextKnowledgePractice.completed) edit.remove(QuizRepository.KEY_KNOWLEDGE_PRACTICE)
        else edit.putString(QuizRepository.KEY_KNOWLEDGE_PRACTICE, practiceJson(plan.nextKnowledgePractice).toString())
        if (plan.nextReview == null) edit.remove("knowledge_review")
        else edit.putString("knowledge_review", KnowledgeLearningCodec.review(plan.nextReview))

        if (plan.clearActiveEditorV7) edit.remove("active_editor_v7")
        if (plan.removeActiveEditorV1) edit.remove("active_editor_draft_v1")
        else plan.updatedActiveEditorV1?.let { edit.putString("active_editor_draft_v1", it) }
        plan.removedNoteDraftKeys.forEach { edit.remove(it) }
        plan.updatedNoteDrafts.forEach { (k, v) -> edit.putString(k, v) }
        plan.removedQuestionUiKeys.forEach { edit.remove(it) }
        if (plan.clearActiveNoteV7) edit.remove("active_note_v7")
        if (plan.clearActiveLearningEditorType != null) edit.putString("active_learning_editor", "NONE")

        if (plan.knowledgeDraftPlan != null) {
            KnowledgeDraftStore(repo.appContext).applyCascadePrune(edit, plan.knowledgeDraftPlan)
        } else if (target is DeleteTarget.Knowledge) {
            KnowledgeDraftStore(repo.appContext).rewriteReferences(edit, plan.nextEntries.map { it.id }.toSet())
        }

        check(edit.commit()) { "删除保存失败，请重试" }

        repo.basicSubjects.clear(); repo.basicSubjects.addAll(plan.nextBasics)
        repo.compositeSubjects.clear(); repo.compositeSubjects.addAll(plan.nextComposites)
        repo.rebuildSubjects()
        repo.subjectChapters.clear(); repo.subjectChapters.addAll(plan.nextChapters)
        repo.knowledgeSections.clear(); repo.knowledgeSections.addAll(plan.nextSections)
        repo.banks.clear(); repo.banks.addAll(plan.nextBanks)
        repo.notesMap.clear(); repo.notesMap.putAll(plan.nextNotes)
        repo.knowledge.clear(); repo.knowledge.addAll(plan.nextEntries)
        repo.knowledgeRedirectsMap.clear(); repo.knowledgeRedirectsMap.putAll(plan.nextRedirects)
        repo.knowledgeFavorites.clear(); repo.knowledgeFavorites.addAll(plan.nextKnowledgeFavorites)
        repo.favorites.clear(); repo.favorites.addAll(plan.nextFavorites)
        repo.wrongBook.clear(); repo.wrongBook.addAll(plan.nextWrong)
        repo.updateSessionsAfterDelete(
            activeBankId = plan.nextActiveBankId,
            practice = plan.nextPractice,
            knowledgePractice = plan.nextKnowledgePractice,
            linkedPractices = plan.nextLinkedPractices,
            linkedParents = plan.nextLinkedParents,
            review = plan.nextReview
        )
        repo.scheduleSearchIndexRefresh()

        if (plan.candidateImagePaths.isNotEmpty()) cleanupUnreferencedImages(plan.candidateImagePaths)
        return plan.impact
    }

    private fun collectImagePathsFromQuestion(q: Question, out: MutableSet<String>) {
        (q.prompt.editBlocks() + q.answer.editBlocks()).forEach { block ->
            block.images.forEach { img -> out += img.localPath; img.originalPath?.let(out::add) }
        }
    }

    private fun collectImagePathsFromKnowledge(entry: KnowledgeEntry, out: MutableSet<String>) {
        entry.images.forEach { img -> out += img.localPath; img.originalPath?.let(out::add) }
        entry.contentBlocks.forEach { b -> b.images.forEach { img -> out += img.localPath; img.originalPath?.let(out::add) } }
    }

    private fun collectImagePathsFromNote(note: QuestionNote, out: MutableSet<String>) {
        note.blocks.forEach { b ->
            b.images.forEach { img -> out += img.localPath; img.originalPath?.let(out::add) }
            b.contentBlocks.forEach { cb -> cb.images.forEach { img -> out += img.localPath; img.originalPath?.let(out::add) } }
        }
    }

    private fun collectJsonImagePaths(value: Any?, out: MutableSet<String>) {
        when (value) {
            is JSONObject -> value.keys().forEach { key ->
                val item = value.opt(key)
                if (key in setOf("localPath", "originalPath", "backgroundImage", "image") && item is String && item.isNotBlank()) {
                    out += item
                } else if (key == "createdPaths" && item is JSONArray) {
                    for (i in 0 until item.length()) item.optString(i).takeIf { it.isNotBlank() }?.let(out::add)
                } else collectJsonImagePaths(item, out)
            }
            is JSONArray -> for (i in 0 until value.length()) collectJsonImagePaths(value.opt(i), out)
        }
    }

    internal fun sanitizeSurvivingDraftNote(
        note: QuestionNote,
        owner: QuizBank,
        allowedSubjects: Set<String>,
        allowedEntries: List<KnowledgeEntry>,
        redirects: Map<String, String>,
        nextLibraries: List<KnowledgeLibrary>,
        nextSections: List<SubjectSection>
    ): QuestionNote {
        val beforeById = repo.knowledge.associateBy { it.id }
        val based = note.copy(blocks = note.blocks.map { block ->
            val old = beforeById[block.knowledgeId]
            if (block.syncBaseline == null && old?.revision == block.knowledgeRevision) block.copy(syncBaseline = old.baseline()) else block
        })
        val reconciled = KnowledgeDraftSync.reconcile(based, allowedEntries, redirects).note
        return reconciled.copy(blocks = reconciled.blocks.map { block ->
            val libOk = block.destinationLibraryId != null &&
                nextLibraries.firstOrNull { it.id == block.destinationLibraryId }?.subjectId in allowedSubjects
            val secOk = libOk && block.destinationSectionId != null &&
                nextSections.any {
                    it.id == block.destinationSectionId && it.libraryId == block.destinationLibraryId &&
                        (block.knowledgeId != null || owner.chapterId == null || it.chapterId == owner.chapterId)
                }
            block.copy(
                destinationLibraryId = if (libOk) block.destinationLibraryId else null,
                destinationSectionId = if (secOk) block.destinationSectionId else null,
                prerequisiteIds = if (block.knowledgeId == null && !libOk) emptyList() else block.prerequisiteIds
            )
        })
    }

    private fun pruneSessionFor(session: PracticeSession?, nextBanks: List<QuizBank>, nextEntries: List<KnowledgeEntry>): PracticeSession? {
        if (session == null) return null
        val currentId = session.questions.getOrNull(session.index)?.question?.id
        val entryIds = nextEntries.map { it.id }.toSet()
        val remaining = session.questions.filter { ref ->
            ref.question.id in session.committed ||
                nextBanks.any { b -> b.id == ref.bankId && b.questions.any { q -> q.id == ref.question.id && q.isReady() } }
        }
        if (remaining.isEmpty()) return null
        val ids = remaining.map { it.question.id }.toSet()
        return session.copy(
            questions = remaining,
            index = remaining.indexOfFirst { it.question.id == currentId }.takeIf { it >= 0 } ?: session.index.coerceIn(remaining.indices),
            revealedIds = session.revealedIds.intersect(ids),
            gradeDrafts = session.gradeDrafts.filterKeys { it in ids },
            selectedKnowledgeIds = session.selectedKnowledgeIds.filter { it in entryIds }.toSet()
        )
    }

    private fun buildDeletePlan(target: DeleteTarget): CascadeDeletePlan? {
        val deletedBasicIds = linkedSetOf<String>()
        val deletedCompositeIds = linkedSetOf<String>()
        val trimmedComposites = linkedMapOf<String, CompositeSubject>()
        val deletedChapterIds = linkedSetOf<String>()
        val deletedSectionIds = linkedSetOf<String>()
        val deletedBankIds = linkedSetOf<String>()
        val deletedQuestionPairs = linkedSetOf<Pair<String, String>>()
        val deletedKnowledgeIds = linkedSetOf<String>()
        var targetTitle = ""
        var targetKindLabel = ""
        var isCompositeTarget = false

        when (target) {
            is DeleteTarget.Subject -> {
                val basic = repo.basicSubjects.firstOrNull { it.id == target.id }
                val comp = repo.compositeSubjects.firstOrNull { it.id == target.id }
                if (basic == null && comp == null) return null
                if (basic != null) {
                    targetTitle = basic.name
                    targetKindLabel = "基础科目"
                    deletedBasicIds += basic.id
                    repo.compositeSubjects.filter { basic.id in it.basicSubjectIds }.forEach { c ->
                        val rest = c.basicSubjectIds.filterNot { it == basic.id }
                        if (rest.isEmpty()) deletedCompositeIds += c.id
                        else trimmedComposites[c.id] = c.copy(basicSubjectIds = rest)
                    }
                    repo.subjectChapters.filter { it.basicSubjectId == basic.id }.forEach { deletedChapterIds += it.id }
                    repo.knowledgeSections.filter { it.basicSubjectId == basic.id }.forEach { deletedSectionIds += it.id }
                    repo.banks.filter { it.subjectId == basic.id || it.subjectId in deletedCompositeIds }.forEach { deletedBankIds += it.id }
                    repo.knowledge.filter { it.subjectId == basic.id }.forEach { deletedKnowledgeIds += it.id }
                } else {
                    targetTitle = comp!!.name
                    targetKindLabel = "综合科目"
                    isCompositeTarget = true
                    deletedCompositeIds += comp.id
                    repo.banks.filter { it.subjectId == comp.id }.forEach { deletedBankIds += it.id }
                }
            }
            is DeleteTarget.Chapter -> {
                val chapter = repo.subjectChapters.firstOrNull { it.id == target.id } ?: return null
                targetTitle = chapter.name
                targetKindLabel = "章节"
                deletedChapterIds += chapter.id
                repo.knowledgeSections.filter { it.chapterId == chapter.id }.forEach { deletedSectionIds += it.id }
                repo.banks.filter { it.chapterId == chapter.id || it.sectionId in deletedSectionIds }.forEach { deletedBankIds += it.id }
                repo.knowledge.filter { it.sectionId in deletedSectionIds }.forEach { deletedKnowledgeIds += it.id }
            }
            is DeleteTarget.Section -> {
                val section = repo.knowledgeSections.firstOrNull { it.id == target.id } ?: return null
                targetTitle = section.name
                targetKindLabel = "小节"
                deletedSectionIds += section.id
                repo.banks.filter { it.sectionId == section.id }.forEach { deletedBankIds += it.id }
                repo.knowledge.filter { it.sectionId == section.id }.forEach { deletedKnowledgeIds += it.id }
            }
            is DeleteTarget.Bank -> {
                val bank = repo.banks.firstOrNull { it.id == target.id } ?: return null
                require(bank.kind != BankKind.EXAMPLE) { "例题题库不能单独删除，请删除整个小节" }
                targetTitle = bank.name
                targetKindLabel = "题库"
                deletedBankIds += bank.id
            }
            is DeleteTarget.Question -> {
                val bank = repo.banks.firstOrNull { it.id == target.bankId } ?: return null
                val q = bank.questions.firstOrNull { it.id == target.questionId } ?: return null
                targetTitle = "第 ${q.number.ifBlank { "—" }} 题"
                targetKindLabel = "题目"
                deletedQuestionPairs += (bank.id to q.id)
            }
            is DeleteTarget.Knowledge -> {
                val entry = repo.knowledge.firstOrNull { it.id == target.id } ?: return null
                targetTitle = entry.title
                targetKindLabel = "知识点"
                deletedKnowledgeIds += entry.id
            }
        }

        val deletedLibraryIds = deletedBasicIds.map(::subjectKnowledgeLibraryId).toSet()
        val deletedBanks = repo.banks.filter { it.id in deletedBankIds }
        deletedBanks.forEach { b -> b.questions.forEach { q -> deletedQuestionPairs += (b.id to q.id) } }
        val deletedQuestionIds = deletedQuestionPairs.map { it.second }.toSet()

        val nextBasics = repo.basicSubjects.filterNot { it.id in deletedBasicIds }
        val nextComposites = repo.compositeSubjects.filterNot { it.id in deletedCompositeIds }.map { trimmedComposites[it.id] ?: it }
        val nextLibraries = SubjectCatalog.libraries(nextBasics)
        val nextChapters = repo.subjectChapters.filterNot { it.id in deletedChapterIds }
            .groupBy { it.libraryId }.values
            .flatMap { group -> group.sortedBy { it.order }.mapIndexed { index, c -> c.copy(order = index) } }
        val nextSections = repo.knowledgeSections.filterNot { it.id in deletedSectionIds }
            .groupBy { it.chapterId }.values
            .flatMap { group -> group.sortedBy { it.order }.mapIndexed { index, s -> s.copy(order = index) } }
        val nextBanks = repo.banks.filterNot { it.id in deletedBankIds }.map { bank ->
            if (target is DeleteTarget.Question && bank.id == target.bankId) bank.copy(questions = bank.questions.filterNot { it.id == target.questionId })
            else bank
        }

        var unlinkedPrereqCount = 0
        val nextEntries = repo.knowledge.filterNot { it.id in deletedKnowledgeIds }.map { entry ->
            if (entry.prerequisiteIds.any { it in deletedKnowledgeIds }) {
                unlinkedPrereqCount++
                entry.copy(prerequisiteIds = entry.prerequisiteIds.filterNot { it in deletedKnowledgeIds }, revision = entry.revision + 1)
            } else entry
        }
        val nextEntriesById = nextEntries.associateBy { it.id }
        val allowedBySubjectId = buildMap<String, Set<String>> {
            nextBasics.forEach { put(it.id, setOf(it.id)) }
            nextComposites.forEach { put(it.id, it.basicSubjectIds.toSet()) }
        }
        val bankByQuestionId = buildMap<String, QuizBank> {
            nextBanks.forEach { bank -> bank.questions.forEach { q -> put(q.id, bank) } }
        }

        var unlinkedQuestionCount = 0
        val nextNotes = linkedMapOf<String, QuestionNote>()
        repo.notesMap.forEach { (qid, note) ->
            if (qid in deletedQuestionIds) return@forEach
            val ownerBank = bankByQuestionId[qid] ?: return@forEach
            val allowed = allowedBySubjectId[ownerBank.subjectId].orEmpty()
            val filtered = note.blocks.filter { block ->
                val kid = block.knowledgeId ?: return@filter true
                val entry = nextEntriesById[kid]
                entry != null && entry.subjectId in allowed
            }
            if (filtered.size != note.blocks.size) unlinkedQuestionCount++
            if (filtered.isNotEmpty()) nextNotes[qid] = if (filtered.size == note.blocks.size) note else note.copy(blocks = filtered)
        }

        val nextRedirects = repo.knowledgeRedirectsMap.filterNot { it.key in deletedKnowledgeIds || it.value in deletedKnowledgeIds }
        val nextKnowledgeFavorites = repo.knowledgeFavorites.filterNot { it.knowledgeId in deletedKnowledgeIds }
        val nextFavorites = repo.favorites.filterNot { it.bankId in deletedBankIds || (it.bankId to it.question.id) in deletedQuestionPairs }
        val nextWrong = repo.wrongBook.filterNot { it.bankId in deletedBankIds || (it.bankId to it.question.id) in deletedQuestionPairs }
        val nextActiveBankId = repo.activeBankId?.takeIf { id -> nextBanks.any { it.id == id } } ?: nextBanks.firstOrNull()?.id

        val nextPractice = pruneSessionFor(repo.practiceSession, nextBanks, nextEntries)
        val nextKnowledgePractice = pruneSessionFor(repo.knowledgePracticeSession, nextBanks, nextEntries)
        val nextLinkedPractices = repo.linkedPractices.mapNotNull { session ->
            val touchesDeleted = session.questions.any { it.bankId in deletedBankIds || (it.bankId to it.question.id) in deletedQuestionPairs }
            if (touchesDeleted) null else pruneSessionFor(session, nextBanks, nextEntries)
        }
        val liveLinkedIds = nextLinkedPractices.map { it.activitySessionId }.toSet()
        val nextLinkedParents = repo.linkedParentsMap.filter { (child, parent) -> child in liveLinkedIds && parent in liveLinkedIds }
        val nextReview = repo.knowledgeReview?.let { old ->
            val current = old.ids.getOrNull(old.index)
            val ids = old.ids.filter { it in nextEntriesById }
            val nextLinkedId = old.linkedId?.takeIf { it in liveLinkedIds }
            if (ids.isEmpty()) null else old.copy(
                ids = ids,
                index = ids.indexOf(current).takeIf { it >= 0 } ?: old.index.coerceAtMost(ids.lastIndex),
                linkedId = nextLinkedId
            )
        }

        val candidateImages = linkedSetOf<String>()
        deletedBanks.forEach { b -> b.questions.forEach { q -> collectImagePathsFromQuestion(q, candidateImages) } }
        if (target is DeleteTarget.Question) {
            repo.banks.firstOrNull { it.id == target.bankId }?.questions?.firstOrNull { it.id == target.questionId }
                ?.let { collectImagePathsFromQuestion(it, candidateImages) }
        }
        deletedQuestionIds.forEach { qid -> repo.notesMap[qid]?.let { collectImagePathsFromNote(it, candidateImages) } }
        repo.knowledge.filter { it.id in deletedKnowledgeIds }.forEach { collectImagePathsFromKnowledge(it, candidateImages) }

        var removedDraftCount = 0
        val nextBanksById = nextBanks.associateBy { it.id }
        val editorDrafts = JSONObject(repo.storage.getString("editor_drafts_v7", "{}").orEmpty())
        val removedEditorKeys = linkedSetOf<String>()
        val removedDraftQuestionIds = linkedSetOf<String>()
        val survivingDraftOwners = linkedMapOf<String, QuizBank>()

        editorDrafts.keys().asSequence().toList().forEach { key ->
            val draft = editorDrafts.getJSONObject(key)
            val bId = draft.optString("bankId")
            val qId = draft.optJSONObject("question")?.optString("id").orEmpty()
            val owner = nextBanksById[bId]
            if (owner == null || bId in deletedBankIds || (bId to qId) in deletedQuestionPairs) {
                removedEditorKeys += key
                if (qId.isNotBlank()) removedDraftQuestionIds += qId
                collectJsonImagePaths(draft, candidateImages)
                editorDrafts.remove(key)
                removedDraftCount++
            } else {
                if (qId.isNotBlank()) survivingDraftOwners[qId] = owner
                val note = DraftNoteCodec.decode(draft.optJSONArray("notes")?.toString())
                if (note != null) {
                    val allowed = allowedBySubjectId[owner.subjectId].orEmpty()
                    val allowedEntries = nextEntries.filter { it.subjectId in allowed }
                    val sanitized = sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, nextRedirects, nextLibraries, nextSections)
                    if (sanitized != note) {
                        draft.put("notes", JSONArray(DraftNoteCodec.encode(sanitized)))
                        editorDrafts.put(key, draft)
                    }
                }
            }
        }
        val activeEditorV7 = repo.storage.getString("active_editor_v7", null)
        val clearActiveEditorV7 = activeEditorV7 != null && (activeEditorV7 in removedEditorKeys || !editorDrafts.has(activeEditorV7))

        var removeActiveEditorV1 = false
        var updatedActiveEditorV1: String? = null
        repo.storage.getString("active_editor_draft_v1", null)?.let { raw ->
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed != null) {
                val bId = parsed.optString("bankId")
                val qId = parsed.optJSONObject("question")?.optString("id").orEmpty()
                val owner = nextBanksById[bId]
                if (owner == null || bId in deletedBankIds || (bId to qId) in deletedQuestionPairs) {
                    removeActiveEditorV1 = true
                    collectJsonImagePaths(parsed, candidateImages)
                } else {
                    val note = DraftNoteCodec.decode(parsed.optJSONArray("notes")?.toString())
                    if (note != null) {
                        val allowed = allowedBySubjectId[owner.subjectId].orEmpty()
                        val allowedEntries = nextEntries.filter { it.subjectId in allowed }
                        val sanitized = sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, nextRedirects, nextLibraries, nextSections)
                        if (sanitized != note) updatedActiveEditorV1 = parsed.put("notes", JSONArray(DraftNoteCodec.encode(sanitized))).toString()
                    }
                }
            }
        }

        val removedNoteDraftKeys = linkedSetOf<String>()
        val updatedNoteDrafts = linkedMapOf<String, String>()
        val removedQuestionUiKeys = linkedSetOf<String>()
        (deletedQuestionIds + removedDraftQuestionIds).forEach { qid ->
            if (repo.storage.contains("question_knowledge_ui:$qid")) removedQuestionUiKeys += "question_knowledge_ui:$qid"
        }
        repo.storage.all.filterKeys { it.startsWith("note_draft:") }.forEach { (key, raw) ->
            val qid = key.removePrefix("note_draft:")
            val owner = bankByQuestionId[qid] ?: survivingDraftOwners[qid]
            if (qid in deletedQuestionIds || qid in removedDraftQuestionIds || owner == null) {
                removedNoteDraftKeys += key
                if (repo.storage.contains("question_knowledge_ui:$qid")) removedQuestionUiKeys += "question_knowledge_ui:$qid"
                (raw as? String)?.let { s -> runCatching { JSONArray(s) }.getOrNull()?.let { collectJsonImagePaths(it, candidateImages) } }
                if (qid !in removedDraftQuestionIds) removedDraftCount++
            } else {
                val note = DraftNoteCodec.decode(raw as? String)
                if (note != null) {
                    val allowed = allowedBySubjectId[owner.subjectId].orEmpty()
                    val allowedEntries = nextEntries.filter { it.subjectId in allowed }
                    val sanitized = sanitizeSurvivingDraftNote(note, owner, allowed, allowedEntries, nextRedirects, nextLibraries, nextSections)
                    if (sanitized != note) updatedNoteDrafts[key] = DraftNoteCodec.encode(sanitized).toString()
                }
            }
        }
        val clearActiveNoteV7 = repo.storage.getString("active_note_v7", null)?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()?.let { active ->
                val bId = active.optString("bankId"); val qId = active.optString("questionId")
                nextBanks.none { b -> b.id == bId && b.questions.any { it.id == qId } }
            } ?: true
        } == true

        val isContainerDelete = deletedLibraryIds.isNotEmpty() || deletedSectionIds.isNotEmpty()
        val knowledgeDraftPlan = if (isContainerDelete) {
            val plan = KnowledgeDraftStore(repo.appContext).planCascadePrune(
                deletedLibraryIds = deletedLibraryIds,
                deletedSectionIds = deletedSectionIds,
                survivingEntryLibraryById = nextEntries.associate { it.id to it.libraryId }
            )
            removedDraftCount += plan.removedCount
            candidateImages += plan.candidateImagePaths
            plan
        } else null

        val activeEditorType = repo.storage.getString("active_learning_editor", null)
        val clearActiveLearningEditorType = when {
            clearActiveEditorV7 && activeEditorType == "QUESTION" -> "QUESTION"
            clearActiveNoteV7 && activeEditorType == "NOTE" -> "NOTE"
            else -> null
        }

        val regularBanksDeleted = deletedBanks.count { it.kind == BankKind.REGULAR }
        val exampleBanksDeleted = deletedBanks.count { it.kind == BankKind.EXAMPLE }
        val exampleQuestionsDeleted = deletedBanks.filter { it.kind == BankKind.EXAMPLE }.sumOf { it.questions.size } +
            if (target is DeleteTarget.Question && repo.isExampleBank(target.bankId)) 1 else 0
        val totalQuestionsDeleted = deletedQuestionPairs.size
        val deletedCompositeNames = repo.compositeSubjects.filter { it.id in deletedCompositeIds && it.id != (target as? DeleteTarget.Subject)?.id }.map { it.name }
        val trimmedCompositeNames = trimmedComposites.values.map { it.name }
        val requiresExtraConfirm = (target is DeleteTarget.Subject || target is DeleteTarget.Chapter) &&
            (totalQuestionsDeleted > 0 || deletedKnowledgeIds.isNotEmpty() || deletedCompositeNames.isNotEmpty())

        val impact = DeleteImpact(
            targetTitle = targetTitle,
            targetKindLabel = targetKindLabel,
            isCompositeSubject = isCompositeTarget,
            chapterCount = deletedChapterIds.size,
            sectionCount = deletedSectionIds.size,
            regularBankCount = regularBanksDeleted,
            exampleBankCount = exampleBanksDeleted,
            questionCount = totalQuestionsDeleted,
            exampleQuestionCount = exampleQuestionsDeleted,
            knowledgeCount = deletedKnowledgeIds.size,
            draftCount = removedDraftCount,
            unlinkedQuestionCount = unlinkedQuestionCount,
            unlinkedPrerequisiteCount = unlinkedPrereqCount,
            trimmedCompositeNames = trimmedCompositeNames,
            deletedCompositeNames = deletedCompositeNames,
            requiresExtraConfirm = requiresExtraConfirm
        )

        return CascadeDeletePlan(
            impact = impact,
            isContainerDelete = isContainerDelete,
            nextBasics = nextBasics,
            nextComposites = nextComposites,
            nextChapters = nextChapters,
            nextSections = nextSections,
            nextBanks = nextBanks,
            nextNotes = nextNotes,
            nextEntries = nextEntries,
            nextRedirects = nextRedirects,
            nextKnowledgeFavorites = nextKnowledgeFavorites,
            nextFavorites = nextFavorites,
            nextWrong = nextWrong,
            nextActiveBankId = nextActiveBankId,
            nextPractice = nextPractice,
            nextKnowledgePractice = nextKnowledgePractice,
            nextLinkedPractices = nextLinkedPractices,
            nextLinkedParents = nextLinkedParents,
            nextReview = nextReview,
            deletedBankIds = deletedBankIds,
            deletedQuestionIds = deletedQuestionIds,
            deletedLibraryIds = deletedLibraryIds,
            deletedSectionIds = deletedSectionIds,
            nextEditorDraftsJson = editorDrafts.toString(),
            clearActiveEditorV7 = clearActiveEditorV7,
            removeActiveEditorV1 = removeActiveEditorV1,
            updatedActiveEditorV1 = updatedActiveEditorV1,
            removedNoteDraftKeys = removedNoteDraftKeys,
            updatedNoteDrafts = updatedNoteDrafts,
            removedQuestionUiKeys = removedQuestionUiKeys,
            clearActiveNoteV7 = clearActiveNoteV7,
            clearActiveLearningEditorType = clearActiveLearningEditorType,
            knowledgeDraftPlan = knowledgeDraftPlan,
            candidateImagePaths = candidateImages
        )
    }

    private fun cleanupUnreferencedImages(candidates: Set<String>) {
        val referenced = linkedSetOf<String>()
        repo.profileAvatarPath?.takeIf { it.isNotBlank() }?.let(referenced::add)
        repo.storage.all.forEach { (key, value) ->
            if (value is String && key !in setOf(QuizRepository.KEY_PROFILE_NAME, QuizRepository.KEY_PROFILE_AVATAR)) {
                val trimmed = value.trimStart()
                if (trimmed.startsWith("{")) runCatching { JSONObject(trimmed) }.getOrNull()?.let { collectJsonImagePaths(it, referenced) }
                else if (trimmed.startsWith("[")) runCatching { JSONArray(trimmed) }.getOrNull()?.let { collectJsonImagePaths(it, referenced) }
            }
        }
        val assetsRoot = runCatching { File(repo.appContext.filesDir, StorageNames.ASSETS).canonicalPath + File.separator }.getOrNull() ?: return
        candidates.forEach { path ->
            if (path.isNotBlank() && path !in referenced) {
                runCatching {
                    val file = File(path).canonicalFile
                    if (file.path.startsWith(assetsRoot) && file.isFile) file.delete()
                }
            }
        }
    }
}
