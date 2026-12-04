package com.yiqiu.subjectivequiz.model

import kotlin.random.Random

/** Section banks share a quota. Chapter/comprehensive banks each have their own quota. */
object PracticeSampling {
    private fun groups(banks: List<QuizBank>, selected: Set<String>) = banks.filter { it.id in selected }
        .groupBy { it.sectionId?.let { id -> "section:$id" } ?: "bank:${it.id}" }

    fun count(banks: List<QuizBank>, selected: Set<String>, perSection: Int): Int =
        if (perSection <= 0) 0 else groups(banks, selected).values.sumOf { group ->
            group.sumOf { bank -> bank.questions.count(Question::isReady) }.coerceAtMost(perSection)
        }

    fun sample(banks: List<QuizBank>, selected: Set<String>, perSection: Int, random: Random = Random.Default): List<QuestionRef> {
        if (perSection <= 0) return emptyList()
        return groups(banks, selected).values.flatMap { group ->
            group.flatMap { bank -> bank.questions.filter(Question::isReady).map { QuestionRef(bank.id, bank.name, it) } }
                .shuffled(random).take(perSection)
        }.shuffled(random)
    }
}
