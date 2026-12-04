package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.activitiesToJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.linkedJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.practiceJson
import com.yiqiu.subjectivequiz.state.QuizCodecHelpers.wrongToJson
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Manages practice sessions (range, knowledge-scoped, and linked child sessions),
 * wrong-question book, favorites, and study activity / heatmap recording.
 */
internal class QuizPracticeManager(private val repo: QuizRepository) {

    fun toggleFavorite(ref: QuestionRef) {
        val i = repo.favorites.indexOfFirst { it.bankId == ref.bankId && it.question.id == ref.question.id }
        if (i >= 0) repo.favorites.removeAt(i) else repo.favorites += FavoriteQuestionEntry(ref.bankId, ref.bankName, ref.question)
        repo.persistAll()
    }

    fun removeFavorite(ref: QuestionRef) {
        repo.favorites.removeAll { it.bankId == ref.bankId && it.question.id == ref.question.id }
        repo.persistAll()
    }

    fun removeWrongEntry(ref: QuestionRef) {
        repo.wrongBook.removeAll { it.bankId == ref.bankId && it.question.id == ref.question.id }
        repo.persistAll()
    }

    fun isFavorite(ref: QuestionRef): Boolean =
        repo.favorites.any { it.bankId == ref.bankId && it.question.id == ref.question.id }

    fun startPractice(
        bankIds: Set<String>,
        count: Int,
        random: Boolean,
        source: SessionSource = SessionSource.PRACTICE,
        subjectFilter: String? = null,
        perSection: Boolean = false
    ): Boolean {
        val pool = when (source) {
            SessionSource.KNOWLEDGE -> emptyList()
            SessionSource.PRACTICE -> repo.banks.filter { it.id in bankIds }.flatMap { b -> b.questions.filter(Question::isReady).map { QuestionRef(b.id, b.name, it) } }
            SessionSource.WRONG_BOOK -> repo.wrongBook.filter { it.bankId in bankIds }.map { QuestionRef(it.bankId, it.bankName, it.question) }.filter { it.question.isReady() }
        }
        val scoped = pool.filter { ref -> subjectFilter == null || (repo.banks.firstOrNull { it.id == ref.bankId }?.subjectId ?: "__unbound_subject__") == subjectFilter }
        val selected = if (perSection && source == SessionSource.PRACTICE)
            PracticeSampling.sample(repo.banks.filter { subjectFilter == null || it.subjectId == subjectFilter }, bankIds, count)
        else if (random) scoped.shuffled().take(count.coerceAtLeast(1)) else scoped
        if (selected.isEmpty()) return false
        if (!closePractice()) return false
        repo.setPracticeInternal(PracticeSession(selected, source), null)
        repo.persistPractice()
        return true
    }

    fun liveQuestion(bankId: String, questionId: String): QuestionRef? = repo.banks.firstOrNull { it.id == bankId }?.let { bank ->
        bank.questions.firstOrNull { it.id == questionId }?.let { QuestionRef(bank.id, bank.name, it) }
    }

    fun knowledgeQuestions(ids: Set<String>, matchAll: Boolean = false): List<QuestionRef> {
        if (ids.isEmpty() || !ids.all { id -> repo.knowledge.any { it.id == id } }) return emptyList()
        return repo.banks.flatMap { bank ->
            bank.questions.filter { question ->
                if (!question.isReady()) false else {
                    val linked = repo.notesMap[question.id]?.blocks?.mapNotNull { it.knowledgeId }?.toSet().orEmpty()
                    if (matchAll) linked.containsAll(ids) else linked.any { it in ids }
                }
            }.map { QuestionRef(bank.id, bank.name, it) }
        }.distinctBy { it.question.id }
    }

    fun startKnowledgePractice(ids: Set<String>, matchAll: Boolean = false, count: Int = 20, random: Boolean = true): Boolean {
        val pool = knowledgeQuestions(ids, matchAll)
        val selected = (if (random) pool.shuffled() else pool).take(count.coerceAtLeast(1))
        if (selected.isEmpty()) return false
        if (!closePractice(KNOWLEDGE_PRACTICE_SESSION_ID)) return false
        val session = PracticeSession(selected, SessionSource.KNOWLEDGE, selectedKnowledgeIds = ids, matchAllKnowledge = matchAll)
        if (!repo.storage.edit().putString(QuizRepository.KEY_KNOWLEDGE_PRACTICE, practiceJson(session).toString()).commit()) return false
        repo.setPracticeInternal(session, KNOWLEDGE_PRACTICE_SESSION_ID)
        return true
    }

    /** Preserve committed snapshots and progress when questions are deleted, without recounting reviews. */
    fun pruneKnowledgePractice() {
        val keys = listOf<String?>(null, KNOWLEDGE_PRACTICE_SESSION_ID) + repo.linkedPractices.map { it.activitySessionId }
        keys.forEach { key ->
            val session = practiceFor(key) ?: return@forEach
            val currentId = session.questions.getOrNull(session.index)?.question?.id
            val remaining = session.questions.filter { it.question.id in session.committed || liveQuestion(it.bankId, it.question.id)?.question?.isReady() == true }
            val ids = remaining.map { it.question.id }.toSet()
            val next = if (remaining.isEmpty()) null else session.copy(
                questions = remaining,
                index = remaining.indexOfFirst { it.question.id == currentId }.takeIf { it >= 0 } ?: session.index.coerceIn(remaining.indices),
                revealedIds = session.revealedIds.intersect(ids), gradeDrafts = session.gradeDrafts.filterKeys { it in ids },
                selectedKnowledgeIds = session.selectedKnowledgeIds.filter { id -> repo.knowledge.any { it.id == id } }.toSet()
            )
            repo.setPracticeInternal(next, key)
            repo.persistPractice(key)
        }
    }

    fun practiceFor(sessionId: String? = null): PracticeSession? = when (sessionId) {
        null -> repo.practiceSession
        KNOWLEDGE_PRACTICE_SESSION_ID -> repo.knowledgePracticeSession
        else -> repo.linkedPractices.firstOrNull { it.activitySessionId == sessionId }
    }

    fun openLinkedPractice(bankId: String, questionId: String, parentSessionId: String? = null): String {
        val ref = liveQuestion(bankId, questionId) ?: error("题目已不存在")
        require(ref.question.isReady()) { "该题尚未完整录入，请先完善题面和答案" }
        val session = PracticeSession(listOf(ref), SessionSource.KNOWLEDGE)
        val next = repo.linkedPractices.toList() + session
        val parents = repo.linkedParentsMap.toMutableMap().apply {
            if (parentSessionId != null) {
                require(repo.linkedPractices.any { it.activitySessionId == parentSessionId })
                put(session.activitySessionId, parentSessionId)
            }
        }
        check(
            repo.storage.edit()
                .putString("linked_practice_parents", JSONObject(parents.toMap()).toString())
                .putString("linked_practices", JSONArray().apply { next.forEach { put(practiceJson(it)) } }.toString())
                .commit()
        ) { "练习保存失败" }
        repo.linkedParentsMap.clear(); repo.linkedParentsMap.putAll(parents)
        repo.linkedPractices.add(session)
        return session.activitySessionId
    }

    fun linkedChildFor(parent: String): String? =
        repo.linkedPractices.firstOrNull { repo.linkedParentsMap[it.activitySessionId] == parent }?.activitySessionId

    fun revealPractice(sessionId: String? = null) {
        practiceFor(sessionId)?.takeUnless { it.completed }?.let { s ->
            repo.setPracticeInternal(s.copy(revealedIds = s.revealedIds + s.questions[s.index].question.id), sessionId)
            repo.persistPractice(sessionId)
        }
    }

    fun gradePractice(correct: Boolean, sessionId: String? = null) {
        practiceFor(sessionId)?.takeUnless { it.completed }?.let { s ->
            val id = s.questions[s.index].question.id
            if (id in s.revealedIds && id !in s.committed) {
                repo.setPracticeInternal(s.copy(gradeDrafts = s.gradeDrafts + (id to correct)), sessionId)
                repo.persistPractice(sessionId)
            }
        }
    }

    fun movePractice(target: Int, sessionId: String? = null): Boolean {
        val s = practiceFor(sessionId)?.takeUnless { it.completed } ?: return false
        if (target < 0 || target > s.questions.size) return false
        val current = if (sessionId == null || s.questions[s.index].question.id in s.committed) s.questions[s.index] else liveQuestion(s.questions[s.index].bankId, s.questions[s.index].question.id) ?: return false
        if (current.question.id !in s.revealedIds || s.gradeDrafts[current.question.id] == null) return false
        val previousWrong = repo.wrongBook.toList()
        val committed = commitGrade(s.committed, current, s.gradeDrafts.getValue(current.question.id))
        val day = if (current.question.id in s.legacyCommittedIds) null else s.committedDays[current.question.id] ?: repo.todayProvider().toString()
        val saved = s.copy(
            committed = committed,
            committedDays = if (day == null) s.committedDays else s.committedDays + (current.question.id to day),
            questions = s.questions.map { if (it.question.id == current.question.id && it.question.id !in s.committed) current else it },
            knowledgeTagSnapshots = if (current.question.id in s.knowledgeTagSnapshots) s.knowledgeTagSnapshots else s.knowledgeTagSnapshots + (current.question.id to repo.knowledgeTags(current.question.id))
        )
        repo.setPracticeInternal(saved, sessionId)
        if (!persistPracticeCritical(sessionId)) {
            repo.wrongBook.clear(); repo.wrongBook.addAll(previousWrong); repo.setPracticeInternal(s, sessionId)
            return false
        }
        if (day != null && !runCatching { ensureReviewActivity(s.activitySessionId, current.question.id, day) }.isSuccess) return false
        if (target !in s.questions.indices) {
            val pending = s.questions.indexOfFirst { it.question.id !in committed }
            if (pending >= 0) {
                repo.setPracticeInternal(saved.copy(index = pending), sessionId); repo.persistAll(); return true
            }
            return finishPractice(saved, sessionId)
        }
        repo.setPracticeInternal(saved.copy(index = target), sessionId); repo.persistAll(); return true
    }

    private fun commitGrade(committed: Map<String, Boolean>, ref: QuestionRef, correct: Boolean): Map<String, Boolean> {
        if (ref.question.id in committed) return committed
        updateWrongBook(ref, correct)
        return committed + (ref.question.id to correct)
    }

    private fun updateWrongBook(ref: QuestionRef, correct: Boolean) {
        val i = repo.wrongBook.indexOfFirst { it.bankId == ref.bankId && it.question.id == ref.question.id }
        if (!correct) {
            val old = repo.wrongBook.getOrNull(i)
            val updated = (old ?: WrongQuestionEntry(ref.bankId, ref.bankName, ref.question)).copy(
                question = ref.question,
                wrongCount = (old?.wrongCount ?: 0) + 1,
                lastWrongAt = System.currentTimeMillis()
            )
            if (i >= 0) repo.wrongBook[i] = updated else repo.wrongBook += updated
        } else if (i >= 0) repo.wrongBook.removeAt(i)
    }

    private fun finishPractice(s: PracticeSession, sessionId: String? = null): Boolean {
        if (!runCatching { s.committedDays.forEach { (id, day) -> ensureReviewActivity(s.activitySessionId, id, day) } }.isSuccess) return false
        repo.setPracticeInternal(s.copy(gradeDrafts = s.committed, completed = true), sessionId); repo.persistAll(); return true
    }

    fun closePractice(sessionId: String? = null): Boolean {
        practiceFor(sessionId)?.takeUnless { it.completed }?.let { s ->
            val ref = s.questions[s.index]
            if (sessionId != null && ref.question.id !in s.committed && liveQuestion(ref.bankId, ref.question.id) == null) {
                repo.setPracticeInternal(null, sessionId); repo.persistPractice(sessionId); return true
            }
            val grade = s.gradeDrafts[ref.question.id]
            if (grade != null && ref.question.id in s.revealedIds && ref.question.id !in s.committed && !movePractice(s.questions.size, sessionId)) return false
            else if (practiceFor(sessionId)?.completed != true && !finishPractice(practiceFor(sessionId) ?: s, sessionId)) return false
        }
        if (sessionId != null && sessionId != KNOWLEDGE_PRACTICE_SESSION_ID) {
            val next = repo.linkedPractices.filterNot { it.activitySessionId == sessionId }
            val parents = repo.linkedParentsMap.filterNot { it.key == sessionId || it.value == sessionId }
            if (!repo.storage.edit().putString("linked_practices", linkedJson(next)).putString("linked_practice_parents", JSONObject(parents.toMap()).toString()).commit()) return false
            repo.linkedParentsMap.clear(); repo.linkedParentsMap.putAll(parents)
        }
        repo.setPracticeInternal(null, sessionId); repo.persistPractice(sessionId)
        return true
    }

    fun addActivity(activity: StudyActivity) {
        if (repo.activities.any { it.id == activity.id }) return
        val next = repo.activities.toList() + activity
        check(repo.storage.edit().putString("activities", activitiesToJson(next).toString()).commit()) { "打卡保存失败" }
        repo.activities.add(activity)
    }

    fun withKnowledgeEntries(entries: List<KnowledgeEntry>): List<StudyActivity> {
        val oldIds = repo.knowledge.map { it.id }.toSet()
        val recorded = repo.activities.map { it.id }.toSet()
        return repo.activities.toList() + entries.filter { it.id !in oldIds && "knowledge-entry:${it.id}" !in recorded }
            .map { StudyActivity("knowledge-entry:${it.id}", repo.todayProvider().toString(), 1, "knowledge_entry") }
    }

    fun replaceActivities(next: List<StudyActivity>) {
        if (repo.activities.toList() != next) { repo.activities.clear(); repo.activities.addAll(next) }
    }

    fun ensureReviewActivity(sessionId: String, questionId: String, day: String) =
        addActivity(StudyActivity("review:$sessionId:$questionId", day, 1, "review"))

    fun reconcileActiveReviewActivities() {
        (listOfNotNull(repo.practiceSession, repo.knowledgePracticeSession) + repo.linkedPractices).forEach { s ->
            s.committedDays.forEach { (id, day) -> ensureReviewActivity(s.activitySessionId, id, day) }
        }
    }

    fun dailyActivityCounts(): Map<java.time.LocalDate, Int> =
        repo.activities.groupBy { java.time.LocalDate.parse(it.day) }.mapValues { (_, items) -> items.sumOf { it.count } }

    fun dailyActivityBreakdown(): Map<java.time.LocalDate, StudyDayStats> =
        repo.activities.groupBy { java.time.LocalDate.parse(it.day) }.mapValues { (_, items) ->
            StudyDayStats(
                items.filter { it.kind == "entry" || it.kind == "create" }.sumOf { it.count },
                items.filter { it.kind == "review" }.sumOf { it.count },
                items.filter { it.kind == "knowledge_entry" }.sumOf { it.count },
                items.filter { it.kind == "knowledge_review" }.sumOf { it.count }
            )
        }

    fun clearTemporaryImageCache(): Int {
        val dir = File(repo.appContext.cacheDir, "camera")
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        files.forEach { it.delete() }
        return files.size
    }

    private fun persistPracticeCritical(sessionId: String? = null): Boolean {
        if (sessionId == KNOWLEDGE_PRACTICE_SESSION_ID) {
            val s = repo.knowledgePracticeSession ?: return false
            return repo.storage.edit().putString(QuizRepository.KEY_KNOWLEDGE_PRACTICE, practiceJson(s).toString()).putString(QuizRepository.KEY_WRONG, wrongToJson(repo.wrongBook).toString()).commit()
        }
        if (sessionId != null) return repo.storage.edit().putString("linked_practices", linkedJson(repo.linkedPractices)).putString(QuizRepository.KEY_WRONG, wrongToJson(repo.wrongBook).toString()).commit()
        val s = repo.practiceSession ?: return false
        return repo.storage.edit().putString(QuizRepository.KEY_PRACTICE, practiceJson(s).toString()).putString(QuizRepository.KEY_WRONG, wrongToJson(repo.wrongBook).toString()).commit()
    }
}
