package com.yiqiu.subjectivequiz.state

import android.content.Context
import android.content.SharedPreferences
import com.yiqiu.subjectivequiz.model.*
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

enum class KnowledgeSaveAction { STAY, RETURN, NEXT }

data class KnowledgeEditorDraft(val id: String = UUID.randomUUID().toString(), val title: String = "", val text: String = "",
    val kind: NoteBlockKind = NoteBlockKind.MARKDOWN, val images: List<QuestionImage> = emptyList(),
    val libraryId: String? = null, val sectionId: String? = null, val origin: String = "HOME", val contentBlocks: List<KnowledgeContentBlock> = emptyList(),
    val prerequisiteIds: List<String> = emptyList(), val parentKnowledgeId: String? = null, val baseRevision: Int? = null,
    val scrollOffset: Int = 0, val previewBlockIds: Set<String> = emptySet(), val updatedAt: Long = System.currentTimeMillis(), val returnToDraftId: String? = null, val editorMode:Boolean=false) {
    fun complete() = libraryId != null && sectionId != null && title.isNotBlank() &&
        if (contentBlocks.isNotEmpty()) contentBlocks.all { it.hasContent() } else if (kind == NoteBlockKind.IMAGES) images.isNotEmpty() else text.isNotBlank()
    fun blank() = title.isBlank() && text.isBlank() && images.isEmpty() && contentBlocks.all { it.text.isBlank() && it.images.isEmpty() } && prerequisiteIds.isEmpty()
    companion object {
        fun from(entry: KnowledgeEntry, parentId: String? = null) = KnowledgeEditorDraft(id = entry.id, title = entry.title, text = entry.markdown,
            kind = entry.kind, images = entry.images, libraryId = entry.libraryId, sectionId = entry.sectionId, origin = "LIBRARY:${entry.libraryId}",
            contentBlocks = entry.contentBlocks, prerequisiteIds = entry.prerequisiteIds, parentKnowledgeId = parentId, baseRevision = entry.revision)
    }
}

class KnowledgeDraftStore(context: Context) {
    private val prefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
    companion object {
        const val MAP = "knowledge_editor_drafts"
        const val STACK = "knowledge_editor_stack"
        const val ACTIVE = "knowledge_editor_active"
        fun encode(value: KnowledgeEditorDraft) = JSONObject().put("id",value.id).put("title",value.title).put("text",value.text).put("kind",value.kind.name)
            .put("images",QuestionJsonCodec.contentToJson(QuestionContent.Images(value.images)).getJSONArray("images"))
            .put("contentBlocks",KnowledgeContentCodec.encode(value.contentBlocks)).put("libraryId",value.libraryId ?: JSONObject.NULL)
            .put("sectionId",value.sectionId ?: JSONObject.NULL).put("origin",value.origin).put("prerequisiteIds",JSONArray(value.prerequisiteIds))
            .put("parentKnowledgeId",value.parentKnowledgeId ?: JSONObject.NULL).put("baseRevision",value.baseRevision ?: JSONObject.NULL)
            .put("editorMode",value.editorMode).put("scrollOffset",value.scrollOffset).put("previewBlockIds",JSONArray(value.previewBlockIds.toList())).put("updatedAt",value.updatedAt).put("returnToDraftId",value.returnToDraftId ?: JSONObject.NULL)
        fun decode(j: JSONObject):KnowledgeEditorDraft {
            listOf("prerequisiteIds","previewBlockIds","contentBlocks","images").forEach { key -> require(!j.has(key) || j.get(key) is JSONArray) { "知识草稿数组格式无效：$key" } }
            require(j.getString("id").isNotBlank()) { "知识草稿标识无效" }
            require(!j.has("baseRevision") || j.isNull("baseRevision") || j.getInt("baseRevision") >= 1) { "知识草稿版本无效" }
            return KnowledgeEditorDraft(id=j.getString("id"),title=j.getString("title"),text=j.getString("text"),kind=NoteBlockKind.valueOf(j.getString("kind")),
            images=QuestionJsonCodec.parseImages(j.optJSONArray("images")),libraryId=j.optional("libraryId"),sectionId=j.optional("sectionId"),origin=j.optString("origin","HOME"),
            contentBlocks=KnowledgeContentCodec.decode(j.optJSONArray("contentBlocks")),prerequisiteIds=KnowledgePrerequisites.ids(j.optJSONArray("prerequisiteIds")),
            parentKnowledgeId=j.optional("parentKnowledgeId"),baseRevision=if(j.isNull("baseRevision") || !j.has("baseRevision")) null else j.getInt("baseRevision"),
            scrollOffset=j.optInt("scrollOffset",0).coerceAtLeast(0),previewBlockIds=KnowledgePrerequisites.ids(j.optJSONArray("previewBlockIds")).toSet(),updatedAt=j.optLong("updatedAt",0),returnToDraftId=j.optional("returnToDraftId"),editorMode=j.optBoolean("editorMode",false))
        }
        private fun JSONObject.optional(key:String) = optString(key).takeUnless { it.isBlank() || it == "null" }
        fun stage(edit: SharedPreferences.Editor, drafts: Map<String,KnowledgeEditorDraft>, stack: List<String>, active: String? = stack.lastOrNull(), activate: Boolean = true): SharedPreferences.Editor {
            val map=JSONObject(); drafts.forEach { (id,value) -> map.put(id,encode(value)) }
            edit.putString(MAP,map.toString()).putString(STACK,JSONArray(stack).toString()).remove("knowledge_editor_draft")
            if(active == null) edit.remove(ACTIVE) else edit.putString(ACTIVE,active)
            if(activate) edit.putString("active_learning_editor",if(stack.isEmpty()) "NONE" else "KNOWLEDGE")
            return edit
        }
    }
    init {
        val legacy=prefs.getString("knowledge_editor_draft",null)
        if(legacy != null) {
            val old=decode(JSONObject(legacy)); val map=all().toMutableMap().apply { putIfAbsent(old.id,old) }
            check(navigate(map,if(activeType()=="KNOWLEDGE") listOf(old.id) else emptyList(),old.id,activate=false)) { "旧知识草稿迁移失败" }
        }
    }
    private fun navigate(drafts:Map<String,KnowledgeEditorDraft>,history:List<String>,active:String?=history.lastOrNull(),activate:Boolean=true):Boolean {
        val keys=listOf(MAP,STACK,ACTIVE,"knowledge_editor_draft","active_learning_editor")
        val before=keys.associateWith { prefs.getString(it,null) }
        if(stage(prefs.edit(),drafts,history,active,activate).commit()) return true
        val rollback=prefs.edit();before.forEach { (key,value)->if(value==null) rollback.remove(key) else rollback.putString(key,value) };rollback.commit()
        return false
    }
    fun all(): Map<String,KnowledgeEditorDraft> = JSONObject(prefs.getString(MAP,"{}").orEmpty()).let { j -> j.keys().asSequence().associateWith { decode(j.getJSONObject(it)) } }
    fun stack(): List<String> = KnowledgePrerequisites.ids(JSONArray(prefs.getString(STACK,"[]").orEmpty()))
    fun read(id: String? = null): KnowledgeEditorDraft? = all()[id ?: stack().lastOrNull() ?: prefs.getString(ACTIVE,null)]
    fun inSection(sectionId:String) = all().values.filter { it.sectionId==sectionId && it.parentKnowledgeId==null && it.baseRevision==null }.maxByOrNull { it.updatedAt }
    fun children(id:String) = all().values.filter { it.parentKnowledgeId==id }.sortedBy { it.updatedAt }
    fun write(value: KnowledgeEditorDraft, activate: Boolean = true): Boolean {
        val map=all().toMutableMap().apply { put(value.id,value) }
        val history=stack().let { if(activate && (it.isEmpty() || value.id !in it)) listOf(value.id) else it }
        return stage(prefs.edit(),map,history,if(activate) history.lastOrNull() ?: value.id else prefs.getString(ACTIVE,null),activate).commit()
    }
    fun openRoot(value:KnowledgeEditorDraft): Boolean = navigate(all().toMutableMap().apply { put(value.id,value) },listOf(value.id))
    fun push(value:KnowledgeEditorDraft): Boolean {
        require(value.id !in stack()) { "不能循环打开母知识点" }
        return navigate(all().toMutableMap().apply { put(value.id,value) },stack()+value.id)
    }
    fun replaceCurrent(value:KnowledgeEditorDraft):Boolean {
        val old=stack().lastOrNull() ?: return false
        if(value.id in stack().dropLast(1))return false
        val map=all().toMutableMap();map.remove(old);map[value.id]=value
        map.values.filter {it.parentKnowledgeId==old || it.returnToDraftId==old}.forEach {d->map[d.id]=d.copy(parentKnowledgeId=if(d.parentKnowledgeId==old)value.id else d.parentKnowledgeId,returnToDraftId=if(d.returnToDraftId==old)value.id else d.returnToDraftId)}
        return navigate(map,stack().dropLast(1)+value.id)
    }
    fun pop(drop:Boolean=false): Boolean {
        val history=stack(); val id=history.lastOrNull(); val map=all().toMutableMap()
        if(drop) map.remove(id)
        return navigate(map,history.dropLast(1),history.dropLast(1).lastOrNull() ?: id)
    }
    fun deactivate(): Boolean = prefs.edit().putString("active_learning_editor","NONE").commit()
    fun clearAll() { check(prefs.edit().remove(MAP).remove(STACK).remove(ACTIVE).remove("knowledge_editor_draft").putString("active_learning_editor","NONE").commit()) }
    fun lastLibrary() = prefs.getString("knowledge_last_library",null)
    fun setLastLibrary(id:String) { prefs.edit().putString("knowledge_last_library",id).apply() }
    fun activeType() = prefs.getString("active_learning_editor",null)
    fun discard(id:String):Boolean {
        val map=all().toMutableMap();map.remove(id)
        map.values.filter { it.parentKnowledgeId==id || it.returnToDraftId==id }.forEach { map[it.id]=it.copy(parentKnowledgeId=it.parentKnowledgeId.takeUnless { p->p==id },returnToDraftId=it.returnToDraftId.takeUnless { p->p==id }) }
        return navigate(map,stack().filterNot { it==id })
    }
    /** Explicit abandonment removes the unfinished branch, never canonical knowledge. */
    fun discardBranch(id:String):Boolean {
        val map=all().toMutableMap();val removed=mutableSetOf(id)
        do {val before=removed.size;map.values.filter {it.parentKnowledgeId in removed || it.returnToDraftId in removed}.forEach {removed.add(it.id)}}while(removed.size!=before)
        removed.forEach {map.remove(it)}
        return navigate(map,stack().filterNot {it in removed})
    }
    fun rewriteReferences(edit: SharedPreferences.Editor, live:Set<String>, redirects:Map<String,String> = emptyMap()) {
        fun resolved(id:String):String? = (redirects[id] ?: id).takeIf { it in live }
        val drafts=all()
        val map=drafts.mapValues { (_,d) -> d.copy(prerequisiteIds=d.prerequisiteIds.mapNotNull(::resolved).distinct(),
            parentKnowledgeId=d.parentKnowledgeId?.let { if(it in drafts) it else resolved(it) }) }
        stage(edit,map,stack(),prefs.getString(ACTIVE,null),activate=false)
    }

    data class CascadeDraftResult(
        val removedCount: Int,
        val candidateImagePaths: Set<String>,
        val drafts: Map<String, KnowledgeEditorDraft>,
        val stack: List<String>,
        val active: String?,
        val clearActiveEditor: Boolean,
        val clearLastLibrary: Boolean
    )

    /** Purely computes post-cascade knowledge drafts, stack, and image candidates without mutating prefs. */
    fun planCascadePrune(
        deletedLibraryIds: Set<String>,
        deletedSectionIds: Set<String>,
        survivingEntryLibraryById: Map<String, String>
    ): CascadeDraftResult {
        val current = all()
        val kept = linkedMapOf<String, KnowledgeEditorDraft>()
        val removedImages = linkedSetOf<String>()
        var removedCount = 0
        current.forEach { (id, draft) ->
            val inDeletedContainer = (draft.libraryId != null && draft.libraryId in deletedLibraryIds) ||
                (draft.sectionId != null && draft.sectionId in deletedSectionIds)
            if (inDeletedContainer) {
                removedCount++
                draft.images.forEach { img -> removedImages += img.localPath; img.originalPath?.let(removedImages::add) }
                draft.contentBlocks.forEach { block -> block.images.forEach { img -> removedImages += img.localPath; img.originalPath?.let(removedImages::add) } }
            } else kept[id] = draft
        }
        val cleaned = kept.mapValues { (_, d) ->
            val parent = d.parentKnowledgeId?.takeIf { p ->
                p != d.id && ((p in kept && kept[p]?.libraryId == d.libraryId) ||
                    (p in survivingEntryLibraryById && survivingEntryLibraryById[p] == d.libraryId))
            }
            val ret = d.returnToDraftId?.takeIf { r -> r != d.id && r in kept }
            val prereqs = d.prerequisiteIds.filter { pid ->
                pid != d.id && survivingEntryLibraryById[pid] == d.libraryId
            }.distinct()
            d.copy(parentKnowledgeId = parent, returnToDraftId = ret, prerequisiteIds = prereqs)
        }
        val filteredStack = stack().filter { it in cleaned }
        val repairedStack = mutableListOf<String>()
        filteredStack.forEach { id ->
            val prev = repairedStack.lastOrNull()
            val item = cleaned.getValue(id)
            if (prev == null || item.parentKnowledgeId == prev || item.returnToDraftId == prev) {
                repairedStack += id
            } else {
                repairedStack.clear()
                repairedStack += id
            }
        }
        val prevActive = prefs.getString(ACTIVE, null)
        val nextActive = prevActive?.takeIf { it in cleaned } ?: repairedStack.lastOrNull()
        val clearEditor = repairedStack.isEmpty() && activeType() == "KNOWLEDGE"
        val clearLast = lastLibrary()?.let { it in deletedLibraryIds } == true
        return CascadeDraftResult(removedCount, removedImages, cleaned, repairedStack, nextActive, clearEditor, clearLast)
    }

    fun applyCascadePrune(edit: SharedPreferences.Editor, plan: CascadeDraftResult) {
        stage(edit, plan.drafts, plan.stack, plan.active, activate = false)
        if (plan.clearActiveEditor) edit.putString("active_learning_editor", "NONE")
        if (plan.clearLastLibrary) edit.remove("knowledge_last_library")
    }
}
