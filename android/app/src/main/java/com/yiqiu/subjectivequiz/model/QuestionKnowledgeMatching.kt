package com.yiqiu.subjectivequiz.model

/** Ephemeral request identity; never serialized into questions, drafts or backups. */
data class QuestionMatchRequest(
    val question: Question,
    val subjectId: String?,
    val libraries: List<KnowledgeLibrary>,
    val candidates: List<KnowledgeEntry>,
    val imageDescription: String = ""
) {
    val promptText: String get() = question.prompt.markdownText().ifBlank {imageDescription}
    val answerText: String get() = question.answer.markdownText()
}

object QuestionKnowledgeMatching {
    fun request(question: Question, subjectId: String?, libraries: List<KnowledgeLibrary>,
        entries: List<KnowledgeEntry>, imageDescription: String = "", basicSubjectIds: Set<String> = setOfNotNull(subjectId)): QuestionMatchRequest {
        val included = linkedSetOf<String>()
        if (subjectId != null) libraries.filter { it.subjectId in basicSubjectIds }.forEach {
            included.addAll(KnowledgeLibraryGraph.includedIds(libraries, it.id))
        }
        val candidates = entries.filter { it.libraryId in included && it.title.isNotBlank() && !it.needsNaming &&
            (if (it.kind == NoteBlockKind.MARKDOWN) it.markdown.isNotBlank() else it.images.isNotEmpty()) }.distinctBy { it.id }
        return QuestionMatchRequest(question, subjectId, libraries.filter { it.id in included }, candidates, imageDescription)
    }
}
