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
@RunWith(AndroidJUnit4::class) class Knowledge251Test {
 private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
 private lateinit var repo:QuizRepository;private lateinit var section:SubjectSection;private lateinit var bank:QuizBank
 @Before fun setup(){check(context.packageName.endsWith(".qa"));context.getSharedPreferences(StorageNames.PREFS,0).edit().clear().commit();repo=QuizRepository(context);val subject=repo.createBasicSubject("数学");section=repo.fixtureSection(subjectKnowledgeLibraryId(subject.id),"定义");bank=repo.createBank("习题",subject.id,section.chapterId,section.id);EditorDraftStore(context).write(EditorDraft(bank.id,ref().question,QuestionNote("new-question")),true)}
 private fun point(t:String)=repo.createKnowledge(section.libraryId,t,"旧正文",sectionId=section.id)
 private fun ref(id:String="new-question")=QuestionRef(bank.id,bank.name,Question(id=id,number="1",prompt=QuestionContent.Markdown("题目"),answer=QuestionContent.Markdown("答案")))
 private fun block(t:String)=NoteBlock(kind=NoteBlockKind.MARKDOWN,title=t,text="保留新正文",destinationLibraryId=section.libraryId,destinationSectionId=section.id)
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



 @Test fun savesAllPagesAndDiscardsOnlyInvalidNewPages(){
  val old=point("已有关联");val changed=old.toBlock().copy(title="已更新",text="修改正文")
  val first=block("新知识一");val second=block("新知识二")
  val invalid=block("").copy(text="没有名称不保存")
  val mixed=block("缺少图片").withContent(listOf(KnowledgeContentBlock(text="完整块"),KnowledgeContentBlock(kind=NoteBlockKind.IMAGES)))
  val input=QuestionNote("new-question",listOf(changed,first,second,invalid,mixed))
  val saved=repo.saveKnowledgePages(ref(),input)
  assertEquals(listOf("已更新","新知识一","新知识二"),saved.blocks.map {it.title})
  assertTrue(saved.blocks.all {it.knowledgeId!=null && !it.syncConflict});assertTrue(repo.regularBanks.single().questions.isEmpty())
  assertEquals(3,repo.knowledge.size);assertEquals(3,repo.activities.count {it.kind=="knowledge_entry"})
  repo.saveKnowledgePages(ref(),saved);assertEquals(3,repo.activities.count {it.kind=="knowledge_entry"});assertEquals(saved.blocks.map {it.knowledgeRevision},NoteDraftStore(context).read(saved.questionId)!!.blocks.map {it.knowledgeRevision})
 }
 @Test fun savingSavedQuestionPreservesPageOrderAndUnlinksDiscardedPages(){
  val first=point("第一条");val second=point("第二条");val q=ref("saved");repo.saveQuestionWithNote(bank.id,q.question,QuestionNote(q.question.id,listOf(first.toBlock(),second.toBlock())),true)
  val input=repo.noteFor(q.question.id);val updated=input.copy(blocks=listOf(input.blocks[1].copy(text="第二条修改"),block("新增"),input.blocks[0].copy(text="第一条修改"),block("").copy(text="")))
  val saved=repo.saveKnowledgePages(q,updated)
  assertEquals(listOf("第二条","新增","第一条"),repo.noteFor(q.question.id).blocks.map {it.title});assertEquals(saved.blocks.map {it.id},repo.noteFor(q.question.id).blocks.map {it.id})
  assertEquals("第一条修改",repo.knowledge.first {it.id==first.id}.markdown)
 }
 @Test fun invalidExistingEditsCannotBeSilentlyDiscarded(){val old=point("旧");val input=QuestionNote("new-question",listOf(block("应回滚"),old.toBlock().copy(title="")));val before=repo.knowledge.toList();assertTrue(runCatching {repo.saveKnowledgePages(ref(),input)}.isFailure);assertEquals(before,repo.knowledge.toList())}
 @Test fun duplicateNamesAbortWholeBatchAndPreserveDraftInput(){val input=QuestionNote("new-question",listOf(block("同名"),block("同名")));NoteDraftStore(context).write(input);assertTrue(runCatching {repo.saveKnowledgePages(ref(),input)}.isFailure);assertTrue(repo.knowledge.isEmpty());assertEquals(input,NoteDraftStore(context).read(input.questionId))}
 @Test fun allEmptyNewPagesSaveAsEmptyNote(){val saved=repo.saveKnowledgePages(ref(),QuestionNote("new-question",listOf(block("").copy(text=""))));assertTrue(saved.blocks.isEmpty());assertTrue(repo.knowledge.isEmpty());assertTrue(repo.activities.none {it.kind=="knowledge_entry"})}
 @Test fun batchWriteFailureRollsBackEveryPageAndAllowsRetry(){val input=QuestionNote("new-question",listOf(block("一"),block("二")));NoteDraftStore(context).write(input);val prefs=FailingPreferences(context.getSharedPreferences(StorageNames.PREFS,0));val wrapped=object:ContextWrapper(context){override fun getSharedPreferences(name:String,mode:Int)=if(name==StorageNames.PREFS)prefs else super.getSharedPreferences(name,mode)};val failing=QuizRepository(wrapped);val before=prefs.all.toMap();prefs.failNextCommit=true;assertTrue(runCatching {failing.saveKnowledgePages(ref(),input)}.isFailure);assertEquals(before,prefs.all);assertTrue(failing.knowledge.isEmpty());failing.saveKnowledgePages(ref(),input);assertEquals(2,failing.knowledge.size);assertEquals(2,failing.activities.count {it.kind=="knowledge_entry"})}

}