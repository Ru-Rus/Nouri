package com.nouri.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TrendExportUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun previewRetainsItsSnapshotAcrossJournalChangesAndRecreationAndCanCancel() {
        val end = LocalDate.of(2026, 10, 28)
        val entry = Entry(date = end.toString(), name = "Private", serving = "1", calories = 100,
            protein = 5.0, carbs = 10.0, fat = 2.0)
        val entries = mutableStateOf(listOf(entry))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { MaterialTheme { TrendExportPanel(chartDays(entries.value, end, 2)) } }
        compose.onNodeWithText("Preview daily CSV export").performClick()
        compose.onNodeWithText("2026-10-27: No entry").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("2026-10-28: 100 kcal", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { entries.value = listOf(entry.copy(calories = 900)) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("2026-10-28: 100 kcal", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Choose CSV destination").assertIsEnabled()
        compose.onNodeWithText("Cancel export").performClick()
        compose.onNodeWithText("Preview daily nutrition export").assertDoesNotExist()
        compose.onNodeWithText("Preview daily CSV export").performClick()
        compose.onNodeWithText("2026-10-28: 900 kcal", substring = true).performScrollTo().assertIsDisplayed()
    }
}
