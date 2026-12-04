package com.yiqiu.subjectivequiz.ui

import com.yiqiu.subjectivequiz.model.StudyActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StudyHeatmapTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun recordAt(date: LocalDate, total: Int) = StudyActivity(id = "$date:$total", day = date.toString(), count = total, kind = "review")

    @Test
    fun levelsScaleWithDailyCounts() {
        assertEquals(0, StudyHeatmap.level(0))
        assertEquals(1, StudyHeatmap.level(1))
        assertEquals(1, StudyHeatmap.level(4))
        assertEquals(2, StudyHeatmap.level(5))
        assertEquals(3, StudyHeatmap.level(10))
        assertEquals(4, StudyHeatmap.level(20))
        assertEquals(4, StudyHeatmap.level(99))
    }

    @Test
    fun dailyCountsSumActivitiesOfTheSameDay() {
        val day = LocalDate.of(2026, 9, 15)
        val counts = StudyHeatmap.dailyCounts(
            listOf(recordAt(day, 3), recordAt(day, 2), recordAt(day.minusDays(1), 5))
        )
        assertEquals(5, counts[day])
        assertEquals(5, counts[day.minusDays(1)])
    }

    @Test
    fun monthCellsAlignToWeekdayAndPadToSixWeeks() {
        val cells = StudyHeatmap.monthCells(2026, 9)
        assertEquals(42, cells.size)
        assertNull(cells[0])
        assertEquals(LocalDate.of(2026, 9, 1), cells[1])
        assertEquals(LocalDate.of(2026, 9, 30), cells[30])
        assertNull(cells[31])
    }

    @Test
    fun monthCellsStartOnMondayForFirstOfMonth() {
        // 2026-06-01 is a Monday.
        val cells = StudyHeatmap.monthCells(2026, 6)
        assertEquals(LocalDate.of(2026, 6, 1), cells[0])
        assertEquals(LocalDate.of(2026, 6, 30), cells[29])
        assertNull(cells[30])
    }

    @Test
    fun monthSummaryCountsOnlyThatMonth() {
        val counts = mapOf(
            LocalDate.of(2026, 9, 16) to 3,
            LocalDate.of(2026, 9, 1) to 2,
            LocalDate.of(2026, 8, 31) to 5
        )
        assertEquals(5 to 2, StudyHeatmap.monthSummary(counts, 2026, 9))
        assertEquals(5 to 1, StudyHeatmap.monthSummary(counts, 2026, 8))
        assertEquals(0 to 0, StudyHeatmap.monthSummary(counts, 2026, 7))
    }

    @Test
    fun summaryCountsTotalActiveDaysAndStreak() {
        val today = LocalDate.of(2026, 9, 16)
        val counts = mapOf(
            today to 2,
            today.minusDays(1) to 1,
            today.minusDays(2) to 3,
            today.minusDays(4) to 5
        )
        val (total, active, streak) = StudyHeatmap.summary(counts, today)
        assertEquals(11, total)
        assertEquals(4, active)
        assertEquals(3, streak)
    }

    @Test
    fun streakSurvivesADayWithoutActivityYet() {
        val today = LocalDate.of(2026, 9, 16)
        val counts = mapOf(today.minusDays(1) to 1, today.minusDays(2) to 1)
        assertEquals(2, StudyHeatmap.summary(counts, today).third)
    }
}
