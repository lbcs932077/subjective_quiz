package com.yiqiu.subjectivequiz.state
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.*
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.image.ImageProcessor
import com.yiqiu.subjectivequiz.testfixture.fixtureSection
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.*
@RunWith(AndroidJUnit4::class) class Knowledge250Test {
 private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
 private lateinit var repo:QuizRepository;private lateinit var section:SubjectSection;private lateinit var bank:QuizBank
 @Before fun setup(){check(context.packageName.endsWith(".qa"));context.getSharedPreferences(StorageNames.PREFS,0).edit().clear().commit();repo=QuizRepository(context);val subject=repo.createBasicSubject("数学");section=repo.fixtureSection(subjectKnowledgeLibraryId(subject.id),"定义");bank=repo.createBank("习题",subject.id,section.chapterId,section.id);EditorDraftStore(context).write(EditorDraft(bank.id,ref().question,QuestionNote("new-question")),true)}
 private fun point(t:String)=repo.createKnowledge(section.libraryId,t,"旧正文",sectionId=section.id)
 private fun ref(id:String="new-question")=QuestionRef(bank.id,bank.name,Question(id=id,number="1",prompt=QuestionContent.Markdown("题目"),answer=QuestionContent.Markdown("答案")))
 private fun block(t:String)=NoteBlock(kind=NoteBlockKind.MARKDOWN,title=t,text="保留新正文",destinationLibraryId=section.libraryId,destinationSectionId=section.id)
 @Test fun currentPageSavesWithoutPublishingOtherIncompleteKnowledge(){val b=block("当前");val note=QuestionNote("new-question",listOf(b,block("").copy(text="")));val e=repo.saveKnowledgePage(ref(),note,b.id);assertEquals("保留新正文",e.markdown);assertTrue(repo.regularBanks.single().questions.isEmpty());assertEquals(1,repo.knowledge.size);assertEquals(2,NoteDraftStore(context).read(note.questionId)!!.blocks.size);assertTrue(NoteDraftStore(context).read(note.questionId)!!.blocks.last().knowledgeId==null)}
 @Test fun mergingIntoUnsavedPageMigratesRelationsFavoritesAndDirtyDrafts(){val old=point("重合知识");val q=ref("existing-question");repo.saveQuestionWithNote(bank.id,q.question,QuestionNote(q.question.id,listOf(old.toBlock())),true);repo.toggleKnowledgeFavorite(old.id)
  NoteDraftStore(context).write(QuestionNote(q.question.id,listOf(old.toBlock().copy(text="其他窗口尚未提交的修改"))))
  val b=block(old.title);val e=repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(b)),b.id,setOf(old.id),mapOf(old.id to old.revision))
  assertEquals("保留新正文",e.markdown);assertEquals(listOf(e.id),repo.noteFor(q.question.id).blocks.map {it.knowledgeId});assertTrue(repo.isKnowledgeFavorite(e.id));assertFalse(repo.knowledge.any {it.id==old.id})
  val dirty=NoteDraftStore(context).read(q.question.id)!!.blocks.single();assertEquals("其他窗口尚未提交的修改",dirty.text);assertTrue(dirty.syncConflict)
  val again=repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(e.toBlock(b.id))),b.id);assertEquals(e.id,again.id);assertEquals(2,repo.activities.count {it.kind=="knowledge_entry"})
 }
 @Test fun standaloneDraftCanAbsorbSameNamedEntryAndRemainEditable(){val old=point("同名");val d=KnowledgeEditorDraft(title="同名",text="当前输入",libraryId=section.libraryId,sectionId=section.id);val store=KnowledgeDraftStore(context);store.openRoot(d);val pending=KnowledgeEditorDraft(title="未完成前置",libraryId=section.libraryId,sectionId=section.id,parentKnowledgeId=old.id);store.write(pending,activate=false);repo.mergeIntoKnowledgeDraft(d.id,setOf(old.id),mapOf(old.id to old.revision));assertEquals("当前输入",repo.knowledge.single().markdown);assertEquals(d.id,store.read()!!.id);assertEquals(repo.knowledge.single().revision,store.read()!!.baseRevision);assertEquals(d.id,store.read(pending.id)!!.parentKnowledgeId);val bytes=ByteArrayOutputStream().also(repo::exportBackup).toByteArray();repo.importBackup(bytes.inputStream())}
 @Test fun staleSourcesCannotPartiallyPublishTarget(){val old=point("旧");val b=block("新");val before=repo.knowledge.toList();assertTrue(runCatching{repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(b)),b.id,setOf(old.id),mapOf(old.id to old.revision+1))}.isFailure);assertEquals(before,repo.knowledge.toList())}
 @Test fun preservedOriginalAndProcessedResultSurviveBackup(){val input=File(context.cacheDir,"source250.png");val bitmap=Bitmap.createBitmap(64,96,Bitmap.Config.ARGB_8888);Canvas(bitmap).drawColor(Color.BLUE);input.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
  val image=ImageProcessor.processAndSave(context,Uri.fromFile(input),ImageProcessor.fullFrameNormalized(),false,0,ScanFilter.ORIGINAL)
  assertArrayEquals(input.readBytes(),File(image.originalPath!!).readBytes());assertEquals(image.originalPath,image.localPath)
  val b=block("图片").withContent(listOf(KnowledgeContentBlock(kind=NoteBlockKind.IMAGES,images=listOf(image))))
  val e=repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(b)),b.id);assertTrue(repo.imageIsReferenced(image.originalPath!!))
  val backup=ByteArrayOutputStream().also(repo::exportBackup).toByteArray();repo.importBackup(backup.inputStream());val restored=repo.knowledge.first {it.id==e.id}.images.single();assertArrayEquals(input.readBytes(),File(restored.originalPath!!).readBytes())
 }    private class FailingPreferences(private val delegate: SharedPreferences) : SharedPreferences by delegate {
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


 @Test fun failedMergeRollsBackAllPublishedPreferences(){val old=point("旧知识");val b=block("新知识");val prefs=FailingPreferences(context.getSharedPreferences(StorageNames.PREFS,0));val wrapped=object:ContextWrapper(context){override fun getSharedPreferences(name:String,mode:Int):SharedPreferences=if(name==StorageNames.PREFS)prefs else super.getSharedPreferences(name,mode)};val failing=QuizRepository(wrapped);val before=prefs.all.toMap();prefs.failNextCommit=true;assertTrue(runCatching {failing.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(b)),b.id,setOf(old.id),mapOf(old.id to old.revision))}.isFailure);assertEquals(before,prefs.all);assertEquals(listOf(old.id),failing.knowledge.map {it.id});failing.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(b)),b.id,setOf(old.id),mapOf(old.id to old.revision));assertEquals("新知识",failing.knowledge.single().title)}

 @Test fun saveKnowledgePagePersistsEntryForNextPagePrerequisiteAndBlocksCycles(){
  val first=block("先修定义")
  val draftSecond=block("进阶性质").copy(text="")
  val initialNote=QuestionNote("new-question",listOf(first,draftSecond))
  val savedFirst=repo.saveKnowledgePage(ref(),initialNote,first.id)
  assertEquals(1,repo.knowledge.size)
  val readySecond=draftSecond.copy(text="依赖先修定义",prerequisiteIds=listOf(savedFirst.id))
  val savedSecond=repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(savedFirst.toBlock(first.id),readySecond)),readySecond.id)
  assertEquals(listOf(savedFirst.id),savedSecond.prerequisiteIds)
  assertEquals(listOf(savedFirst.id),repo.knowledge.first {it.id==savedSecond.id}.prerequisiteIds)
  val cyclicFirst=savedFirst.toBlock(first.id).copy(prerequisiteIds=listOf(savedSecond.id))
  assertTrue(runCatching {repo.saveKnowledgePage(ref(),QuestionNote("new-question",listOf(cyclicFirst,savedSecond.toBlock(readySecond.id))),cyclicFirst.id)}.isFailure)
  assertTrue(repo.knowledge.first {it.id==savedFirst.id}.prerequisiteIds.isEmpty())
 }

 @Test fun saveKnowledgePagePreservesOrderOnSavedQuestion(){
  val first=point("第一");val second=point("第二");val q=ref("saved-order")
  repo.saveQuestionWithNote(bank.id,q.question,QuestionNote(q.question.id,listOf(first.toBlock("b1"),second.toBlock("b2"))),true)
  val edited=repo.noteFor(q.question.id).let {n->n.copy(blocks=listOf(n.blocks[0].copy(text="更新第一"),n.blocks[1]))}
  repo.saveKnowledgePage(q,edited,"b1")
  assertEquals(listOf(first.id,second.id),repo.noteFor(q.question.id).blocks.map {it.knowledgeId})
 }

}
