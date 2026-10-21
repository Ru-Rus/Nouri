package com.nouri.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BarcodeNutritionTest {
    @Test fun adjustingOneSuggestionScalesItsNutritionAndKeepsTheSource() {
        val food = Food(name = "Rice", serving = "1 cup", calories = 200, protein = 4.0, carbs = 45.0, fat = 1.0, source = "AI photo estimate")
        val half = food.portion(.5)
        assertEquals(100, half.calories)
        assertEquals(22.5, half.carbs, .001)
        assertEquals(food.source, half.source)
        assertEquals("0.5 × 1 cup", half.serving)
    }
    private fun product(nutrients: String) = JSONObject("""{"status":1,"product":{"product_name":"Oats","nutriments":$nutrients}}""")
    @Test fun preservesPerHundredGramValuesAndSource() {
        val result = parseBarcodeProduct("12345678", product("""{"energy-kcal_100g":380,"proteins_100g":13,"carbohydrates_100g":68,"fat_100g":7}"""))
        val food = result.items.single().food
        assertEquals(380, food.calories)
        assertEquals(114, listOf(food.entry(java.time.LocalDate.now(), .3, "Breakfast")).calories())
        assertTrue(food.source.contains("12345678"))
        assertTrue(food.serving.contains("100"))
    }
    @Test fun convertsKilojoulesOnlyWhenKcalIsAbsent() {
        val result = parseBarcodeProduct("12345678", product("""{"energy_100g":418.4,"proteins_100g":0,"carbohydrates_100g":25,"fat_100g":0}"""))
        assertEquals(100, result.items.single().food.calories)
    }
    @Test fun rejectsMissingNutritionInsteadOfTreatingItAsZero() {
        assertThrows(IllegalArgumentException::class.java) {
            parseBarcodeProduct("12345678", product("""{"energy-kcal_100g":380,"carbohydrates_100g":68,"fat_100g":7}"""))
        }
        assertThrows(IllegalArgumentException::class.java) { parseBarcodeProduct("12345678", JSONObject("""{"status":0}""")) }
    }
}
