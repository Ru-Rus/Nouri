package com.nouri.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Before
import org.junit.After
import org.junit.Test
import java.io.File

class ChatHandoffTest {
    @Before @After fun clearTestDraft() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test_chat_draft", 0).edit().clear().commit()
    }
    @get:Rule val compose = createComposeRule()
    private val reply = """{"items":[{"name":"Rice","serving":"1 cup","calories":205,"protein":4,"carbs":45,"fat":0.4}],"notes":"Estimate"}"""

    @Test fun replySurvivesClosingAndReopeningForm() {
        val visible = mutableStateOf(true)
        compose.setContent {
            if (visible.value) MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { ChatHandoff(null, "test_chat_draft") {} }
            }
        }
        compose.onNodeWithText("AI reply (JSON)").performScrollTo().performTextInput(reply)
        compose.waitForIdle()
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { visible.value = true }
        compose.onNodeWithText("AI reply (JSON)").performScrollTo().assertTextContains(reply)
        compose.onNodeWithText("Clear pasted reply").performScrollTo().performClick()
        compose.onNodeWithText("Review pasted reply").performScrollTo().assertIsNotEnabled()
    }

    @Test fun pasteRequiresReviewAndSurvivesSavedStateRestoration() {
        var result: Suggestions? = null
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { ChatHandoff(null, "test_chat_draft") { result = it } } }
        }
        compose.onNodeWithText("Review pasted reply").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("AI reply (JSON)").performScrollTo().performTextInput(reply)
        compose.runOnIdle { assertNull(result) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Review pasted reply").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals("Rice", result!!.items.single().food.name)
            assertTrue(result!!.items.single().food.source.contains("ChatGPT"))
        }
    }
    @Test fun invalidReplyStaysInTheForm() {
        var imported = false
        compose.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { ChatHandoff(null, "test_chat_draft") { imported = true } } }
        }
        compose.onNodeWithText("AI reply (JSON)").performScrollTo().performTextInput("rice and beans")
        compose.onNodeWithText("Review pasted reply").performScrollTo().performClick()
        compose.onNodeWithText("No JSON found.", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertFalse(imported) }
    }
    @Test fun photoShareUsesAReencodedCopyAndReadOnlyGrant(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = File(context.cacheDir, "chat-photo-test.jpg")
        val bitmap = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        original.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        ExifInterface(original).apply { setLatLong(14.5, 121.0); saveAttributes() }
        try {
            val uri = prepareSharedPhoto(context, Uri.fromFile(original))
            val intent = mealShareIntent(context, uri)
            assertEquals(Intent.ACTION_SEND, intent.action)
            assertEquals("image/jpeg", intent.type)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(mealChatPrompt, intent.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
            context.contentResolver.openInputStream(uri)!!.use { assertNull(ExifInterface(it).latLong) }
            context.contentResolver.delete(uri, null, null)
        } finally { original.delete() }
    }
}
