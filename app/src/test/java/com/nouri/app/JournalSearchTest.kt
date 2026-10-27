package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class JournalSearchTest {
    private val today = LocalDate.of(2026, 10, 27)
    private val rice = Food(name = "Brown rice", serving = "100 g", calories = 200,
        protein = 4.0, carbs = 40.0, fat = 2.0, source = "Package label", basisQuantity = 100.0, basisUnit = "g")
    private val entries = listOf(
        rice.entry(today.minusDays(1), .5, "Lunch").copy(id = 1),
        rice.copy(source = "AI estimate").entry(today, 1.0, "Dinner").copy(id = 2),
        rice.copy(name = "Soup", serving = "1 bowl").entry(today, 1.0, "Lunch").copy(id = 3))

    @Test fun searchCombinesWordsAcrossNameServingAndSourceCaseInsensitively() {
        assertEquals(listOf(1L), filterJournal(entries, JournalFilter("  RICE   package 100 ")).map { it.id })
        assertTrue(filterJournal(entries, JournalFilter("rice soup")).isEmpty())
        assertEquals(listOf(3L, 2L, 1L), filterJournal(entries, JournalFilter()).map { it.id })
    }

    @Test fun mealSourceAndInclusiveDatesCombineWithoutChangingEntries() {
        val filter = JournalFilter(meal = "Lunch", source = "Package label", from = today.minusDays(1), through = today.minusDays(1))
        assertEquals(listOf(entries[0]), filterJournal(entries, filter))
        assertEquals(.5, entries[0].servings, 0.0)
        assertTrue(filterJournal(entries, JournalFilter(from = today.plusDays(1))).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { filterJournal(entries, JournalFilter(from = today, through = today.minusDays(1))) }
    }

    @Test fun customRangesCoverSingleDayLeapDayAndMaximumButRejectInvalidOrReversedDates() {
        assertEquals(1, trendRangeCount("2026-10-27", "2026-10-27"))
        assertEquals(3, trendRangeCount("2024-02-28", "2024-03-01"))
        assertEquals(366, trendRangeCount("2024-01-01", "2024-12-31"))
        listOf("2026-02-29" to "2026-03-01", "" to "2026-10-27", "2026-10-28" to "2026-10-27",
            "2024-01-01" to "2025-01-01").forEach { (from, through) -> assertNull(trendRangeCount(from, through)) }
    }

    @Test fun batchCombinesIndividualPortionsAndPreservesNutritionReferencesAndSources() {
        val drink = rice.copy(name = "Drink", basisQuantity = 250.0, basisUnit = "ml", source = "User supplied")
        val batch = libraryBatch(listOf(rice, drink), listOf("50", "2"), listOf("g", "servings"), today, "Breakfast")!!
        assertEquals(listOf(.5, 2.0), batch.map { it.servings })
        assertEquals(500, batch.calories())
        assertEquals(listOf("Package label", "User supplied"), batch.map { it.source })
        assertEquals(listOf("g", "ml"), batch.map { it.basisUnit })
        assertTrue(batch.all { it.id == 0L && it.meal == "Breakfast" && it.date == today.toString() })
        assertEquals(100.0, rice.basisQuantity!!, 0.0)
    }

    @Test fun batchRejectsUnknownOrMismatchedUnitsInvalidAmountsAndIncompleteSelections() {
        listOf("NaN", "Infinity", "0", "-1", "1e100", "unfinished").forEach { amount ->
            assertNull(libraryBatch(listOf(rice), listOf(amount), listOf("servings"), today, "Snack"))
        }
        assertNull(libraryBatch(listOf(rice), listOf("10"), listOf("ml"), today, "Snack"))
        assertNull(libraryBatch(listOf(rice.copy(basisQuantity = null, basisUnit = null)), listOf("10"), listOf("g"), today, "Snack"))
        assertNull(libraryBatch(listOf(rice), emptyList(), listOf("g"), today, "Snack"))
        assertNull(libraryBatch(emptyList(), emptyList(), emptyList(), today, "Snack"))
        assertNull(libraryBatch(List(21) { rice }, List(21) { "1" }, List(21) { "servings" }, today, "Snack"))
        assertNull(libraryBatch(listOf(rice), listOf("1"), listOf("servings"), today, "Unknown"))
    }

    @Test fun searchAndChartRangesHandleTenThousandSyntheticEntries() {
        val synthetic = (1..10000).map { index ->
            rice.entry(today.minusDays((index % 730).toLong()), 1.0, "Lunch").copy(id = index.toLong())
        }
        val matches = filterJournal(synthetic, JournalFilter(from = today.minusDays(6), through = today))
        val days = chartDays(synthetic, today, 7)
        assertEquals(matches.size, days.sumOf { it.entries.size })
        assertEquals(matches.calories(), days.sumOf { it.calories })
        assertTrue(matches.zipWithNext().all { (a, b) -> a.date > b.date || (a.date == b.date && a.id > b.id) })
    }
}
