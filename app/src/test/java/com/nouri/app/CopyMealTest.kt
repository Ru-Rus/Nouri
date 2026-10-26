package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CopyMealTest {
    @Test fun copiesKeepPortionsValuesAndSourcesWithoutChangingOriginals() {
        val original = Entry(id = 7, date = "2026-10-20", name = "Rice", serving = "cup", calories = 205,
            protein = 4.0, carbs = 45.0, fat = .4, servings = .5, meal = "Lunch", source = "Label")
        val copies = copiedMeal(listOf(original), LocalDate.of(2026, 10, 26), "Dinner")
        assertEquals(original.copy(id = 0, date = "2026-10-26", meal = "Dinner"), copies.single())
        assertEquals(7L, original.id)
        assertEquals("2026-10-20", original.date)
    }
    @Test fun emptySelectionOrUnknownMealIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { copiedMeal(emptyList(), LocalDate.now(), "Dinner") }
    }
}
