package com.nouri.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DraftReliabilityTest {
    @get:Rule val compose = createComposeRule()
    @Test fun correctingHotdogCountUpdatesNutritionWithoutLogging() {
        val row = mutableStateOf(ReviewDraft("Hotdogs", "3 hotdogs", "450", "18", "6", "39", "AI chat estimate (ChatGPT)"))
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            DraftReviewEditor(row.value, false) { row.value = it }
        } } }
        compose.onNodeWithText("Count in AI estimate").performScrollTo().performTextReplacement("3")
        compose.runOnIdle { assertNull(row.value.food()) }
        compose.onNodeWithText("Count actually eaten").performScrollTo().performTextReplacement("4")
        compose.onNodeWithText("Adjusted food: 600 kcal", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(600, row.value.food()!!.calories) }
    }
    @Test fun atomicDraftPersistsUnfinishedEditsAndCanBeDiscarded() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "test-capture-draft.json"
        val store = CaptureDraftStore(context, name)
        try {
            store.clear()
            val d = CaptureDraft(date = "2026-10-24", mode = "photo", photoUri = "content://test/photo.jpg", meal = "Dinner",
                review = listOf(ReviewDraft("Rice", "cup", "205", "unfinished", "45", ".4", "Label")))
            store.write(d)
            assertEquals(d, CaptureDraftStore(context, name).read())
            store.clear()
            assertNull(CaptureDraftStore(context, name).read())
        } finally { store.clear() }
    }
    @Test fun reviewEditorKeepsInvalidInputInsteadOfResettingIt() {
        val row = mutableStateOf(ReviewDraft("Rice", "cup", "205", "4", "45", ".4", "Label"))
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            DraftReviewEditor(row.value, false) { row.value = it }
        } } }
        compose.onNodeWithText("Protein (g)").performScrollTo().performTextReplacement("unfinished")
        compose.onNodeWithText("Protein (g)").assertTextContains("unfinished")
        compose.runOnIdle { assertNull(row.value.baseFood()) }
    }
    @Test fun firstRunOffersRestoreWithoutSavingATemporaryProfile() {
        var restore = false
        var saved = false
        compose.setContent { MaterialTheme { ProfileForm(null, restore = { restore = true }) { saved = true } } }
        compose.onNodeWithText("Restore an existing journal").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(restore); assertFalse(saved) }
    }
}
