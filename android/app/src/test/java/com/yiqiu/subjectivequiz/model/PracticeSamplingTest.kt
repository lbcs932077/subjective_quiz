package com.yiqiu.subjectivequiz.model

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class PracticeSamplingTest {
    private fun bank(id: String, section: String?, count: Int) = QuizBank(id, id, sectionId = section,
        questions = (0 until count).map { Question(id = "$id:$it", prompt = QuestionContent.Markdown("题目"), answer = QuestionContent.Markdown("答案")) })

    @Test fun multipleSelectedBanksInASectionShareOneQuotaAndSmallSectionsAreIncludedInFull() {
        val banks = listOf(bank("a", "one", 5), bank("b", "one", 4), bank("c", "two", 2), bank("excluded", "two", 10))
        val selected = setOf("a", "b", "c")
        val sample = PracticeSampling.sample(banks, selected, 3, Random(23))
        assertEquals(5, sample.size)
        assertEquals(3, sample.count { it.bankId in setOf("a", "b") })
        assertEquals(2, sample.count { it.bankId == "c" })
        assertEquals(sample.size, sample.map { it.question.id }.distinct().size)
        assertEquals(sample.size, PracticeSampling.count(banks, selected, 3))
        assertFalse(sample.any { it.bankId == "excluded" })
    }
    @Test fun directChapterAndComprehensiveBanksHaveIndependentQuotasAndIncompleteQuestionsAreExcluded() {
        val full = bank("direct", null, 4)
        val incomplete = full.questions.first().copy(id = "incomplete", answer = QuestionContent.Markdown(""))
        val banks = listOf(full.copy(questions = full.questions + incomplete), bank("comprehensive", null, 1))
        val result = PracticeSampling.sample(banks, banks.map { it.id }.toSet(), 3, Random(2))
        assertEquals(4, result.size)
        assertTrue(result.all { it.question.isReady() })
        assertEquals(1, result.count { it.bankId == "comprehensive" })
    }
    @Test fun invalidQuotaAndEmptyRangeCannotProduceAQuestion() {
        val banks = listOf(bank("a", "one", 5))
        assertTrue(PracticeSampling.sample(banks, setOf("a"), 0).isEmpty())
        assertTrue(PracticeSampling.sample(banks, emptySet(), 3).isEmpty())
        assertEquals(0, PracticeSampling.count(banks, setOf("a"), -1))
    }
}
