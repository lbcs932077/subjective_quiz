package com.yiqiu.subjectivequiz.model

/** Every selection is represented by canonical section IDs, including composite paths. */
object KnowledgeReviewScope {
    private fun subjects(subjectId: String, basics: List<BasicSubject>, composites: List<CompositeSubject>): Set<String> =
        if (basics.any { it.id == subjectId }) setOf(subjectId) else composites.firstOrNull { it.id == subjectId }?.basicSubjectIds?.toSet().orEmpty()
    fun chaptersForSubject(subjectId: String, basics: List<BasicSubject>, composites: List<CompositeSubject>, chapters: List<SubjectChapter>): Set<String> =
        chapters.filter { it.basicSubjectId in subjects(subjectId, basics, composites) }.map { it.id }.toSet()
    fun sectionsForSubject(subjectId: String, basics: List<BasicSubject>, composites: List<CompositeSubject>, sections: List<SubjectSection>): Set<String> =
        sections.filter { it.basicSubjectId in subjects(subjectId, basics, composites) }.map { it.id }.toSet()
    fun sectionsForChapter(chapterId: String, sections: List<SubjectSection>): Set<String> = sections.filter { it.chapterId == chapterId }.map { it.id }.toSet()
    fun toggle(selected: Set<String>, descendants: Set<String>): Set<String> =
        if (descendants.isNotEmpty() && selected.containsAll(descendants)) selected - descendants else selected + descendants
    fun entries(selected: Set<String>, basics: List<BasicSubject>, chapters: List<SubjectChapter>, sections: List<SubjectSection>, knowledge: List<KnowledgeEntry>): List<KnowledgeEntry> {
        val subjectOrder = basics.mapIndexed { index, subject -> subject.id to index }.toMap()
        val chapterMap = chapters.associateBy { it.id }
        val sectionMap = sections.filter { it.id in selected }.associateBy { it.id }
        return knowledge.filter { entry -> sectionMap[entry.sectionId]?.let { it.basicSubjectId == entry.subjectId } == true }
            .distinctBy { it.id }.sortedWith(compareBy(
                { subjectOrder[it.subjectId] ?: Int.MAX_VALUE },
                { chapterMap[sectionMap[it.sectionId]?.chapterId]?.order ?: Int.MAX_VALUE },
                { sectionMap[it.sectionId]?.order ?: Int.MAX_VALUE },
                { it.sectionId.orEmpty() }, { it.order }, { it.createdAt }, { it.id }))
    }
}
