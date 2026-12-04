package com.yiqiu.subjectivequiz.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.*
import org.junit.Test

class BankSelectionSaverTest {
    private val scope = SaverScope { true }
    private fun roundTrip(selection: Set<String>) {
        val saved = BankSelectionSaver.run { scope.save(selection) }
        assertNotNull(saved)
        assertEquals(selection, BankSelectionSaver.restore(saved!!))
    }
    @Test fun explicitlyEmptySelectionSurvivesRestore() = roundTrip(emptySet())
    @Test fun selectedBanksSurviveRestore() = roundTrip(setOf("bank-a", "bank-b"))
}
