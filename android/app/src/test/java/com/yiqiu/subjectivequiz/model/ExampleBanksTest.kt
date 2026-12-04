package com.yiqiu.subjectivequiz.model

import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import org.junit.Assert.*
import org.junit.Test

class ExampleBanksTest {
    private val subject = BasicSubject("math", "数学")
    private val chapter = SubjectChapter("chapter", subject.id, "1", "函数", 0)
    private val first = SubjectSection("section-1", subject.id, chapter.id, "1.1", "定义域", 0)
    private val second = SubjectSection("section-2", subject.id, chapter.id, "1.2", "值域", 1)
    private val regular = QuizBank("regular", "课后题", subjectId = subject.id, chapterId = chapter.id, sectionId = first.id)

    @Test fun everySectionGetsOneDeterministicExampleBank() {
        val ensured = ExampleBanks.ensure(listOf(first, second), listOf(regular))
        assertEquals(3, ensured.size)
        val example = ensured.single { it.kind == BankKind.EXAMPLE && it.sectionId == first.id }
        assertEquals(ExampleBanks.idFor(first.id), example.id)
        assertEquals(ExampleBanks.NAME, example.name)
        assertEquals(subject.id, example.subjectId)
        assertEquals(chapter.id, example.chapterId)
        assertEquals(ensured, ExampleBanks.ensure(listOf(first, second), ensured))
    }

    @Test fun validationRequiresAValidUniqueSection() {
        ExampleBanks.validate(listOf(regular, ExampleBanks.bankFor(first)), listOf(first, second))
        assertTrue(runCatching { ExampleBanks.validate(listOf(ExampleBanks.bankFor(first)), emptyList()) }.isFailure)
        assertTrue(runCatching {
            ExampleBanks.validate(listOf(ExampleBanks.bankFor(first), ExampleBanks.bankFor(first)), listOf(first))
        }.isFailure)
    }

    @Test fun catalogAcceptsExampleBanksWithoutRequiringThemForOldData() {
        val example = ExampleBanks.bankFor(first)
        SubjectCatalog.validate(listOf(subject), emptyList(), listOf(chapter), listOf(regular, example), emptyList(), sections = listOf(first, second))
        SubjectCatalog.validate(listOf(subject), emptyList(), listOf(chapter), listOf(regular), emptyList(), sections = listOf(first, second))
    }

    @Test fun exampleBankKindRoundTripsAndRegularStaysImplicit() {
        val example = ExampleBanks.bankFor(first)
        val encoded = QuestionJsonCodec.banksToJson(listOf(example, regular))
        val restored = QuestionJsonCodec.parseBanks(encoded).value
        assertEquals(listOf(BankKind.EXAMPLE, BankKind.REGULAR), restored.map { it.kind })
        assertFalse(QuestionJsonCodec.bankToJson(regular).has("kind"))
        assertTrue(QuestionJsonCodec.bankToJson(example).has("kind"))
    }
}
