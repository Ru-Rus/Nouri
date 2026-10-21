package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReuseFoodTest {
    private val original = Entry(id = 42, date = "2026-10-17", name = "Rice", serving = "1 cup", calories = 205,
        protein = 4.0, carbs = 45.0, fat = .4, servings = 2.0, meal = "Lunch", source = "AI chat estimate (Gemini)")

    @Test fun repeatCreatesANewEntryWithoutMovingOriginal() {
        val copy = original.repeatedOn(LocalDate.of(2026, 10, 21))
        assertEquals(0L, copy.id)
        assertEquals("2026-10-21", copy.date)
        assertEquals("2026-10-17", original.date)
        assertEquals(42L, original.id)
        assertEquals(original.copy(id = 0, date = "2026-10-21"), copy)
    }
    @Test fun libraryKeepsPerServingValuesWithoutDoubleCountingServings() {
        val food = original.libraryFood()
        assertEquals(0L, food.id)
        assertEquals(205, food.calories)
        assertEquals(original.source, food.source)
        assertEquals(410, listOf(food.entry(LocalDate.of(2026, 10, 22), 2.0, "Dinner")).calories())
    }
}
