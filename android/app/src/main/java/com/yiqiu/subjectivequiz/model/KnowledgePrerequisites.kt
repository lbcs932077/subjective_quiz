package com.yiqiu.subjectivequiz.model
import org.json.JSONArray

object KnowledgePrerequisites {
    fun ids(array: JSONArray?): List<String> = if (array == null) emptyList() else (0 until array.length()).map {
        require(array.opt(it) is String && array.getString(it).isNotBlank()) { "前置知识标识无效" }; array.getString(it)
    }
    fun validate(entries: List<KnowledgeEntry>) {
        val live = entries.associateBy { it.id }
        entries.forEach { entry ->
            require(entry.prerequisiteIds.distinct().size == entry.prerequisiteIds.size) { "前置知识不能重复" }
            require(entry.prerequisiteIds.all { it != entry.id && live[it]?.libraryId == entry.libraryId }) { "前置知识必须是同科目中的其他有效知识点" }
        }
        val visited = mutableSetOf<String>(); val visiting = mutableSetOf<String>()
        // Iterative DFS supports deep graphs without growing the Java call stack.
        entries.forEach { root ->
            if (root.id !in visited) {
                val stack = java.util.ArrayDeque<Pair<String, Boolean>>(); stack.push(root.id to false)
                while (stack.isNotEmpty()) {
                    val (id, leaving) = stack.pop()
                    if (leaving) { visiting.remove(id); visited.add(id); continue }
                    if (id in visited) continue
                    require(visiting.add(id)) { "前置知识不能形成循环依赖" }
                    stack.push(id to true)
                    live.getValue(id).prerequisiteIds.asReversed().forEach { child ->
                        require(child !in visiting) { "前置知识不能形成循环依赖" }
                        if (child !in visited) stack.push(child to false)
                    }
                }
            }
        }
    }
    fun canLink(entries: List<KnowledgeEntry>, id: String, libraryId: String?, prerequisites: List<String>, target: String): Boolean {
        if (target == id || entries.none { it.id == target && it.libraryId == libraryId }) return false
        val candidate = entries.firstOrNull { it.id == id } ?: KnowledgeEntry(id = id, title = "草稿", markdown = "", libraryId = libraryId.orEmpty())
        return runCatching { validate(entries.filterNot { it.id == id } + candidate.copy(prerequisiteIds = (prerequisites + target).distinct())) }.isSuccess
    }
}
