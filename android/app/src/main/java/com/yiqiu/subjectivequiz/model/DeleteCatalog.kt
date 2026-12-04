package com.yiqiu.subjectivequiz.model

sealed class DeleteTarget {
    data class Subject(val id: String) : DeleteTarget()
    data class Chapter(val id: String) : DeleteTarget()
    data class Section(val id: String) : DeleteTarget()
    data class Bank(val id: String) : DeleteTarget()
    data class Question(val bankId: String, val questionId: String) : DeleteTarget()
    data class Knowledge(val id: String) : DeleteTarget()
}

data class DeleteImpact(
    val targetTitle: String,
    val targetKindLabel: String,
    val isCompositeSubject: Boolean = false,
    val chapterCount: Int = 0,
    val sectionCount: Int = 0,
    val regularBankCount: Int = 0,
    val exampleBankCount: Int = 0,
    val questionCount: Int = 0,
    val exampleQuestionCount: Int = 0,
    val knowledgeCount: Int = 0,
    val draftCount: Int = 0,
    val unlinkedQuestionCount: Int = 0,
    val unlinkedPrerequisiteCount: Int = 0,
    val trimmedCompositeNames: List<String> = emptyList(),
    val deletedCompositeNames: List<String> = emptyList(),
    val requiresExtraConfirm: Boolean = false
) {
    val hasContent: Boolean
        get() = chapterCount > 0 || sectionCount > 0 || regularBankCount > 0 ||
            questionCount > 0 || knowledgeCount > 0 || draftCount > 0 ||
            deletedCompositeNames.isNotEmpty()
}

data class CompositeUpdateImpact(
    val removedSubjectNames: List<String> = emptyList(),
    val unlinkedQuestionCount: Int = 0,
    val affectedDraftCount: Int = 0
) {
    val hasUnlinks: Boolean get() = unlinkedQuestionCount > 0 || affectedDraftCount > 0
}
