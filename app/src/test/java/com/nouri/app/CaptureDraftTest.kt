package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class CaptureDraftTest {
    private val row = ReviewDraft("Rice", "1 cup", "205", "4", "45", "0.4", "Test label")
    @Test fun unfinishedEditsDateAndExcludedFoodsRoundTrip() {
        val d = CaptureDraft(date = "2026-10-24", mode = "photo", photoUri = "content://test/retained.jpg", meal = "Lunch",
            review = listOf(row.copy(protein = "not finished", amount = "0."), row), excluded = setOf(1), portions = "2.")
        assertEquals(d, decodeDraft(encodeDraft(d)))
        assertNull(decodeDraft(encodeDraft(d)).entries())
    }
    @Test fun reviewUsesRetainedEditsAndPortionsAndRemovals() {
        val d = CaptureDraft(date = "2026-10-24", mode = "barcode", meal = "Dinner", portions = "2",
            review = listOf(row.copy(amount = "0.5"), row), excluded = setOf(1))
        val entry = decodeDraft(encodeDraft(d)).entries()!!.single()
        assertEquals("2026-10-24", entry.date)
        assertEquals("Dinner", entry.meal)
        assertEquals(205, listOf(entry).calories()) // No intermediate rounding of half a serving.
        assertEquals(4.0, entry.protein * entry.servings, .001)
    }
    @Test fun emptyOrInvalidPortionsNeverProduceEntries() {
        assertNull(CaptureDraft(date = "2026-10-26", mode = "photo", review = emptyList()).entries())
        assertNull(CaptureDraft(date = "2026-10-26", mode = "photo", review = listOf(row), portions = "NaN").entries())
    }
    @Test fun boundedReaderRejectsOversizedInput() {
        assertArrayEquals(byteArrayOf(1, 2), readBounded(byteArrayOf(1, 2).inputStream(), 2))
        assertThrows(IllegalArgumentException::class.java) { readBounded(byteArrayOf(1, 2, 3).inputStream(), 2) }
    }
    @Test fun threeHotdogsCorrectedToFourScaleAllNutritionAndRecover() {
        val food = row.copy(name = "Hotdogs", serving = "3 hotdogs", calories = "450", protein = "18", carbs = "6", fat = "39", estimatedCount = "3", eatenCount = "4")
        val draft = CaptureDraft(date = "2026-10-28", mode = "photo", review = listOf(food))
        val recovered = decodeDraft(encodeDraft(draft))
        assertEquals(draft, recovered)
        val entry = recovered.entries()!!.single()
        assertEquals(600, listOf(entry).calories())
        assertEquals(24.0, entry.protein * entry.servings, .001)
        assertEquals(8.0, entry.carbs * entry.servings, .001)
        assertEquals(52.0, entry.fat * entry.servings, .001)
        assertEquals(300, recovered.copy(portions = "0.5").entries()!!.calories())
    }
    @Test fun invalidCountCorrectionsBlockConfirmation() {
        for ((estimated, eaten) in listOf("" to "4", "3" to "", "0" to "4", "3" to "NaN", "Infinity" to "4", "3" to "-4")) {
            assertNull(row.copy(estimatedCount = estimated, eatenCount = eaten).factor())
        }
        assertEquals(1.0, row.factor()!!, .00001)
    }
}
