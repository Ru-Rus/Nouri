package com.nouri.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class ChartsUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun rangeSelectionAndBarOpenTheCorrectJournalDay() {
        var opened: LocalDate? = null
        val oldest = LocalDate.now().minusDays(6)
        val entry = Entry(date = oldest.toString(), name = "Food", serving = "1", calories = 250,
            protein = 5.0, carbs = 25.0, fat = 10.0)
        compose.setContent { MaterialTheme { Trends(AppState(loading = false, profile = Profile(), entries = listOf(entry))) { opened = it } } }
        compose.onNodeWithText("14 days").performClick()
        compose.onNodeWithText("Last 14 days").assertExists()
        compose.onNodeWithText("7 days").performClick()
        compose.onNodeWithContentDescription("$oldest: 250 kcal. Select day.").performScrollTo().performClick()
        compose.onNodeWithText("Open this day's journal").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(oldest, opened) }
    }
    @Test fun emptyChartsHaveAccessibleLabelsAndAnHonestEmptyState() {
        compose.setContent { MaterialTheme(colorScheme = darkColorScheme()) { Column(Modifier.verticalScroll(rememberScrollState())) {
            SliceChart("Macro energy share", emptyList<Entry>().nutritionTotals().macroSlices(), "Recorded nutrition only")
            CalorieRing(2500, 2000)
        } } }
        compose.onNodeWithText("No positive energy values recorded yet.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Macro energy share: no positive energy values recorded").assertExists()
        compose.onNodeWithContentDescription("2500 of 2000 kcal recorded. 125 percent of target.").performScrollTo().assertExists()
    }
    @Test fun deletingAFoodRequiresConfirmationAndCanBeCancelled() {
        var deleted = false
        val entry = Entry(date = LocalDate.now().toString(), name = "Keep me", serving = "1", calories = 250,
            protein = 5.0, carbs = 25.0, fat = 10.0)
        compose.setContent { MaterialTheme { EntryEditor(entry, {}, { deleted = true }, { _, _ -> }, { _, _ -> }) } }
        compose.onNodeWithText("Delete entry").performScrollTo().performClick()
        compose.runOnIdle { assertFalse(deleted) }
        compose.onNodeWithText("Keep food").performClick()
        compose.runOnIdle { assertFalse(deleted) }
        compose.onNodeWithText("Delete entry").performScrollTo().performClick()
        compose.onNodeWithText("Delete food").performClick()
        compose.runOnIdle { assertTrue(deleted) }
    }
}
