package com.nouri.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class OnboardingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onboardingRequiresValidDetailsAndLeavesCalorieTrackingOptional() {
        var saved: Profile? = null
        compose.setContent { MaterialTheme { ProfileForm(null) { saved = it } } }
        compose.onNodeWithText("Start my journal").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Name").performScrollTo().performTextInput("Sam")
        compose.onNodeWithText("Age (18–120)").performScrollTo().performTextInput("25")
        compose.onNodeWithText("Height (cm, 50–260)").performScrollTo().performTextInput("170")
        compose.onNodeWithText("Weight (kg, 20–500)").performScrollTo().performTextInput("70")
        compose.onNodeWithText("Calorie target (1–10000 kcal)").assertDoesNotExist()
        compose.onNodeWithText("Start my journal").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals("Sam", saved!!.name)
            assertFalse(saved!!.trackCalories)
            assertEquals(170.0, saved!!.heightCm, 0.001)
        }
    }
}
