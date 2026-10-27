package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class NutritionReviewTest {
    @Test fun normalRoundingAndZeroValuesDoNotShowAnAdvisory() {
        assertNull(nutritionReviewNote("200", "4", "40", "2"))
        assertNull(nutritionReviewNote("0", "0", "0", "0"))
        assertNull(nutritionReviewNote("100", "0", "0", "0"))
    }
    @Test fun largeDifferenceSuggestsReviewWithoutReplacingValues() {
        val note = nutritionReviewNote("100", "20", "60", "20")!!
        assertTrue(note.contains("500 kcal"))
        assertTrue(note.contains("100 kcal entered"))
        assertTrue(note.contains("kept as entered"))
    }
    @Test fun invalidOrUnfinishedInputsNeverProduceMisleadingAdvice() {
        listOf("", "unfinished", "NaN", "Infinity", "-1").forEach { value ->
            assertNull(nutritionReviewNote(value, "1", "1", "1"))
            assertNull(nutritionReviewNote("100", value, "1", "1"))
        }
    }
}
