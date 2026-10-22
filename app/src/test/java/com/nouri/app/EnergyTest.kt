package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class EnergyTest {
    @Test fun estimatesMaintenanceFromMeasurementsAndActivity() {
        val result = estimateEnergy(30, 170.0, 70.0, "Sedentary", "Male")!!
        assertEquals(24.22, result.bmi, 0.01)
        assertEquals(1941, result.low)
        assertEquals(result.low, result.high)
        assertTrue(estimateEnergy(30, 170.0, 70.0, "Active", "Male")!!.low > result.low)
    }
    @Test fun unspecifiedEquationShowsRangeInsteadOfAssumingSex() {
        val range = estimateEnergy(30, 170.0, 70.0, "Moderate", "Range")!!
        assertEquals(estimateEnergy(30, 170.0, 70.0, "Moderate", "Female")!!.low, range.low)
        assertEquals(estimateEnergy(30, 170.0, 70.0, "Moderate", "Male")!!.high, range.high)
        assertTrue(range.low < range.high)
    }
    @Test fun rejectsInvalidAndNonAdultMeasurements() {
        assertNull(estimateEnergy(17, 170.0, 70.0, "Moderate", "Range"))
        assertNull(estimateEnergy(30, 0.0, 70.0, "Moderate", "Range"))
        assertNull(estimateEnergy(30, Double.NaN, 70.0, "Moderate", "Range"))
        assertNull(estimateEnergy(30, 170.0, Double.POSITIVE_INFINITY, "Moderate", "Range"))
    }
    @Test fun loggedCaloriesScaleFractionalServings() {
        val entries = listOf(Entry(date = "2026-10-22", name = "Food", serving = "100g", calories = 200,
            protein = 5.0, carbs = 20.0, fat = 10.0, servings = 0.3))
        assertEquals(60, entries.calories())
    }
}
