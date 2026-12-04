package com.yiqiu.subjectivequiz.testfixture

import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository

/** Source-compatible fixture helpers; every owned knowledge location is a real v13 leaf. */
fun QuizRepository.fixtureSection(libraryId: String, title: String = "测试章节"): SubjectSection {
    val chapter = createChapter(libraryId, ((subjectChapters.filter { it.libraryId == libraryId }.maxOfOrNull { it.order } ?: -1) + 1).toString(), title)
    return createSection(chapter.id, "${chapter.number}.1", title)
}
fun QuizRepository.fixtureBank(name: String, subjectId: String? = null): QuizBank {
    val id = subjectId ?: basicSubjects.firstOrNull()?.id ?: createBasicSubject("测试科目").id
    if (isComposite(id)) return createBank(name, id)
    val library = subjectKnowledgeLibraryId(id)
    val section = knowledgeSections.firstOrNull { it.libraryId == library } ?: fixtureSection(library)
    return createBank(name, id, section.chapterId, section.id)
}
fun QuizRepository.fixtureLibrary(name: String, subjectId: String? = null): KnowledgeLibrary {
    val id = subjectId ?: createBasicSubject(name).id
    val lib = knowledgeLibraries.first { it.subjectId == id }
    if (knowledgeSections.none { it.libraryId == lib.id }) fixtureSection(lib.id)
    return lib
}
fun QuizRepository.fixtureKnowledge(libraryId: String, title: String, markdown: String,
    kind: NoteBlockKind = NoteBlockKind.MARKDOWN, images: List<QuestionImage> = emptyList(), chapterId: String? = null,
    id: String = java.util.UUID.randomUUID().toString()): KnowledgeEntry {
    val section = chapterId?.let { location -> knowledgeSections.firstOrNull { it.id == location }
        ?: knowledgeSections.firstOrNull { it.chapterId == location }
        ?: subjectChapters.firstOrNull { it.id == location }?.let { createSection(it.id, "${it.number}.1", "测试小节") } }
        ?: knowledgeSections.firstOrNull { it.libraryId == libraryId } ?: fixtureSection(libraryId)
    return createKnowledge(libraryId, title, markdown, kind, images, section.id, id)
}
