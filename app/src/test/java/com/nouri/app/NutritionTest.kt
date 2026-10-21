package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class NutritionTest {
    @Test fun rejectsNonFiniteAndOutOfRangeValues() {
        listOf("NaN", "Infinity", "-1", "101", "", "abc").forEach { assertFalse(validNumber(it, .01, 100.0)) }
        assertTrue(validNumber("0.5", .01, 100.0))
    }
    @Test fun servingScalingPreservesNutritionSnapshotAndDate() {
        val food = Food(name = "Label food", serving = "100 g", calories = 150, protein = 10.0, carbs = 20.0, fat = 3.0)
        val entry = food.entry(LocalDate.of(2026, 10, 20), 2.5, "Lunch")
        assertEquals(375, listOf(entry).calories())
        assertEquals("2026-10-20", entry.date)
        assertEquals("Lunch", entry.meal)
        assertEquals(25.0, entry.protein * entry.servings, 0.001)
    }
}
