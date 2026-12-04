package com.yiqiu.subjectivequiz.model

/**
 * Every section owns one pinned example bank. Its id is deterministic so old data can be
 * migrated and imported without creating duplicates.
 */
object ExampleBanks {
    const val NAME = "例题"
    private const val PREFIX = "example:"

    fun idFor(sectionId: String): String = PREFIX + sectionId

    fun bankFor(section: SubjectSection, id: String = idFor(section.id)): QuizBank = QuizBank(
        id = id,
        name = NAME,
        subjectId = section.basicSubjectId,
        chapterId = section.chapterId,
        sectionId = section.id,
        kind = BankKind.EXAMPLE
    )

    /**
     * Adds a missing example bank to every section. Existing banks are never reordered,
     * rewritten or removed. A pre-existing bank with the deterministic id but a foreign
     * role is rejected instead of being silently shadowed.
     */
    fun ensure(sections: List<SubjectSection>, banks: List<QuizBank>): List<QuizBank> {
        if (sections.isEmpty()) return banks
        val sectionsById = sections.associateBy { it.id }
        val exampleSections = mutableSetOf<String>()
        banks.filter { it.kind == BankKind.EXAMPLE }.forEach { bank ->
            val sectionId = bank.sectionId
            require(sectionId != null && sectionId in sectionsById) { "例题题库必须归属有效小节" }
            require(exampleSections.add(sectionId)) { "同一小节只能有一个例题题库" }
        }
        val additions = sections.mapNotNull { section ->
            if (section.id in exampleSections) null else bankFor(section)
        }
        val occupied = banks.map { it.id }.toSet()
        additions.forEach { bank -> require(bank.id !in occupied) { "例题题库标识冲突，请检查旧数据" } }
        return if (additions.isEmpty()) banks else banks + additions
    }

    /** Pure validation helper shared by catalog validation and migration. */
    fun validate(banks: List<QuizBank>, sections: List<SubjectSection>) {
        val sectionIds = sections.map { it.id }.toSet()
        val examples = banks.filter { it.kind == BankKind.EXAMPLE }
        require(examples.all { bank -> bank.sectionId != null && bank.sectionId in sectionIds }) { "例题题库必须归属有效小节" }
        require(examples.groupBy { it.sectionId }.values.all { group -> group.size == 1 }) { "同一小节只能有一个例题题库" }
    }
}
