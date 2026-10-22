package com.nouri.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class EnergyUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun estimateRequiresExplicitApplication() {
        var applied: Int? = null
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            CalorieCalculator(30, 170.0, 70.0, "Sedentary", persistEquation = false) { applied = it }
        } } }
        compose.onNodeWithText("Male", useUnmergedTree = true).performClick()
        compose.onNodeWithText("Estimated maintenance: 1941 kcal/day").performScrollTo().assertExists()
        compose.runOnIdle { assertNull(applied) }
        compose.onNodeWithText("Use estimate as my target").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1941, applied) }
    }
    @Test fun underweightProfileCannotApplyWeightLossEstimate() {
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            CalorieCalculator(30, 170.0, 45.0, "Moderate", persistEquation = false) {}
        } } }
        compose.onNodeWithText("Lose gradually").performScrollTo().performClick()
        compose.onNodeWithText("Use estimate as my target").performScrollTo().assertIsNotEnabled()
    }
}
