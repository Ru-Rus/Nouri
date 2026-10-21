package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class ChatReplyTest {
    private val meal = """{"items":[{"name":"Rice","serving":"1 cup","calories":205.4,"protein":4,"carbs":45,"fat":0.4,"notes":"Approximate portion"}],"notes":"Check oils"}"""

    @Test fun importsNumbersAndRecordsChosenChat() {
        val result = parseChatReply(meal, "Gemini")
        assertEquals("Rice", result.items.single().food.name)
        assertEquals(205, result.items.single().food.calories)
        assertTrue(result.items.single().food.source.contains("Gemini"))
        assertEquals("Check oils", result.notes)
    }
    @Test fun acceptsCodeFencesAndShortExplanatoryText() {
        val result = parseChatReply("Here is your estimate:\n```json\n$meal\n```", "ChatGPT")
        assertEquals(45.0, result.items.single().food.carbs, .001)
    }
    @Test fun acceptsEmptyNoFoodResultAndOptionalNotes() {
        assertTrue(parseChatReply("""{"items":[],"notes":"Not food"}""", "Claude").items.isEmpty())
        val result = parseChatReply(meal.replace(",\"notes\":\"Approximate portion\"", "").replace(",\"notes\":\"Check oils\"", ""), "Claude")
        assertEquals("", result.notes)
        assertEquals("", result.items.single().notes)
    }
    @Test fun rejectsMissingOrStringNutritionInsteadOfGuessing() {
        for (bad in listOf(meal.replace("\"protein\":4,", ""), meal.replace("\"protein\":4", "\"protein\":\"4g\""), meal.replace("205.4", "-1"), meal.replace("205.4", "10001"), meal.replace("\"fat\":0.4", "\"fat\":null"))) {
            assertThrows(IllegalArgumentException::class.java) { parseChatReply(bad, "ChatGPT") }
        }
    }
    @Test fun rejectsMalformedOversizedAndMultipleReplies() {
        for (bad in listOf("", "Looks like rice, 200 calories", "{broken}", meal + meal, " ".repeat(MAX_CHAT_REPLY + 1))) {
            assertThrows(IllegalArgumentException::class.java) { parseChatReply(bad, "ChatGPT") }
        }
    }
    @Test fun rejectsTooManyFoodsAndOversizedNames() {
        val item = """{"name":"Rice","serving":"cup","calories":200,"protein":4,"carbs":40,"fat":1}"""
        assertThrows(IllegalArgumentException::class.java) { parseChatReply("{\"items\":[${List(21) { item }.joinToString(",")}]}", "Gemini") }
        assertThrows(IllegalArgumentException::class.java) { parseChatReply(meal.replace("Rice", "R".repeat(201)), "Gemini") }
    }
    @Test fun pastedContentCannotOverrideAttribution() {
        val result = parseChatReply(meal.replace("\"items\":", "\"source\":\"Verified measurements\",\"items\":"), "Claude")
        assertTrue(result.items.single().food.source.startsWith("AI chat estimate (Claude)"))
    }
}
