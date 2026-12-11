package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.testfixture.fixtureSection
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.*
import java.time.LocalDate
import java.util.zip.*

@RunWith(AndroidJUnit4::class)
class CatalogV12RepositoryTest {
    @Test fun chapterAndKnowledgeReorderPersistWithoutChangingReferencesOrContentRevisions() {
        val (s,c1)=base();val c2=repo.fixtureSection(c1.libraryId,"第二章")
        val (_,other)=base("物理")
        val b=repo.createBank("习题", s.id, c1.chapterId, c1.id);val q=question()
        val a=repo.createKnowledge(c1.libraryId,"甲","甲正文",sectionId=c1.id)
        val bPoint=repo.createKnowledge(c1.libraryId,"乙","乙正文",sectionId=c1.id)
        repo.saveQuestionWithNote(b.id,q,QuestionNote(q.id,listOf(a.toBlock(),bPoint.toBlock())),true)
        val note=repo.noteFor(q.id);val before=repo.knowledge.associateBy { it.id }
        repo.reorderChapters(c1.libraryId,listOf(c2.chapterId,c1.chapterId))
        repo.reorderKnowledge(c1.id,listOf(bPoint.id,a.id))
        val restored=QuizRepository(context)
        assertEquals(listOf(c2.chapterId,c1.chapterId),restored.knowledgeChapters.filter { it.libraryId==c1.libraryId }.sortedBy { it.order }.map { it.id })
        assertEquals(listOf(bPoint.id,a.id),restored.knowledge.filter { it.sectionId==c1.id }.sortedBy { it.order }.map { it.id })
        assertEquals(other,restored.knowledgeSections.first { it.id==other.id })
        assertEquals(note,restored.noteFor(q.id))
        restored.knowledge.forEach { assertEquals(before[it.id]!!.copy(order=it.order),it) }
        val snapshot=context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE).all
        assertTrue(runCatching { restored.reorderChapters(c1.libraryId,listOf(c1.chapterId,other.chapterId)) }.isFailure)
        assertTrue(runCatching { restored.reorderKnowledge(c1.id,listOf(a.id,a.id)) }.isFailure)
        assertEquals(snapshot,context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE).all)
    }
    private lateinit var context: Context
    private lateinit var repo: QuizRepository
    private var day = LocalDate.of(2026, 10, 15)
    @Before fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".qa")) { "Use the isolated QA package" }
        context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        repo = QuizRepository(context) { day }
    }
    private fun base(name: String = "数学"): Pair<BasicSubject, SubjectSection> {
        val s = repo.createBasicSubject(name)
        return s to repo.fixtureSection(subjectKnowledgeLibraryId(s.id), "第一章")
    }
    private fun question(id: String = java.util.UUID.randomUUID().toString()) = Question(id = id, number = "1", prompt = QuestionContent.Markdown("题面 $id"), answer = QuestionContent.Markdown("答案"))
    private fun bank(name: String = "题库", count: Int = 1): QuizBank {
        val (s, c) = base(name)
        val bank = repo.createBank(name, s.id, c.chapterId, c.id)
        repeat(count) { repo.saveQuestion(bank.id, question()) }
        return repo.banks.first { it.id == bank.id }
    }
    private fun newBlock(chapter: SubjectSection, title: String = "新知识") = NoteBlock(kind = NoteBlockKind.MARKDOWN, title = title, text = "正文 $title", destinationLibraryId = chapter.libraryId, destinationSectionId = chapter.id)
    private fun answer(correct: Boolean, target: Int = 1) { repo.revealPractice(); repo.gradePractice(correct); assertTrue(repo.movePractice(target)) }
    private fun bytes(): ByteArray = ByteArrayOutputStream().also(repo::exportBackup).toByteArray()
    private fun archive(root: JSONObject, entries: List<Pair<String, ByteArray>> = emptyList()): ByteArray = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("backup.json")); z.write(root.toString().toByteArray()); z.closeEntry()
        entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() }
    } }.toByteArray()
    private fun manifest(backup: ByteArray): JSONObject = ZipInputStream(backup.inputStream()).use { z ->
        while (true) { val e = z.nextEntry ?: error("No manifest"); if (e.name == "backup.json") return@use JSONObject(z.readBytes().toString(Charsets.UTF_8)) }
        @Suppress("UNREACHABLE_CODE") JSONObject()
    }

    @Test fun basicSubjectCreatesLibraryAndChapterRenameIsShared() {
        val (s, c) = base()
        assertEquals(s.id, repo.knowledgeLibraries.single().subjectId)
        val b = repo.createBank("课后", s.id, c.chapterId, c.id)
        val e = repo.createKnowledge(c.libraryId, "知识", "正文", sectionId = c.id)
        repo.updateSection(c.copy(title = "章节新名称"))
        val restored = QuizRepository(context)
        assertEquals(c.id, restored.regularBanks.single().sectionId)
        assertEquals(c.id, restored.knowledge.single().sectionId)
        assertEquals("章节新名称", restored.knowledgeSections.single().title)
        assertEquals(e.id, restored.knowledge.single().id)
        assertEquals(b.id, restored.regularBanks.single().id)
    }

    @Test fun compositeHasOwnBanksAndLiveSharedKnowledge() {
        val (a, ca) = base("数学"); val (b, cb) = base("物理")
        val composite = repo.createCompositeSubject("综合", listOf(a.id, b.id))
        val subjectBank = repo.createBank("基础题", a.id, ca.chapterId, ca.id); repo.saveQuestion(subjectBank.id, question())
        val mixedBank = repo.createBank("综合卷", composite.id); repo.saveQuestion(mixedBank.id, question())
        val e = repo.createKnowledge(ca.libraryId, "共享知识", "旧内容", sectionId = ca.id)
        repo.createKnowledge(cb.libraryId, "物理知识", "正文", sectionId = cb.id)
        assertEquals(2, repo.knowledgeFor(composite.id).size)
        repo.saveKnowledge(e.copy(markdown = "新内容"))
        assertEquals("新内容", repo.knowledgeFor(composite.id).first { it.id == e.id }.markdown)
        assertTrue(repo.startPractice(setOf(mixedBank.id), 20, false))
        assertEquals(listOf(mixedBank.id), repo.practiceSession!!.questions.map { it.bankId })
        assertEquals(2, repo.knowledge.size)
    }

    @Test fun newKnowledgeRemainsInDraftUntilQuestionCommitAndIsCreatedOnce() {
        val (s, c) = base(); val b = repo.createBank("课后", s.id, c.chapterId, c.id)
        val q = question(); val note = QuestionNote(q.id, listOf(newBlock(c)))
        assertTrue(EditorDraftStore(context).write(EditorDraft(b.id, q, note), flush = true))
        assertTrue(QuizRepository(context).knowledge.isEmpty())
        assertEquals(c.id, EditorDraftStore(context).read()!!.note.blocks.single().destinationSectionId)
        repo.saveQuestionWithNote(b.id, q, note, requireTitles = true)
        repo.saveQuestionWithNote(b.id, q, note, requireTitles = true)
        val restored = QuizRepository(context)
        assertEquals(1, restored.knowledge.size)
        assertEquals(listOf(q.id), restored.knowledgeReferences(restored.knowledge.single().id).map { it.question.id })
        assertEquals(1, restored.dailyActivityBreakdown()[day]?.entered)
    }

    @Test fun twoNewPointsCanChooseDifferentChaptersAtomically() {
        val (s, c) = base(); val second = repo.fixtureSection(c.libraryId, "第二章")
        val b = repo.createBank("综合题", s.id); val q = question()
        repo.saveQuestionWithNote(b.id, q, QuestionNote(q.id, listOf(newBlock(c, "定义"), newBlock(second, "公式"))), true)
        assertEquals(setOf(c.id, second.id), repo.knowledge.map { it.sectionId }.toSet())
        assertTrue(repo.knowledge.all { repo.knowledgeReferences(it.id).size == 1 })
    }

    @Test fun missingPositionFailsWithoutPublishingQuestionOrKnowledge() {
        val (s, _) = base(); val b = repo.createBank("综合题", s.id); val q = question()
        val note = QuestionNote(q.id, listOf(NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "知识", text = "正文")))
        assertTrue(runCatching { repo.saveQuestionWithNote(b.id, q, note, true) }.isFailure)
        assertTrue(repo.knowledge.isEmpty()); assertTrue(repo.regularBanks.single().questions.isEmpty())
    }

    @Test fun exitingDraftUpdatesExistingSharedKnowledgeWithoutCreatingCopy() {
        val (s, c) = base(); val b = repo.createBank("题库", s.id, c.chapterId, c.id)
        val e = repo.createKnowledge(c.libraryId, "共享", "旧内容", sectionId = c.id)
        val q = question(); repo.saveQuestionWithNote(b.id, q, QuestionNote(q.id, listOf(e.toBlock())), true)
        val unsaved = QuestionNote("unsaved", listOf(e.toBlock().copy(text = "已修改"), newBlock(c)))
        val synced = repo.syncExistingKnowledge(unsaved)
        assertEquals(1, repo.knowledge.size)
        assertEquals(e.id, synced.blocks.first().knowledgeId)
        assertEquals("已修改", repo.noteFor(q.id).blocks.single().text)
        assertEquals(1, repo.knowledgeReferences(e.id).size)
    }

    @Test fun staleSharedEditIsNotSilentlyOverwritten() {
        val (_, c) = base(); val e = repo.createKnowledge(c.libraryId, "共享", "旧", sectionId = c.id)
        val stale = QuestionNote("draft", listOf(e.toBlock().copy(text = "草稿内容")))
        repo.saveKnowledge(e.copy(markdown = "其他入口的新内容"))
        assertTrue(runCatching { repo.syncExistingKnowledge(stale) }.isFailure)
        assertEquals("其他入口的新内容", repo.knowledge.single().markdown)
    }

    @Test fun confirmingCorrectRemovesWrongImmediatelyAndKeepsSessionSnapshot() {
        val b = bank(); assertTrue(repo.startPractice(setOf(b.id), 20, false)); answer(false)
        assertEquals(1, repo.wrongBook.size)
        assertTrue(repo.startPractice(setOf(b.id), 20, false, SessionSource.WRONG_BOOK))
        repo.revealPractice(); repo.gradePractice(true)
        assertEquals(1, repo.wrongBook.size)
        assertTrue(repo.movePractice(1))
        assertTrue(repo.wrongBook.isEmpty()); assertEquals(1, repo.practiceSession!!.questions.size)
        assertTrue(repo.practiceSession!!.completed)
        assertTrue(QuizRepository(context).wrongBook.isEmpty())
        assertEquals(1, repo.regularBanks.single().questions.size)
    }

    @Test fun wrongPracticeOnlyUsesSelectedBankAndRepeatedCommitDoesNotReAdd() {
        val a = bank("A"); val b = bank("B")
        for (bank in listOf(a, b)) { repo.startPractice(setOf(bank.id), 20, false); answer(false) }
        repo.startPractice(setOf(a.id), 20, true, SessionSource.WRONG_BOOK)
        assertEquals(setOf(a.id), repo.practiceSession!!.questions.map { it.bankId }.toSet())
        answer(true)
        assertEquals(listOf(b.id), repo.wrongBook.map { it.bankId })
        assertFalse(repo.movePractice(1)); assertEquals(listOf(b.id), QuizRepository(context).wrongBook.map { it.bankId })
    }

    @Test fun knowledgeSequentialPracticeHonorsRequestedCount() {
        val (s, c) = base(); val b = repo.createBank("题库", s.id, c.chapterId, c.id)
        val e = repo.createKnowledge(c.libraryId, "知识", "正文", sectionId = c.id)
        repeat(3) { val q = question("q$it"); repo.saveQuestionWithNote(b.id, q, QuestionNote(q.id, listOf(e.toBlock())), true) }
        assertTrue(repo.startKnowledgePractice(setOf(e.id), false, 2, false))
        assertEquals(listOf("q0", "q1"), repo.knowledgePracticeSession!!.questions.map { it.question.id })
    }

    @Test fun reviewCheckinsSplitAtMidnightAndSurviveRecreationWithoutDuplication() {
        val b = bank(count = 2); repo.startPractice(setOf(b.id), 20, false)
        answer(true, 1); day = day.plusDays(1); answer(true, 2)
        val restored = QuizRepository(context) { day }
        assertEquals(1, restored.dailyActivityBreakdown()[day.minusDays(1)]?.reviewed)
        assertEquals(1, restored.dailyActivityBreakdown()[day]?.reviewed)
        assertEquals(restored.dailyActivityCounts(), QuizRepository(context).dailyActivityCounts())
        assertFalse(File(context.filesDir, "v13/study_records").exists())
    }

    @Test fun removingFavoriteDoesNotDeleteQuestionAndCollectionsHaveNoFolderData() {
        val b = bank(); val ref = QuestionRef(b.id, b.name, b.questions.single())
        repo.toggleFavorite(ref); assertEquals(1, repo.favorites.size)
        repo.removeFavorite(ref); assertTrue(repo.favorites.isEmpty()); assertEquals(1, repo.regularBanks.single().questions.size)
        assertFalse(SessionSource.entries.any { it.name == "FAVORITES" })
    }

    @Test fun backupRestoresDraftsProgressKnowledgeAndCheckins() {
        val b = bank(count = 2); repo.startPractice(setOf(b.id), 20, false); answer(false, 1)
        val c = repo.knowledgeSections.single(); val draftQ = question("draft-q")
        EditorDraftStore(context).write(EditorDraft(b.id, draftQ, QuestionNote(draftQ.id, listOf(newBlock(c)))), true)
        val before = repo.dailyActivityCounts(); val backup = bytes()
        repo.createBasicSubject("后来创建")
        repo.importBackup(backup.inputStream())
        assertEquals(1, repo.basicSubjects.size); assertEquals(before, repo.dailyActivityCounts())
        assertEquals(1, repo.practiceSession!!.index); assertEquals(1, repo.wrongBook.size)
        assertEquals("draft-q", EditorDraftStore(context).read()!!.question.id)
        assertEquals(c.id, EditorDraftStore(context).read()!!.note.blocks.single().destinationSectionId)
        assertEquals(repo.practiceSession!!.activitySessionId, QuizRepository(context).practiceSession!!.activitySessionId)
    }

    @Test fun oldBackupAndZipTraversalCannotReplaceExistingData() {
        val b = bank()
        for (backup in listOf(archive(JSONObject().put("format", "subjective-v11").put("version", 11)), archive(JSONObject(), listOf("../outside.txt" to byteArrayOf(1))))) {
            assertTrue(runCatching { repo.importBackup(backup.inputStream()) }.isFailure)
            assertEquals(b.id, QuizRepository(context).regularBanks.single().id)
        }
    }

    @Test fun malformedChapterReferenceCannotPartiallyRestore() {
        val b = bank(); val root = manifest(bytes())
        root.getJSONObject("state").getJSONObject("banks").getJSONArray("value").getJSONObject(0).put("chapterId", "missing")
        assertTrue(runCatching { repo.importBackup(archive(root).inputStream()) }.isFailure)
        assertEquals(b.id, QuizRepository(context).regularBanks.single().id)
    }

    @Test fun legacyNamespaceRemainsUntouched() {
        val old = context.getSharedPreferences("subjective_quiz_native_v12", Context.MODE_PRIVATE)
        old.edit().putString("v12_sentinel", "preserve").commit()
        bank(); repo.exportBackup(ByteArrayOutputStream())
        assertEquals("preserve", old.getString("v12_sentinel", null))
        old.edit().remove("v12_sentinel").commit()
    }

    @Test fun deletingOccupiedSectionAndBasicSubjectCascadesCleanlyAndUpdatesComposites() {
        val (s, sec) = base()
        val other = repo.createBasicSubject("物理")
        val multiComposite = repo.createCompositeSubject("理综", listOf(s.id, other.id))
        val singleComposite = repo.createCompositeSubject("单源综合", listOf(s.id))
        val b = repo.createBank("习题", s.id, sec.chapterId, sec.id)
        val q = question()
        val k = repo.createKnowledge(sec.libraryId, "微积分基本定理", "正文", sectionId = sec.id)
        val asset = File(context.filesDir, StorageNames.ASSETS + "/cascade-orphan.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val qWithImage = q.copy(prompt = QuestionContent.Images(listOf(QuestionImage(localPath = asset.absolutePath))))
        repo.saveQuestionWithNote(b.id, qWithImage, QuestionNote(qWithImage.id, listOf(k.toBlock())), true)
        val compBank = repo.createBank("理综卷", multiComposite.id)
        val compQ = question("2")
        repo.saveQuestionWithNote(compBank.id, compQ, QuestionNote(compQ.id, listOf(k.toBlock())), true)
        val singleBank = repo.createBank("单源卷", singleComposite.id)
        repo.saveQuestion(singleBank.id, question("3"))
        val draft = KnowledgeEditorDraft(title = "草稿", text = "正文", libraryId = sec.libraryId, sectionId = sec.id)
        KnowledgeDraftStore(context).write(draft)
        val activitiesBefore = repo.activities.size

        val impact = repo.previewDelete(DeleteTarget.Subject(s.id))!!
        assertEquals(1, impact.chapterCount)
        assertEquals(1, impact.sectionCount)
        assertEquals(1, impact.knowledgeCount)
        assertEquals(listOf(multiComposite.name), impact.trimmedCompositeNames)
        assertEquals(listOf(singleComposite.name), impact.deletedCompositeNames)
        assertEquals(1, impact.unlinkedQuestionCount)
        assertTrue(impact.requiresExtraConfirm)

        repo.deleteSubject(s.id)
        val restored = QuizRepository(context)
        assertTrue(restored.basicSubjects.none { it.id == s.id })
        assertTrue(restored.compositeSubjects.none { it.id == singleComposite.id })
        assertEquals(listOf(other.id), restored.compositeSubjects.single { it.id == multiComposite.id }.basicSubjectIds)
        assertTrue(restored.knowledge.none { it.id == k.id })
        assertTrue(restored.noteFor(compQ.id).blocks.isEmpty())
        assertNull(KnowledgeDraftStore(context).read())
        assertFalse("Orphan image must be deleted after cascade commit", asset.exists())
        assertEquals("Historical study activities remain intact", activitiesBefore, restored.activities.size)
        // Backup round-trip must succeed cleanly after cascade delete.
        val archiveBytes = bytes()
        restored.importBackup(archiveBytes.inputStream())
        assertEquals(listOf(other.id), QuizRepository(context).basicSubjects.map { it.id })
    }

    private class FailingPreferences(private val delegate: SharedPreferences) : SharedPreferences by delegate {
        var failNextCommit = false
        override fun edit(): SharedPreferences.Editor {
            val editor = delegate.edit()
            return object : SharedPreferences.Editor by editor {
                override fun putString(key: String?, value: String?): SharedPreferences.Editor { editor.putString(key, value); return this }
                override fun putStringSet(key: String?, value: MutableSet<String>?): SharedPreferences.Editor { editor.putStringSet(key, value); return this }
                override fun putInt(key: String?, value: Int): SharedPreferences.Editor { editor.putInt(key, value); return this }
                override fun putLong(key: String?, value: Long): SharedPreferences.Editor { editor.putLong(key, value); return this }
                override fun putFloat(key: String?, value: Float): SharedPreferences.Editor { editor.putFloat(key, value); return this }
                override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor { editor.putBoolean(key, value); return this }
                override fun remove(key: String?): SharedPreferences.Editor { editor.remove(key); return this }
                override fun clear(): SharedPreferences.Editor { editor.clear(); return this }
                override fun commit(): Boolean = if (failNextCommit) { failNextCommit = false; false } else editor.commit()
            }
        }
    }
    private fun failingRepo(): Pair<QuizRepository, FailingPreferences> {
        val prefs = FailingPreferences(context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE))
        val wrapped = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = if (name == StorageNames.PREFS) prefs else super.getSharedPreferences(name, mode)
        }
        return QuizRepository(wrapped) { day } to prefs
    }

    @Test fun failedQuestionCommitKeepsDraftAndDoesNotPublishKnowledge() {
        val (s, c) = base(); val b = repo.createBank("草稿题库", s.id, c.chapterId, c.id)
        val q = question(); val note = QuestionNote(q.id, listOf(newBlock(c)))
        EditorDraftStore(context).write(EditorDraft(b.id, q, note), true)
        val (failing, prefs) = failingRepo(); prefs.failNextCommit = true
        assertTrue(runCatching { failing.saveQuestionWithNote(b.id, q, note, true) }.isFailure)
        assertTrue(failing.knowledge.isEmpty()); assertTrue(QuizRepository(context).knowledge.isEmpty())
        assertNotNull(EditorDraftStore(context).read())
        failing.saveQuestionWithNote(b.id, q, note, true)
        assertEquals(1, failing.knowledge.size); assertNull(EditorDraftStore(context).read())
    }

    @Test fun failedCorrectCommitDoesNotRemoveWrongUntilRetrySucceeds() {
        val b = bank(); repo.startPractice(setOf(b.id), 1, false); answer(false)
        repo.startPractice(setOf(b.id), 1, false, SessionSource.WRONG_BOOK)
        val (failing, _) = failingRepo(); failing.revealPractice(); failing.gradePractice(true)
        failing.dbStore.failNextCommitForTest = true
        assertFalse(failing.movePractice(1)); assertEquals(1, failing.wrongBook.size)
        assertEquals(1, QuizRepository(context).wrongBook.size)
        assertTrue(failing.movePractice(1)); assertTrue(failing.wrongBook.isEmpty())
        assertEquals(2, failing.dailyActivityBreakdown()[day]?.reviewed)
    }

    @Test fun backupRelocatesQuestionAndDraftImagesButDoesNotInterpretTextAsPaths() {
        val (s, c) = base(); val b = repo.createBank("图片", s.id, c.chapterId, c.id)
        val image = File(context.filesDir, StorageNames.ASSETS + "/fixture.png").apply { parentFile!!.mkdirs() }
        android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).let { bitmap ->
            image.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        }
        val q = question().copy(prompt = QuestionContent.Images(listOf(QuestionImage(localPath = image.absolutePath))), answer = QuestionContent.Markdown("assets/this-is-text.png"))
        repo.saveQuestion(b.id, q)
        val draft = q.copy(id = "draft-image")
        EditorDraftStore(context).write(EditorDraft(b.id, draft, QuestionNote(draft.id), createdPaths = setOf(image.absolutePath)), true)
        val backup = bytes(); assertTrue(image.delete())
        repo.importBackup(backup.inputStream())
        val restored = repo.regularBanks.single().questions.single()
        assertEquals("assets/this-is-text.png", (restored.answer as QuestionContent.Markdown).text)
        val path = (restored.prompt as QuestionContent.Images).images.single().localPath
        assertTrue(File(path).isFile); assertNotEquals(image.absolutePath, path)
        assertEquals(setOf(path), EditorDraftStore(context).read()!!.createdPaths)
    }

    @Test fun malformedNotesAndActivityCannotBeSilentlyDroppedDuringRestore() {
        bank(); val root = manifest(bytes())
        root.getJSONObject("state").getJSONObject("question_notes").put("value", "not-an-array").put("json", false)
        assertTrue(runCatching { repo.importBackup(archive(root).inputStream()) }.isFailure)
        val activityRoot = manifest(bytes())
        activityRoot.getJSONObject("state").getJSONObject("activities").getJSONArray("value").getJSONObject(0).put("day", "invalid")
        assertTrue(runCatching { repo.importBackup(archive(activityRoot).inputStream()) }.isFailure)
        assertEquals(1, QuizRepository(context).regularBanks.size)
    }

    @Test fun deletingSectionCleansUnpublishedKnowledgeDraftsAndAllowsBackup() {
        val (_, c) = base()
        val draft = KnowledgeEditorDraft(title = "草稿", text = "正文", libraryId = c.libraryId, sectionId = c.id)
        KnowledgeDraftStore(context).write(draft)
        val impact = repo.previewDelete(DeleteTarget.Section(c.id))!!
        assertEquals(1, impact.draftCount)
        repo.deleteSection(c.id)
        assertTrue(QuizRepository(context).knowledgeSections.none { it.id == c.id })
        assertNull(KnowledgeDraftStore(context).read())
        val archiveBytes = bytes()
        repo.importBackup(archiveBytes.inputStream())
        assertTrue(QuizRepository(context).knowledgeSections.isEmpty())
    }

    @Test fun chapterBankRequiresAnExplicitSectionAndMovingASectionKeepsGraphConsistent() {
        val (subject, section) = base()
        val branchBank = repo.createBank("本章习题", subject.id, section.chapterId)
        val q = question()
        val block = NoteBlock(kind = NoteBlockKind.MARKDOWN, title = "章习题知识", text = "正文")
        assertTrue(runCatching { repo.saveQuestionWithNote(branchBank.id, q, QuestionNote(q.id, listOf(block)), true) }.isFailure)
        assertTrue(repo.knowledge.isEmpty())
        repo.saveQuestionWithNote(branchBank.id, q, QuestionNote(q.id, listOf(block.copy(destinationLibraryId = section.libraryId, destinationSectionId = section.id))), true)
        val sectionBank = repo.createBank("小节习题", subject.id, section.chapterId, section.id)
        val next = repo.createSubjectChapter(subject.id, "9", "独立编号")
        repo.moveSection(section.id, next.id)
        val restored = QuizRepository(context)
        assertEquals(next.id, restored.knowledgeSections.single().chapterId)
        assertEquals(next.id, restored.banks.first { it.id == sectionBank.id }.chapterId)
        assertEquals(section.chapterId, restored.banks.first { it.id == branchBank.id }.chapterId)
        assertEquals(section.id, restored.knowledge.single().sectionId)
        assertEquals(section.number, restored.knowledgeSections.single().number)
        // Deleting the moved section cascades its banks & knowledge while unlinking branchBank's surviving question.
        restored.deleteSection(section.id)
        assertTrue(QuizRepository(context).knowledge.isEmpty())
        assertTrue(QuizRepository(context).noteFor(q.id).blocks.isEmpty())
    }
    @Test fun failedDirectoryCommitDoesNotMutateVisibleCatalog() {
        val (_, section) = base()
        val (failing, _) = failingRepo()
        val before = failing.knowledgeSections.toList()
        failing.dbStore.failNextCommitForTest = true
        assertTrue(runCatching { failing.updateSection(section.copy(title = "未保存")) }.isFailure)
        assertEquals(before, failing.knowledgeSections.toList())
        assertEquals(before, QuizRepository(context).knowledgeSections.toList())
    }

    @Test fun v13MissingSectionAndCrossChapterBankImportsFailAtomically() {
        val (subject, section) = base()
        val bank = repo.createBank("小节题库", subject.id, section.chapterId, section.id)
        repo.createKnowledge(section.libraryId, "完整知识", "内容", sectionId = section.id)
        val snapshot = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).all
        val missingLeaf = manifest(bytes())
        missingLeaf.getJSONObject("state").getJSONObject("knowledge_sections").put("value", org.json.JSONArray())
        assertTrue(runCatching { repo.importBackup(archive(missingLeaf).inputStream()) }.isFailure)
        assertEquals(snapshot, context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).all)
        val mixedKeys = manifest(bytes())
        mixedKeys.getJSONObject("state").getJSONObject("knowledge_entries").getJSONArray("value").getJSONObject(0).put("chapterId", section.id)
        assertTrue(runCatching { repo.importBackup(archive(mixedKeys).inputStream()) }.isFailure)
        val badBank = manifest(bytes())
        badBank.getJSONObject("state").getJSONObject("banks").getJSONArray("value").getJSONObject(0).remove("chapterId")
        assertTrue(runCatching { repo.importBackup(archive(badBank).inputStream()) }.isFailure)
        assertEquals(bank.id, QuizRepository(context).regularBanks.single().id)
        assertEquals(snapshot, context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE).all)
    }

    @Test fun deletingOccupiedChapterAndSubjectCascadesDirectly() {
        val (subject, section) = base()
        val b = repo.createBank("小节题库", subject.id, section.chapterId, section.id)
        val k = repo.createKnowledge(section.libraryId, "知识点", "内容", sectionId = section.id)
        val q = question()
        repo.saveQuestionWithNote(b.id, q, QuestionNote(q.id, listOf(k.toBlock())), true)
        val chapter2 = repo.createSubjectChapter(subject.id, "2", "第二章")
        val sec2 = repo.createSection(chapter2.id, "2.1", "小节二")
        repo.createKnowledge(sec2.libraryId, "知识点二", "内容二", sectionId = sec2.id)
        repo.deleteChapter(section.chapterId)
        assertTrue(QuizRepository(context).subjectChapters.none { it.id == section.chapterId })
        assertTrue(QuizRepository(context).knowledge.none { it.id == k.id })
        assertEquals(1, QuizRepository(context).knowledge.size)
        repo.deleteSubject(subject.id)
        assertTrue(QuizRepository(context).basicSubjects.isEmpty())
        assertTrue(QuizRepository(context).knowledge.isEmpty())
        assertTrue(QuizRepository(context).banks.isEmpty())
    }
    @Test fun updateCompositeSubjectAutoUnlinksRemovedBasicSubjectReferences() {
        val a = repo.createBasicSubject("数学"); val b = repo.createBasicSubject("物理")
        val ch = repo.createSubjectChapter(b.id, "1", "力学"); val sec = repo.createSection(ch.id, "1.1", "牛顿定律")
        val k = repo.createKnowledge(sec.libraryId, "牛顿第二定律", "F=ma", sectionId = sec.id)
        val composite = repo.createCompositeSubject("理综", listOf(a.id, b.id))
        val bank = repo.createBank("综合卷", composite.id)
        val q = question()
        repo.saveQuestionWithNote(bank.id, q, QuestionNote(q.id, listOf(k.toBlock())), true)
        val preview = repo.previewCompositeUpdate(composite.id, listOf(a.id))
        assertEquals(1, preview.unlinkedQuestionCount)
        repo.updateCompositeSubject(composite.id, "理综", listOf(a.id))
        val restored = QuizRepository(context)
        assertEquals(listOf(a.id), restored.compositeSubjects.single().basicSubjectIds)
        assertTrue(restored.noteFor(q.id).blocks.isEmpty())
        assertEquals(1, restored.knowledge.size)
    }
    @Test fun failedCompositeUpdatesAndDeletionKeepVisibleAndSavedCatalog() {
        val a = repo.createBasicSubject("数学"); val b = repo.createBasicSubject("物理")
        val composite = repo.createCompositeSubject("综合", listOf(a.id, b.id))
        val (failing, _) = failingRepo()
        val before = failing.compositeSubjects.toList()
        failing.dbStore.failNextCommitForTest = true
        assertTrue(runCatching { failing.updateCompositeSubject(composite.id, "未保存名称", listOf(a.id)) }.isFailure)
        assertEquals(before, failing.compositeSubjects.toList()); assertEquals(before, QuizRepository(context).compositeSubjects.toList())
        failing.dbStore.failNextCommitForTest = true
        assertTrue(runCatching { failing.deleteSubject(composite.id) }.isFailure)
        assertEquals(before, failing.compositeSubjects.toList()); assertEquals(before, QuizRepository(context).compositeSubjects.toList())
    }
    @Test fun chapterBankRejectsNewKnowledgePlacedInAnotherChapterBeforePublishing() {
        val (subject, section) = base()
        val other = repo.fixtureSection(section.libraryId, "另一章")
        val bank = repo.createBank("本章习题", subject.id, section.chapterId)
        val q = question()
        val note = QuestionNote(q.id, listOf(newBlock(other)))
        assertTrue(runCatching { repo.saveQuestionWithNote(bank.id, q, note, true) }.isFailure)
        assertTrue(repo.knowledge.isEmpty()); assertTrue(repo.regularBanks.single().questions.isEmpty())
        assertTrue(QuizRepository(context).knowledge.isEmpty())
    }
}
