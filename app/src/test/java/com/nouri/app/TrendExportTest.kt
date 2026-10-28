package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TrendExportTest {
    private val end = LocalDate.of(2026, 10, 28)
    private fun entry(date: LocalDate = end, calories: Int = 200, servings: Double = .5) = Entry(
        date = date.toString(), name = "=Private food", serving = "Private portion", calories = calories,
        protein = 10.0, carbs = 20.0, fat = 5.0, servings = servings, source = "Private source")

    @Test fun missingDaysStayBlankAndRecordedZeroIsExplicit() {
        val csv = trendCsv(chartDays(listOf(entry(calories = 0)), end, 2))
        assertTrue(csv.contains("2026-10-27,no_entry,0,,,,,Nouri journal"))
        assertTrue(csv.contains("2026-10-28,recorded_may_be_incomplete,1,0,5.0,10.0,2.5,Nouri journal"))
    }

    @Test fun selectedRangeIncludesFractionalTotalsAndExcludesPrivateTextAndOutsideDays() {
        val csv = trendCsv(chartDays(listOf(entry(), entry(end.minusDays(2)), entry(end.plusDays(1))), end, 2))
        assertEquals(3, csv.split("\r\n").size)
        assertTrue(csv.contains("2026-10-28,recorded_may_be_incomplete,1,100,5.0,10.0,2.5,Nouri journal"))
        assertFalse(csv.contains("Private"))
        assertFalse(csv.contains("2026-10-26"))
        assertFalse(csv.contains("2026-10-29"))
        assertEquals("nouri-daily-nutrition-2026-10-27-to-2026-10-28.csv", trendExportFileName(end.minusDays(1), end))
    }

    @Test fun exportIsBoundedAndRejectsNonconsecutiveDates() {
        assertThrows(IllegalArgumentException::class.java) { trendCsv(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { trendCsv(List(367) { ChartDay(end.plusDays(it.toLong()), emptyList()) }) }
        assertThrows(IllegalArgumentException::class.java) { trendCsv(listOf(ChartDay(end, emptyList()), ChartDay(end.plusDays(2), emptyList()))) }
        assertEquals(367, trendCsv(chartDays(emptyList(), end, 366)).split("\r\n").size)
    }
}
