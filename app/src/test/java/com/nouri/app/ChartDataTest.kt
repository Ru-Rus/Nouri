package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ChartDataTest {
    private val today = LocalDate.of(2026, 10, 22)
    private fun entry(date: LocalDate = today, servings: Double = 1.0, calories: Int = 200, meal: String = "Lunch") =
        Entry(date = date.toString(), name = "Food", serving = "100 g", calories = calories,
            protein = 10.0, carbs = 20.0, fat = 5.0, servings = servings, meal = meal)

    @Test fun scalesNutritionAndUsesEnergyRatherThanGramsForMacroShares() {
        val totals = listOf(entry(servings = 0.5)).nutritionTotals()
        assertEquals(100, totals.calories)
        assertEquals(5.0, totals.protein, 0.001)
        assertEquals(listOf(20.0, 40.0, 22.5), totals.macroSlices().map { it.value })
    }
    @Test fun rangeExcludesOutsideDatesAndDistinguishesMissingFromLoggedZero() {
        val days = chartDays(listOf(entry(today.minusDays(7)), entry(today.minusDays(1), calories = 0), entry(today.plusDays(1))), today, 7)
        assertEquals(today.minusDays(6), days.first().date)
        assertEquals(today, days.last().date)
        assertFalse(days.last().logged)
        assertTrue(days[5].logged)
        assertEquals(0, days[5].calories)
        assertEquals(0, days.loggedDayAverage())
    }
    @Test fun averageExcludesMissingDaysAndCumulativePreservesPlateaus() {
        val days = chartDays(listOf(entry(today.minusDays(2), calories = 100), entry(calories = 300)), today, 3)
        assertEquals(200, days.loggedDayAverage())
        assertEquals(listOf(100, 100, 400), days.cumulativeCalories())
    }
    @Test fun emptyRangeHasNoAverageAndZeroCumulativeWithoutInvalidShares() {
        val days = chartDays(emptyList(), today, 30)
        assertNull(days.loggedDayAverage())
        assertEquals(List(30) { 0 }, days.cumulativeCalories())
        assertEquals(0.0, emptyList<Entry>().nutritionTotals().macroSlices().sumOf { it.value }, 0.0)
    }
    @Test fun mealDistributionIncludesFractionalServingsAndGroups() {
        val slices = listOf(entry(servings = .5), entry(meal = "Dinner", calories = 300)).mealSlices()
        assertEquals(listOf(0.0, 100.0, 300.0, 0.0), slices.map { it.value })
    }
}
