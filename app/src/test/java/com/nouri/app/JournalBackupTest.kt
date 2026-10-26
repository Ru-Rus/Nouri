package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class JournalBackupTest {
    private val food = Food(name = "Rice", serving = "1 cup", calories = 205, protein = 4.0, carbs = 45.0, fat = .4)
    private val backup = JournalBackup(Profile(name = "Tester"), listOf(food), listOf(food.entry(java.time.LocalDate.of(2026, 10, 26), .5, "Lunch")))
    @Test fun roundTripPreservesProfilePortionsAndSources() {
        assertEquals(backup, decodeBackup(encodeBackup(backup)).copy(exportedAt = null, appVersion = null))
    }
    @Test fun rejectsUnknownVersionInvalidDatesAndNegativeNutrition() {
        val text = encodeBackup(backup)
        listOf(text.replace("\"version\": 2", "\"version\": 3"), text.replace("2026-10-26", "2026-99-99"),
            text.replace("\"calories\": 205", "\"calories\": -1"), "{}").forEach {
            assertThrows(IllegalArgumentException::class.java) { decodeBackup(it) }
        }
    }
    @Test fun emptyJournalCanBeBackedUp() {
        val empty = backup.copy(foods = emptyList(), entries = emptyList())
        assertEquals(empty, decodeBackup(encodeBackup(empty)).copy(exportedAt = null, appVersion = null))
    }
    @Test fun olderBackupWithoutManifestStillRestores() {
        val json = JSONObject(encodeBackup(backup))
        json.put("version", 1)
        listOf("exportedAt", "appVersion", "included", "counts").forEach(json::remove)
        assertEquals(backup.copy(formatVersion = 1), decodeBackup(json.toString()))
    }
    @Test fun stringNumbersBooleansAndMismatchedCountsAreRejected() {
        listOf<(JSONObject) -> Unit>(
            { it.getJSONObject("profile").put("age", "25") },
            { it.getJSONObject("profile").put("trackCalories", "false") },
            { it.getJSONArray("foods").getJSONObject(0).put("calories", "205") },
            { it.getJSONObject("counts").put("entries", 900) }
        ).forEach { mutate ->
            val json = JSONObject(encodeBackup(backup)); mutate(json)
            assertThrows(IllegalArgumentException::class.java) { decodeBackup(json.toString()) }
        }
    }
    @Test fun scaledFoodsLongTextAndFavoritesRemainRestorable() {
        val f = food.copy(name = "Unicode 🍚 " + "x".repeat(2100), calories = 25000, protein = 2000.0, favorite = true)
        val b = backup.copy(foods = listOf(f), entries = listOf(f.entry(java.time.LocalDate.of(2026, 10, 26), .0001, "Lunch")))
        assertEquals(b, decodeBackup(encodeBackup(b)).copy(exportedAt = null, appVersion = null))
    }
    @Test fun csvQuotesValuesNeutralizesFormulasAndExportsEatenAmounts() {
        val entry = backup.entries.single().copy(name = "=SUM(1,2)", source = "A \"label\"\nline")
        val csv = journalCsv(listOf(entry))
        assertTrue(csv.contains("\"'=SUM(1,2)\""))
        assertTrue(csv.contains("\"A \"\"label\"\"\nline\""))
        assertTrue(csv.contains("\"102.5\""))
    }
}
