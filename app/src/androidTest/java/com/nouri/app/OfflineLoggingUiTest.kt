package com.nouri.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class OfflineLoggingUiTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.of(2026, 10, 27)
    private val rice = Food(id = 1, name = "Rice", serving = "100 g", calories = 200,
        protein = 4.0, carbs = 40.0, fat = 2.0, source = "Package label")

    @Test fun batchUnitSwitchPreservesAmountAndInvalidInputBeforeConfirmation() {
        var saved: List<Entry>? = null
        compose.setContent { MaterialTheme {
            LibraryBatchDialog(listOf(rice.copy(basisQuantity = 100.0, basisUnit = "g")), date, null, {}) { entries, _, done ->
                saved = entries; done()
            }
        } }
        compose.onNodeWithText("Add: Rice · 100 g").performScrollTo().performClick()
        compose.onNodeWithText("Review selected foods").performScrollTo().performClick()
        compose.onNodeWithText("Amount (servings)").performScrollTo().performTextReplacement("0.5")
        compose.onNodeWithText("Amount unit: servings").performScrollTo().performClick()
        compose.onNodeWithText("g", substring = false).performClick()
        compose.onNodeWithText("Amount (g)").performScrollTo().assertTextContains("50.0")
        compose.onNodeWithText("Amount (g)").performTextReplacement("unfinished")
        compose.onNodeWithText("Amount unit: g").performScrollTo().performClick()
        compose.onNodeWithText("servings", substring = false).performClick()
        compose.onNodeWithText("Amount (g)").performScrollTo().assertTextContains("unfinished")
        compose.onNodeWithText("Confirm and log foods").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Amount (g)").performScrollTo().performTextReplacement("30")
        compose.onNodeWithText("Amount unit: g").performScrollTo().performClick()
        compose.onNodeWithText("servings", substring = false).performClick()
        compose.onNodeWithText("Amount (servings)").performScrollTo().assertTextContains("0.3")
        compose.onNodeWithText("Confirm and log foods").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(60, saved!!.calories()) }
    }

    @Test fun libraryBatchRequiresReviewAndConfirmationBeforeSaving() {
        var saved: List<Entry>? = null
        var token: String? = null
        compose.setContent { MaterialTheme {
            LibraryBatchDialog(listOf(rice), date, null, {}) { entries, submission, done ->
                saved = entries; token = submission; done()
            }
        } }
        compose.onNodeWithText("Add: Rice · 100 g").performScrollTo().performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("Review selected foods").performScrollTo().performClick()
        compose.onNodeWithText("Amount (servings)").performScrollTo().performTextReplacement("0.5")
        compose.onNodeWithText("1 foods · 100 kcal").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("Confirm and log foods").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(.5, saved!!.single().servings, 0.0)
            assertEquals(date.toString(), saved!!.single().date)
            assertEquals("Package label", saved!!.single().source)
            assertNotNull(token)
        }
    }

    @Test fun journalSearchFiltersOfflineAndOpensTheActualMatchingEntry() {
        val entry = rice.entry(date, 1.0, "Lunch").copy(id = 42)
        var opened: Entry? = null
        compose.setContent { MaterialTheme {
            JournalSearchScreen(listOf(entry, entry.copy(id = 43, name = "Soup"))) { opened = it }
        } }
        compose.onNodeWithText("Search journal", substring = false).performTextInput("Rice package")
        compose.onNodeWithText("1 matching foods · 200 kcal recorded").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Rice", substring = false).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(entry, opened) }
    }
}
