package com.nouri.app

import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.roundToInt

const val MAX_CHAT_REPLY = 50_000
val chatProviders = listOf("ChatGPT", "Gemini", "Claude", "Other AI chat")

val mealChatPrompt = """
    Estimate the visible foods in this meal photo for a personal food journal.
    Return ONLY a JSON object in this exact format, without markdown or commentary:
    {"items":[{"name":"food name","serving":"entire visible portion, e.g. 1 cup (about 160 g)","calories":200,"protein":4,"carbs":40,"fat":2,"notes":"uncertainties"}],"notes":"overall uncertainties"}
    Replace the example with estimates from the actual photo; do not copy the example values.
    Count repeated pieces carefully, including partially obscured pieces. State the piece count in serving and count uncertainty in notes. Do not claim an exact count when unclear.
    Use one item per distinct food; do not count a dish and its components twice.
    All nutrition numbers are for the ENTIRE described portion, NOT per 100 g unless that is the actual portion. Protein, carbs and fat are in grams. Use JSON numbers, never strings or units in numeric fields.
    Include estimated portion weight when possible. Mention uncertainty about portions, oils, sauces and hidden ingredients. These are rough estimates, not medical advice or precise measurements.
    Do not claim to determine allergens or food safety. If you cannot recognize food, return {"items":[],"notes":"reason"} instead of inventing a meal.
    Limit to 20 foods, names/servings to 200 characters and notes to 2000 characters. All numbers must be nonnegative; calories <= 10000, protein/fat <= 1000 and carbs <= 2000 per item.
""".trimIndent()

fun parseChatReply(reply: String, provider: String): Suggestions {
    require(reply.length <= MAX_CHAT_REPLY) { "Reply is too long. Ask the AI for just the JSON (maximum 50,000 characters)." }
    require(provider in chatProviders) { "Choose the AI chat you used." }
    val text = reply.trim().removePrefix("\uFEFF")
    require(text.isNotBlank()) { "Paste the AI's reply first." }
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    require(start >= 0 && end > start) { "No JSON found. Copy the prompt into your AI chat and ask it to return that format." }
    val root = try {
        val reader = JSONTokener(text.substring(start, end + 1))
        val value = reader.nextValue()
        require(value is JSONObject && reader.nextClean() == '\u0000')
        value
    }
    catch (_: Exception) { throw IllegalArgumentException("The reply isn't valid JSON. Ask the AI to return only the JSON from the prompt.") }
    val items = root.optJSONArray("items") ?: throw IllegalArgumentException("Reply needs an items array. Ask the AI to use the copied prompt's format.")
    require(items.length() <= 20) { "Too many foods. Ask the AI for no more than 20 items." }
    fun textField(obj: JSONObject, key: String, limit: Int, required: Boolean = true): String {
        val raw = obj.opt(key)
        if (!required && (raw == null || raw == JSONObject.NULL)) return ""
        require(raw is String && raw.length <= limit && (!required || raw.isNotBlank())) { "Invalid $key field. Ask the AI to follow the copied prompt." }
        return raw.trim()
    }
    val source = "AI chat estimate ($provider); pasted and reviewed by user"
    val suggestions = (0 until items.length()).map { index ->
        val item = items.optJSONObject(index) ?: throw IllegalArgumentException("Food ${index + 1} isn't a JSON object.")
        fun nutrient(key: String, max: Double): Double {
            val raw = item.opt(key)
            require(raw is Number) { "Food ${index + 1}: $key must be a number without units. Ask the AI to fix its JSON." }
            val value = raw.toDouble()
            require(value.isFinite() && value in 0.0..max) { "Food ${index + 1}: $key is outside the supported range." }
            return value
        }
        NutritionSuggestion(Food(
            name = textField(item, "name", 200), serving = textField(item, "serving", 200),
            calories = nutrient("calories", 10000.0).roundToInt(), protein = nutrient("protein", 1000.0),
            carbs = nutrient("carbs", 2000.0), fat = nutrient("fat", 1000.0), source = source
        ), textField(item, "notes", 2000, required = false))
    }
    return Suggestions(suggestions, textField(root, "notes", 2000, required = false))
}
