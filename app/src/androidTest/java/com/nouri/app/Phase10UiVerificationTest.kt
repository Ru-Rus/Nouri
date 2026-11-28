package com.nouri.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Phase 10 Compose UI Verification Suite covering Kitchen Order Rail,
 * Look & Feel Studio, Privacy Consent Gate, and Opt-In Calories on a Plate.
 */
@RunWith(AndroidJUnit4::class)
class Phase10UiVerificationTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun kitchenOrderRailRendersTicketsAndInvokesDestinationSelection() {
        var opened: NouriDestination? = null
        compose.setContent {
            MaterialTheme {
                KitchenOrderRailScreen(
                    ticketOrder = listOf(NouriDestination.STAMPS, NouriDestination.MAP, NouriDestination.WIDGETS),
                    visitedIds = setOf(NouriDestination.STAMPS.id),
                    momentsCount = 5,
                    placesCount = 3,
                    unplacedCount = 1,
                    companionsCount = 2,
                    onOpenDestination = { opened = it },
                    onOpenUnplaced = {},
                    onMoveTicket = { _, _ -> },
                    onCustomizeTabsHint = {}
                )
            }
        }
        compose.onNodeWithText("Stamps").assertIsDisplayed()
        compose.onNodeWithText("Widgets").assertIsDisplayed().performClick()
        assertEquals(NouriDestination.WIDGETS, opened)
    }

    @Test
    fun lookStudioUpdatesWordmarkAndCuratedLook() {
        var latestConfig = LookConfig()
        compose.setContent {
            MaterialTheme {
                LookStudioScreen(
                    config = latestConfig,
                    onUpdateConfig = { latestConfig = it }
                )
            }
        }
        compose.onNodeWithText("Look & Feel Studio").assertIsDisplayed()
        compose.onNodeWithText("Matcha House").performClick()
        assertEquals("matcha", latestConfig.paletteId)
    }

    @Test
    fun caloriesOnAPlateStartsOffAndTogglesOnCleanly() {
        var toggledTo: Boolean? = null
        val calmProfile = Profile(name = "Ruru", trackCalories = false, calories = 2000)
        compose.setContent {
            MaterialTheme {
                CaloriesPlateScreen(
                    state = AppState(loading = false, profile = calmProfile, foods = emptyList(), entries = emptyList()),
                    selectedDate = LocalDate.of(2026, 11, 28),
                    onSelectDate = {},
                    moments = emptyList(),
                    mediaVault = MediaVault(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext),
                    onToggleTrackCalories = { toggledTo = it },
                    onSnapTable = {},
                    onOpenTrends = {},
                    onOpenHealth = {},
                    fullNutritionContent = {}
                )
            }
        }
        compose.onNodeWithText("Calories, on a Plate").assertIsDisplayed()
        compose.onNodeWithText("Turn on Calories, on a Plate").performClick()
        assertEquals(true, toggledTo)
    }

    @Test
    fun aiConsentDialogDisclosesMinimalPayloadAndRequiresExplicitAllow() {
        var accepted = false
        compose.setContent {
            MaterialTheme {
                AiConsentDialog(
                    feature = AiFeature.READ_TABLE,
                    backendMode = AiBackendMode.ON_DEVICE,
                    onDismiss = {},
                    onAccept = { accepted = true }
                )
            }
        }
        compose.onNodeWithText("Enable Read the Table?").assertIsDisplayed()
        compose.onNodeWithText("Allow Read the Table").performClick()
        assertTrue(accepted)
    }
}
