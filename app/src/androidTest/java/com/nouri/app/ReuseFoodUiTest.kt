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
import java.time.LocalDate
import android.widget.DatePicker
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.ViewAction
import androidx.test.espresso.UiController
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.hamcrest.Matcher

class ReuseFoodUiTest {
    @get:Rule val compose = createComposeRule()
    private val entry = Entry(id = 1, date = "2026-10-17", name = "Rice", serving = "1 cup", calories = 205,
        protein = 4.0, carbs = 45.0, fat = .4, servings = 2.0, meal = "Lunch")

    @Test fun savesFoodAndCopiesToExplicitDateOnlyWhenTapped() {
        var libraryEntry: Entry? = null
        var copiedEntry: Entry? = null
        var targetDate: LocalDate? = null
        compose.setContent { MaterialTheme { EntryEditor(entry, {}, {},
            saveFood = { current, done -> libraryEntry = current; done() },
            repeat = { current, target -> copiedEntry = current; targetDate = target }) } }
        compose.onNodeWithText("Save to food library").performScrollTo().performClick()
        compose.onNodeWithText("Saved in your library").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Copy to date (YYYY-MM-DD)").performScrollTo().performTextReplacement("2026-10-22")
        compose.runOnIdle { assertNull(copiedEntry); assertEquals(entry, libraryEntry) }
        compose.onNodeWithText("Copy food to selected date").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 10, 22), targetDate); assertEquals(entry, copiedEntry) }
    }
    @Test fun calendarSelectsAnotherDayWithoutCopyingUntilConfirmed() {
        var destination: LocalDate? = null
        compose.setContent { MaterialTheme { EntryEditor(entry, {}, {}, { _, _ -> }, { _, target -> destination = target }) } }
        compose.onNodeWithText("Choose another date").performScrollTo().performClick()
        onView(isAssignableFrom(DatePicker::class.java)).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isAssignableFrom(DatePicker::class.java)
            override fun getDescription() = "Select October 24, 2026 in the calendar"
            override fun perform(controller: UiController, view: View) {
                (view as DatePicker).updateDate(2026, 9, 24)
                controller.loopMainThreadUntilIdle()
            }
        })
        onView(withText(android.R.string.ok)).perform(click())
        compose.runOnIdle { assertNull(destination) }
        compose.onNodeWithText("Copy to date (YYYY-MM-DD)").performScrollTo().assertTextContains("2026-10-24")
        compose.onNodeWithText("Copy food to selected date").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 10, 24), destination) }
    }
    @Test fun invalidDateCannotCopy() {
        compose.setContent { MaterialTheme { EntryEditor(entry, {}, {}, { _, _ -> }, { _, _ -> }) } }
        compose.onNodeWithText("Copy to date (YYYY-MM-DD)").performScrollTo().performTextReplacement("2026-02-30")
        compose.onNodeWithText("Copy food to selected date").performScrollTo().assertIsNotEnabled()
    }
}

