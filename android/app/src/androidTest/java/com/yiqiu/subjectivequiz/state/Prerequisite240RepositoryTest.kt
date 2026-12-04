package com.yiqiu.subjectivequiz.state
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.testfixture.fixtureSection
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.json.JSONObject
import java.io.File
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class Prerequisite240RepositoryTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var repo:QuizRepository
    private lateinit var store:KnowledgeDraftStore
    private lateinit var section:SubjectSection
    private lateinit var other:SubjectSection
    @Before fun setup() {
        check(context.packageName.endsWith(".qa"))
        context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE).edit().clear().commit()
        repo=QuizRepository(context)
        val subject=repo.createBasicSubject("数学")
        section=repo.fixtureSection(subjectKnowledgeLibraryId(subject.id),"第一章")
        other=repo.fixtureSection(section.libraryId,"第二章")
        store=KnowledgeDraftStore(context)
    }
    private fun draft(title:String,at:SubjectSection=section,parent:String?=null)=KnowledgeEditorDraft(title=title,text="$title 正文",libraryId=at.libraryId,sectionId=at.id,parentKnowledgeId=parent)
    private fun save(value:KnowledgeEditorDraft):KnowledgeEntry { assertTrue(store.openRoot(value));return repo.commitKnowledgeDraft(value.id,KnowledgeSaveAction.RETURN) }
    @Test fun legacyDraftMigratesOnceWithoutLosingContentOrActivation() {
        val old=draft("旧草稿").copy(contentBlocks=listOf(KnowledgeContentBlock("one",text="Markdown一"),KnowledgeContentBlock("two",text="Markdown二")))
        val prefs=context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE)
        val json=KnowledgeDraftStore.encode(old);json.remove("prerequisiteIds");json.remove("updatedAt")
        prefs.edit().putString("knowledge_editor_draft",json.toString()).putString("active_learning_editor","KNOWLEDGE").commit()
        val migrated=KnowledgeDraftStore(context)
        assertEquals(old.id,migrated.read()!!.id);assertEquals(old.contentBlocks,migrated.read()!!.contentBlocks)
        assertFalse(prefs.contains("knowledge_editor_draft"));val before=prefs.all.toMap()
        KnowledgeDraftStore(context);assertEquals(before,prefs.all)
    }
    @Test fun nestedSaveReturnsToMotherAndCountsEachKnowledgeOnlyOnce() {
        val mother=draft("母知识").copy(scrollOffset=231,previewBlockIds=setOf("legacy"))
        assertTrue(store.openRoot(mother))
        val child=draft("前置",other,mother.id);assertTrue(store.push(child))
        val grand=draft("更前置",section,child.id);assertTrue(store.push(grand))
        val recovered=KnowledgeDraftStore(context)
        assertEquals(listOf(mother.id,child.id,grand.id),recovered.stack())
        repo.commitKnowledgeDraft(grand.id,KnowledgeSaveAction.RETURN)
        assertEquals(child.id,store.read()!!.id);assertEquals(listOf(grand.id),store.read()!!.prerequisiteIds)
        repo.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)
        val parent=store.read()!!;assertEquals(mother.id,parent.id);assertEquals(231,parent.scrollOffset);assertEquals(mother.previewBlockIds,parent.previewBlockIds)
        assertEquals(listOf(child.id),parent.prerequisiteIds)
        repo.commitKnowledgeDraft(mother.id);repo.commitKnowledgeDraft(mother.id)
        val reloaded=QuizRepository(context)
        assertEquals(3,reloaded.knowledge.size)
        assertEquals(listOf(child.id),reloaded.knowledge.first { it.id==mother.id }.prerequisiteIds)
        assertEquals(other.id,reloaded.knowledge.first { it.id==child.id }.sectionId)
        assertEquals(3,reloaded.activities.count { it.kind=="knowledge_entry" })
    }
    @Test fun incompleteChildDoesNotBlockMotherAndResumesAfterMotherSave() {
        val mother=draft("母");store.openRoot(mother)
        val child=draft("未完成",other,mother.id).copy(text="");store.push(child);assertTrue(store.pop())
        repo.commitKnowledgeDraft(mother.id,KnowledgeSaveAction.RETURN)
        assertTrue(repo.knowledge.single().prerequisiteIds.isEmpty());assertEquals(child.id,store.children(mother.id).single().id)
        store.openRoot(KnowledgeEditorDraft.from(repo.knowledge.single()));store.push(child.copy(text="补全正文"))
        repo.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)
        assertTrue(repo.knowledge.first { it.id==mother.id }.prerequisiteIds.isEmpty())
        repo.commitKnowledgeDraft(mother.id,KnowledgeSaveAction.RETURN)
        assertEquals(listOf(child.id),repo.knowledge.first { it.id==mother.id }.prerequisiteIds)
    }
    @Test fun invalidOrConflictingSaveDoesNotAdvanceStackOrPublishChild() {
        val existing=save(draft("已存在"));val mother=draft("母");store.openRoot(mother)
        val child=draft("已存在",other,mother.id);store.push(child)
        val before=store.all();val stack=store.stack()
        assertTrue(runCatching { repo.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN) }.isFailure)
        assertEquals(before,store.all());assertEquals(stack,store.stack());assertEquals(1,repo.knowledge.size)
        store.pop(true);val edit=KnowledgeEditorDraft.from(existing);store.openRoot(edit)
        repo.saveKnowledge(existing.copy(markdown="其他窗口改动"))
        assertTrue(runCatching {repo.commitKnowledgeDraft(edit.id,KnowledgeSaveAction.RETURN)}.exceptionOrNull() is KnowledgeConflict)
        assertEquals(edit.id,store.stack().single())
    }
    @Test fun deleteAndMergeMaintainReferencesWithoutCycles() {
        val c=save(draft("丙"));val b=save(draft("乙").copy(prerequisiteIds=listOf(c.id)));val a=save(draft("甲").copy(prerequisiteIds=listOf(b.id)))
        assertTrue(runCatching {repo.mergeKnowledge(c.id,a.id)}.isFailure)
        assertEquals(3,repo.knowledge.size)
        val pending=draft("草稿").copy(prerequisiteIds=listOf(b.id));store.openRoot(pending)
        repo.deleteKnowledge(b.id)
        assertTrue(repo.knowledge.first {it.id==a.id}.prerequisiteIds.isEmpty());assertTrue(store.read(pending.id)!!.prerequisiteIds.isEmpty())
        assertTrue(repo.knowledge.any {it.id==c.id})
    }
    @Test fun abandoningMotherKeepsSavedChildrenAndDetachedIncompleteDrafts() {
        val mother=draft("母");store.openRoot(mother)
        val child=draft("保存的前置",other,mother.id);store.push(child);repo.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)
        val pending=draft("未完成",section,mother.id).copy(text="");store.push(pending);store.pop()
        store.discard(mother.id)
        assertTrue(repo.knowledge.any {it.id==child.id});assertNull(store.read(pending.id)!!.parentKnowledgeId)
        assertNull(store.read(mother.id))
    }
    @Test fun backupRestoresNestedDraftsImagesAndStack() {
        val image=File(context.filesDir,StorageNames.ASSETS+"/nested240.png").apply {parentFile!!.mkdirs()}
        val bitmap=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888)
        image.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        val blocks=listOf(KnowledgeContentBlock("md",text="定义"),KnowledgeContentBlock("image",NoteBlockKind.IMAGES,images=listOf(QuestionImage(localPath=image.path))))
        val mother=draft("图文母").copy(contentBlocks=blocks,text=blocks.markdownText(),images=blocks.allImages())
        store.openRoot(mother);val child=draft("子",other,mother.id);store.push(child)
        val bytes=ByteArrayOutputStream().also(repo::exportBackup).toByteArray();repo.importBackup(bytes.inputStream())
        val recovered=KnowledgeDraftStore(context)
        assertEquals(listOf(mother.id,child.id),recovered.stack())
        val restored=recovered.read(mother.id)!!
        assertEquals(listOf("md","image"),restored.contentBlocks.map {it.id});assertTrue(File(restored.contentBlocks[1].images.single().localPath).isFile)
    }
    @Test fun mergePreservesOutgoingPrerequisitesAndDropsInternalEdges() {
        val c=save(draft("丙"));val b=save(draft("乙").copy(prerequisiteIds=listOf(c.id)));val a=save(draft("甲"))
        repo.mergeKnowledge(b.id,a.id)
        assertEquals(listOf(c.id),repo.knowledge.first {it.id==a.id}.prerequisiteIds)
        repo.mergeKnowledge(a.id,c.id)
        assertEquals(1,repo.knowledge.size);assertTrue(repo.knowledge.single().prerequisiteIds.isEmpty())
    }
    @Test fun deletingMotherDetachesPendingDraftAndDeletedEditCannotResurrectIt() {
        val mother=save(draft("母"));val pending=draft("未完成",other,mother.id).copy(text="")
        store.openRoot(pending);store.deactivate();repo.deleteKnowledge(mother.id)
        assertNull(store.read(pending.id)!!.parentKnowledgeId)
        val bytes=ByteArrayOutputStream().also(repo::exportBackup).toByteArray();repo.importBackup(bytes.inputStream())
        store.openRoot(KnowledgeEditorDraft.from(mother))
        assertTrue(runCatching {repo.commitKnowledgeDraft(mother.id)}.exceptionOrNull() is KnowledgeConflict)
        assertTrue(repo.knowledge.isEmpty())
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
                override fun commit(): Boolean = if (failNextCommit) { failNextCommit = false; editor.commit(); false } else editor.commit()
            }
        }
    }

    @Test fun failedAtomicSaveRollsBackEvenWhenPreferencesPublishBeforeReportingFailure() {
        val mother=draft("母");store.openRoot(mother);val child=draft("前置",other,mother.id);store.push(child)
        val prefs=FailingPreferences(context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE))
        val wrapped=object:ContextWrapper(context) {override fun getSharedPreferences(name:String,mode:Int):SharedPreferences=if(name==StorageNames.PREFS)prefs else super.getSharedPreferences(name,mode)}
        val failing=QuizRepository(wrapped);val before=prefs.all.toMap();prefs.failNextCommit=true
        assertTrue(runCatching {failing.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)}.isFailure)
        assertEquals(before,prefs.all);assertTrue(failing.knowledge.isEmpty());assertEquals(listOf(mother.id,child.id),store.stack())
        failing.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)
        assertEquals(listOf(child.id),store.read()!!.prerequisiteIds);assertEquals(1,failing.activities.count {it.kind=="knowledge_entry"})
        assertTrue(runCatching {failing.commitKnowledgeDraft(child.id,KnowledgeSaveAction.RETURN)}.isFailure)
        assertEquals(1,failing.knowledge.size)
    }
    @Test fun malformedNestedBackupsCannotReplaceCurrentState() {
        val mother=draft("母");store.openRoot(mother);val child=draft("子",other,mother.id);store.push(child)
        val backup=ByteArrayOutputStream().also(repo::exportBackup).toByteArray()
        fun manifest()=java.util.zip.ZipInputStream(backup.inputStream()).use {zip ->
            var result:JSONObject?=null
            while(true) {val entry=zip.nextEntry ?: break;if(entry.name=="backup.json")result=JSONObject(String(zip.readBytes(),Charsets.UTF_8))}
            result!!
        }
        fun archive(root:JSONObject)=ByteArrayOutputStream().also { out -> java.util.zip.ZipOutputStream(out).use {zip ->zip.putNextEntry(java.util.zip.ZipEntry("backup.json"));zip.write(root.toString().toByteArray());zip.closeEntry()} }.toByteArray()
        val before=context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE).all.toMap()
        val invalid=listOf<(JSONObject)->Unit>(
            {m->m.getJSONObject("state").getJSONObject(KnowledgeDraftStore.MAP).getJSONObject("value").getJSONObject(child.id).put("parentKnowledgeId",child.id)},
            {m->m.getJSONObject("state").getJSONObject(KnowledgeDraftStore.MAP).getJSONObject("value").getJSONObject(child.id).put("prerequisiteIds","invalid")},
            {m->m.getJSONObject("state").getJSONObject(KnowledgeDraftStore.STACK).put("value",org.json.JSONArray(listOf(child.id,mother.id)))}
        )
        invalid.forEach {mutate ->val root=manifest();mutate(root);assertTrue(runCatching {repo.importBackup(archive(root).inputStream())}.isFailure);assertEquals(before,context.getSharedPreferences(StorageNames.PREFS,Context.MODE_PRIVATE).all)}
    }

}
