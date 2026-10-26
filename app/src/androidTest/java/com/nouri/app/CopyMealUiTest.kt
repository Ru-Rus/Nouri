package com.nouri.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CopyMealUiTest {
    @get:Rule val compose = createComposeRule()
    private val entry = Entry(id = 7, date = "2026-10-20", name = "Rice", serving = "cup", calories = 205,
        protein = 4.0, carbs = 45.0, fat = .4, servings = .5, meal = "Lunch", source = "Label")
    @Test fun invalidDestinationCannotBeConfirmed() {
        var saved = false
        compose.setContent { MaterialTheme { CopyMealDialog(listOf(entry), null, {}) { _, _, _, _ -> saved = true } } }
        compose.onNodeWithText("Destination (YYYY-MM-DD)").performScrollTo().performTextReplacement("invalid")
        compose.onNodeWithText("Confirm copy").assertIsNotEnabled()
        compose.runOnIdle { assertFalse(saved) }
    }
    @Test fun confirmationCopiesToTheChosenDateWithOriginalPortion() {
        var result: List<Entry>? = null
        compose.setContent { MaterialTheme { CopyMealDialog(listOf(entry), null, {}) { copies, _, _, _ -> result = copies } } }
        compose.onNodeWithText("Destination (YYYY-MM-DD)").performScrollTo().performTextReplacement("2026-10-27")
        compose.onNodeWithText("Confirm copy").performClick()
        compose.runOnIdle {
            assertEquals("2026-10-27", result!!.single().date)
            assertEquals(.5, result!!.single().servings, .0001)
            assertEquals("Label", result!!.single().source)
            assertEquals("2026-10-20", entry.date)
        }
    }
}
