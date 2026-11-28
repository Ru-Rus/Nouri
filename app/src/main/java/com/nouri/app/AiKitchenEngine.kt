package com.nouri.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.roundToInt

/**
 * Phase 8: Privacy-First AI Kitchen Engine (PlateDiary 2.1-2.3 parity + Nouri's 3-Way Edge).
 *
 * Strict privacy guarantees:
 * 1. Every AI feature is OFF by default until explicitly enabled via a one-time consent dialog.
 * 2. Minimal payload only: never sends full table photos, faces, or GPS coordinates.
 * 3. 3-way flexible backend:
 *    - ON_DEVICE: 100% offline local classifier, Q&A, summarizer, and fallback (default, $0).
 *    - BYOK_API: Direct user-supplied Gemini / OpenAI / Anthropic key stored via Android Keystore AES-GCM.
 *    - CHAT_HANDOFF: Zero-API copy/paste prompt handoff to ChatGPT / Gemini / Claude ($0).
 */
enum class AiFeature(
    val id: String,
    val title: String,
    val shortSummary: String,
    val payloadDisclosure: String
) {
    READ_TABLE(
        id = "read_table",
        title = "Read the Table",
        shortSummary = "Suggests dish name, cuisine, 3 tags, and optional ~kcal without overwriting your words.",
        payloadDisclosure = "Sends ONLY downscaled dish cutout thumbnails (max 320px), the place name hint, and dish names you previously used at this place. Never sends your full table photo, faces, or GPS location."
    ),
    ASK_DIARY(
        id = "ask_diary",
        title = "Ask Diary",
        shortSummary = "Answer plain-English questions about your dishes, places, companions, weekdays, and spend.",
        payloadDisclosure = "Pre-filters locally on your phone first and sends ONLY matching text rows (dish names, dates, places, companions, prices). Never sends photos, faces, or GPS coordinates."
    ),
    HERE_AGAIN(
        id = "here_again",
        title = "Here Again",
        shortSummary = "Distills a one-line memory from your own past notes at a place.",
        payloadDisclosure = "Sends ONLY your own text notes and dish names recorded at this specific place. Never sends photos or location coordinates."
    ),
    SERVED_LETTER(
        id = "served_letter",
        title = "Served AI Letter",
        shortSummary = "Writes a closing letter for your Month or Year story and caches it offline once created.",
        payloadDisclosure = "Sends ONLY aggregate stats for the period (counts, top dish, regular place, top companion, personality). Cached locally so it never re-fetches."
    ),
    SMART_COLLECTION(
        id = "smart_collection",
        title = "Smart Collection Fallback",
        shortSummary = "Interprets leftover natural-language words that the local rule parser didn't recognize.",
        payloadDisclosure = "Sends ONLY your short rule sentence and your list of tag/cuisine names — zero photos, zero personal notes, zero location data."
    )
}

enum class AiBackendMode(val id: String, val label: String, val description: String) {
    ON_DEVICE("on_device", "On-Device Offline", "100% private & free. Runs locally with zero internet."),
    BYOK_API("byok_api", "BYOK Direct API", "Use your own Gemini, OpenAI, or Anthropic key (Keystore-encrypted)."),
    CHAT_HANDOFF("chat_handoff", "Zero-API Chat Handoff", "Copy minimal prompt to ChatGPT/Gemini/Claude & paste JSON back ($0).");

    companion object {
        fun byId(id: String?): AiBackendMode = entries.firstOrNull { it.id == id } ?: ON_DEVICE
    }
}

enum class ByokProvider(val id: String, val label: String, val defaultModel: String) {
    GEMINI("gemini", "Google Gemini", "gemini-2.0-flash"),
    OPENAI("openai", "OpenAI", "gpt-4o-mini"),
    ANTHROPIC("anthropic", "Anthropic Claude", "claude-3-5-haiku-latest");

    companion object {
        fun byId(id: String?): ByokProvider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/** Per-feature consent & AI Kitchen settings backed by SharedPreferences. */
class AiConsentStore(private val prefs: SharedPreferences) {
    fun hasConsent(feature: AiFeature): Boolean = prefs.getBoolean("ai_consent_${feature.id}", false)

    fun setConsent(feature: AiFeature, granted: Boolean) {
        prefs.edit { putBoolean("ai_consent_${feature.id}", granted) }
    }

    fun revokeAll() {
        prefs.edit {
            AiFeature.entries.forEach { putBoolean("ai_consent_${it.id}", false) }
        }
    }

    fun backendMode(): AiBackendMode = AiBackendMode.byId(prefs.getString("ai_backend_mode", AiBackendMode.ON_DEVICE.id))

    fun setBackendMode(mode: AiBackendMode) {
        prefs.edit { putString("ai_backend_mode", mode.id) }
    }

    fun byokProvider(): ByokProvider = ByokProvider.byId(prefs.getString("ai_byok_provider", ByokProvider.GEMINI.id))

    fun setByokProvider(provider: ByokProvider) {
        prefs.edit { putString("ai_byok_provider", provider.id) }
    }

    fun cachedServedLetter(periodKey: String): String? = prefs.getString("served_ai_letter_$periodKey", null)

    fun saveServedLetter(periodKey: String, letter: String) {
        prefs.edit { putString("served_ai_letter_$periodKey", letter.trim()) }
    }
}

/**
 * Encrypts user BYOK API keys at rest using Android Keystore AES-256-GCM.
 * Never persists raw keys in plaintext SharedPreferences.
 */
object SecureKeyVault {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "nouri_byok_aes_key_v1"
    private const val PREF_KEY_PREFIX = "enc_byok_key_"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    fun saveApiKey(context: Context, provider: ByokProvider, rawKey: String): Boolean {
        val prefs = context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit { remove(PREF_KEY_PREFIX + provider.id) }
            return true
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val encoded = "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ct, Base64.NO_WRAP)}"
            prefs.edit { putString(PREF_KEY_PREFIX + provider.id, encoded) }
            true
        }.getOrDefault(false)
    }

    fun loadApiKey(context: Context, provider: ByokProvider): String? {
        val prefs = context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
        val stored = prefs.getString(PREF_KEY_PREFIX + provider.id, null) ?: return null
        val parts = stored.split(":")
        if (parts.size != 2) return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    private const val BACKUP_PASSPHRASE_PREF_KEY = "enc_backup_passphrase_v1"

    /** Presence check only — avoids decrypting the key into memory just to show UI state. */
    fun hasApiKey(context: Context, provider: ByokProvider): Boolean =
        !context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
            .getString(PREF_KEY_PREFIX + provider.id, null).isNullOrBlank()

    /** Saves or clears the optional backup encryption passphrase in Android Keystore AES-256-GCM. */
    fun saveBackupPassphrase(context: Context, rawPassphrase: String): Boolean =
        saveEncryptedSecret(context, BACKUP_PASSPHRASE_PREF_KEY, rawPassphrase)

    fun loadBackupPassphrase(context: Context): String? =
        loadEncryptedSecret(context, BACKUP_PASSPHRASE_PREF_KEY)

    fun hasBackupPassphrase(context: Context): Boolean =
        !context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
            .getString(BACKUP_PASSPHRASE_PREF_KEY, null).isNullOrBlank()

    private fun saveEncryptedSecret(context: Context, prefKey: String, rawSecret: String): Boolean {
        val prefs = context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
        val trimmed = rawSecret.trim()
        if (trimmed.isEmpty()) {
            prefs.edit { remove(prefKey) }
            return true
        }
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val encoded = "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ct, Base64.NO_WRAP)}"
            prefs.edit { putString(prefKey, encoded) }
            true
        }.getOrDefault(false)
    }

    private fun loadEncryptedSecret(context: Context, prefKey: String): String? {
        val prefs = context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE)
        val stored = prefs.getString(prefKey, null) ?: return null
        val parts = stored.split(":")
        if (parts.size != 2) return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Removes every stored BYOK ciphertext and destroys the Keystore wrapping key. */
    fun eraseAll(context: Context) {
        context.getSharedPreferences("nouri_ai_keys", Context.MODE_PRIVATE).edit(commit = true) { clear() }
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
        }
    }
}

data class DishReadResult(
    val dishId: Long,
    val suggestedName: String,
    val cuisine: String,
    val tags: List<String>,
    val roughCalories: Int? = null,
    val sourceLabel: String = "On-device"
)

data class ReadTablePayload(
    val placeNameHint: String?,
    val priorDishNamesAtPlace: List<String>,
    val dishIds: List<Long>,
    val cutoutBase64ByDishId: Map<Long, String>,
    val includeRoughCalories: Boolean,
    val userFixHint: String? = null
)

enum class AskResultCardType { PLACE, DISH, MOMENT }

data class AskResultCard(
    val type: AskResultCardType,
    val id: Long,
    val title: String,
    val subtitle: String,
    val badge: String = ""
)

data class AskDiaryResult(
    val question: String,
    val answerText: String,
    val cards: List<AskResultCard>,
    val matchedRowCount: Int,
    val sourceLabel: String = "On-device"
)

/**
 * Pure, testable core for all Phase 8 AI Kitchen capabilities:
 * Read the Table, Fix a Read, Ask Diary, Here Again, Served Letter, and Smart Collection AI Fallback.
 */
object AiKitchenEngine {

    private data class FoodLexiconEntry(
        val keywords: List<String>,
        val canonicalName: String,
        val cuisine: String,
        val tags: List<String>,
        val roughKcal: Int,
        val category: String = DishCategory.FOOD
    )

    private val lexicon = listOf(
        FoodLexiconEntry(listOf("ramen", "tonkotsu", "shoyu", "miso noodle"), "Ramen", "Japanese", listOf("noodles", "broth", "comfort"), 580),
        FoodLexiconEntry(listOf("udon", "koya"), "Udon", "Japanese", listOf("noodles", "warm", "savory"), 460),
        FoodLexiconEntry(listOf("sushi", "nigiri", "sashimi", "maki", "omakase"), "Sushi Plate", "Japanese", listOf("seafood", "fresh", "rice"), 420),
        FoodLexiconEntry(listOf("katsu", "tonkatsu", "curry"), "Katsu Curry", "Japanese", listOf("crispy", "curry", "comfort"), 720),
        FoodLexiconEntry(listOf("sate", "satay", "skewer", "yakitori"), "Grilled Satay", "Indonesian", listOf("grilled", "skewers", "smoky"), 410),
        FoodLexiconEntry(listOf("nasi goreng", "fried rice"), "Nasi Goreng", "Indonesian", listOf("rice", "wok", "savory"), 560),
        FoodLexiconEntry(listOf("rendang", "padang"), "Beef Rendang", "Indonesian", listOf("spiced", "rich", "slow-cooked"), 610),
        FoodLexiconEntry(listOf("pho", "banh mi", "bun cha"), "Vietnamese Bowl", "Vietnamese", listOf("herbs", "broth", "fresh"), 480),
        FoodLexiconEntry(listOf("pad thai", "tom yum", "green curry", "thai"), "Thai Stir-Fry", "Thai", listOf("spicy", "aromatic", "tangy"), 540),
        FoodLexiconEntry(listOf("bibimbap", "kimchi", "bulgogi", "korean", "tteokbokki"), "Korean Plate", "Korean", listOf("fermented", "savory", "bold"), 550),
        FoodLexiconEntry(listOf("dim sum", "dumpling", "gyoza", "bao", "xiao long bao"), "Dumplings", "Chinese", listOf("steamed", "shareable", "savory"), 360),
        FoodLexiconEntry(listOf("pizza", "margherita", "pepperoni", "slice"), "Wood-Fired Pizza", "Italian", listOf("baked", "cheese", "shareable"), 680),
        FoodLexiconEntry(listOf("pasta", "carbonara", "bolognese", "ragu", "spaghetti", "lasagna"), "Pasta", "Italian", listOf("pasta", "comfort", "savory"), 620),
        FoodLexiconEntry(listOf("burger", "cheeseburger", "fries", "slider"), "Burger & Fries", "American", listOf("grilled", "comfort", "hearty"), 760),
        FoodLexiconEntry(listOf("steak", "tuna steak", "ribeye", "sirloin", "grill"), "Seared Steak", "Grill", listOf("seared", "protein", "main"), 520),
        FoodLexiconEntry(listOf("taco", "burrito", "quesadilla", "nachos"), "Tacos", "Mexican", listOf("spiced", "fresh", "handheld"), 490),
        FoodLexiconEntry(listOf("croissant", "pastry", "cake", "tiramisu", "tart", "gelato", "ice cream", "waffle"), "Bakery Treat", "Bakery", listOf("sweet", "dessert", "baked"), 340),
        FoodLexiconEntry(listOf("matcha", "latte", "espresso", "coffee", "cappuccino", "americano", "cold brew"), "Café Coffee", "Café", listOf("coffee", "drink", "roast"), 140, DishCategory.DRINK),
        FoodLexiconEntry(listOf("boba", "tea", "chai", "smoothie", "juice", "soda", "cocktail", "beer", "wine"), "Craft Drink", "Beverage", listOf("drink", "refreshing", "cold"), 180, DishCategory.DRINK),
        FoodLexiconEntry(listOf("salad", "poke", "bowl", "avocado", "toast"), "Fresh Bowl", "Contemporary", listOf("fresh", "light", "greens"), 390)
    )

    /**
     * Strict PlateDiary "Read the Table" merge rule:
     * - NEVER overwrites a manually typed dish name.
     * - Places the AI suggestion in `aiSuggestedName` so it sits beside the name as a one-tap chip.
     * - Only sets rough `~kcal` when `trackCalories == true` and the dish has no calories yet.
     */
    fun applyReadResult(
        dish: DishSaveEntity,
        result: DishReadResult,
        trackCalories: Boolean
    ): DishSaveEntity {
        val cleanSuggestion = result.suggestedName.trim().take(60)
        val nextCuisine = dish.cuisine.ifBlank { result.cuisine.trim().take(40) }
        val nextCalories = if (trackCalories && dish.calories == null) result.roughCalories else dish.calories
        return dish.copy(
            // Preserve user's typed name unconditionally!
            name = dish.name,
            aiSuggestedName = cleanSuggestion.ifBlank { dish.aiSuggestedName },
            cuisine = nextCuisine,
            calories = nextCalories
        )
    }

    /**
     * Merges up to 3 suggested tags with existing dish tags without duplicates.
     */
    fun mergeSuggestedTags(existingTags: List<String>, suggestedTags: List<String>): List<String> {
        val seen = existingTags.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toMutableSet()
        val out = existingTags.map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
        suggestedTags.map { it.trim().lowercase().removePrefix("#") }
            .filter { it.isNotBlank() }
            .take(3)
            .forEach { tag ->
                if (seen.add(tag)) out += tag
            }
        return out
    }

    /**
     * Collects prior dish names used at the same place so Read the Table stays consistent
     * with the user's own vocabulary (PlateDiary 2.2 parity).
     */
    fun priorDishNamesAtPlace(placeId: Long?, allMoments: List<MomentFull>): List<String> {
        if (placeId == null) return emptyList()
        return allMoments
            .filter { it.moment.placeId == placeId }
            .flatMap { it.dishes }
            .map { it.dish.name.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { entry ->
                allMoments.asSequence()
                    .filter { it.moment.placeId == placeId }
                    .flatMap { it.dishes.asSequence() }
                    .map { it.dish.name.trim() }
                    .first { it.equals(entry.key, ignoreCase = true) }
            }
            .take(15)
    }

    /**
     * Builds the minimal Read the Table payload (downscaled <=320px dish cutouts ONLY;
     * never full table photo, faces, or GPS).
     */
    fun buildMinimalReadPayload(
        moment: MomentFull,
        allMoments: List<MomentFull>,
        mediaVault: MediaVault,
        trackCalories: Boolean,
        targetDishIds: List<Long>? = null,
        userFixHint: String? = null
    ): ReadTablePayload {
        val dishes = if (targetDishIds.isNullOrEmpty()) moment.dishes
        else moment.dishes.filter { it.dish.id in targetDishIds }
        val cutouts = LinkedHashMap<Long, String>()
        dishes.forEach { df ->
            val f = mediaVault.resolve(df.dish.thumbnailPath ?: df.dish.cutoutPath)
            if (f != null && f.exists()) {
                encodeDownscaledCutoutBase64(f, maxDim = 320)?.let { cutouts[df.dish.id] = it }
            }
        }
        return ReadTablePayload(
            placeNameHint = moment.place?.name?.takeIf { it.isNotBlank() },
            priorDishNamesAtPlace = priorDishNamesAtPlace(moment.moment.placeId, allMoments),
            dishIds = dishes.map { it.dish.id },
            cutoutBase64ByDishId = cutouts,
            includeRoughCalories = trackCalories,
            userFixHint = userFixHint?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    private fun encodeDownscaledCutoutBase64(file: File, maxDim: Int): String? = runCatching {
        val bmp = BitmapMemoryPool.decodeDownsampled(file, maxDim) ?: return null
        val scale = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height, 1f)
        val scaled = if (scale < 1f) {
            bmp.scale(
                (bmp.width * scale).roundToInt().coerceAtLeast(1),
                (bmp.height * scale).roundToInt().coerceAtLeast(1)
            ).also { if (it !== bmp) bmp.recycle() }
        } else bmp
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
        scaled.recycle()
        Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    /**
     * On-Device Offline Read the Table (zero internet, zero cost):
     * - Prioritizes user's Fix-a-Read words first when provided.
     * - Matches prior dish vocabulary used at that place for consistency.
     * - Uses category, place/moment hints, and dish notes against our built-in culinary lexicon.
     * - Emits rough `~kcal` ONLY when `trackCalories == true`.
     */
    fun readTableOnDevice(
        moment: MomentFull,
        allMoments: List<MomentFull>,
        trackCalories: Boolean,
        targetDishId: Long? = null,
        userFixHint: String? = null
    ): List<DishReadResult> {
        val priorNames = priorDishNamesAtPlace(moment.moment.placeId, allMoments)
        val targets = if (targetDishId != null) moment.dishes.filter { it.dish.id == targetDishId } else moment.dishes
        val placeHint = moment.place?.name.orEmpty()
        val momentHint = "${moment.moment.title} ${moment.moment.note} ${moment.moment.mealType}"

        return targets.mapIndexed { idx, df ->
            val d = df.dish
            val fix = userFixHint?.trim().orEmpty()
            val combinedText = listOf(fix, d.name, d.notes, placeHint, momentHint).joinToString(" ").lowercase()

            // 1. User Fix-a-Read takes top priority
            val lexMatch = lexicon.firstOrNull { entry -> entry.keywords.any { kw -> combinedText.contains(kw) } }
            val priorMatch = priorNames.firstOrNull { prior ->
                fix.isNotBlank() && prior.contains(fix, ignoreCase = true)
            } ?: if (d.name.isBlank() && fix.isBlank()) priorNames.getOrNull(idx) else null

            val suggestedName = when {
                fix.isNotBlank() -> fix.replaceFirstChar { it.uppercase() }
                priorMatch != null -> priorMatch
                lexMatch != null -> lexMatch.canonicalName
                d.category == DishCategory.DRINK -> "Table Drink"
                d.category == DishCategory.OTHER -> "Table Side"
                moment.moment.isHomeCooked -> "Home-Cooked Plate"
                placeHint.isNotBlank() -> "$placeHint Dish"
                else -> "${moment.moment.mealType} Plate"
            }

            val cuisine = when {
                lexMatch != null -> lexMatch.cuisine
                d.cuisine.isNotBlank() -> d.cuisine
                d.category == DishCategory.DRINK -> "Beverage"
                moment.moment.isHomeCooked -> "Home Kitchen"
                else -> "House Special"
            }

            val tags = buildList {
                if (lexMatch != null) addAll(lexMatch.tags)
                else {
                    add(moment.moment.mealType.lowercase())
                    if (d.category == DishCategory.DRINK) add("drink") else add("savory")
                    if (moment.moment.isHomeCooked) add("home-cooked") else add("table-save")
                }
            }.distinct().take(3)

            val kcal = if (!trackCalories) null else {
                lexMatch?.roughKcal ?: when (d.category) {
                    DishCategory.DRINK -> 150
                    DishCategory.OTHER -> 220
                    else -> when (moment.moment.mealType) {
                        "Breakfast" -> 420
                        "Snack" -> 260
                        "Dinner" -> 620
                        else -> 510
                    }
                }
            }

            DishReadResult(
                dishId = d.id,
                suggestedName = suggestedName,
                cuisine = cuisine,
                tags = tags,
                roughCalories = kcal,
                sourceLabel = if (fix.isNotBlank()) "Fix a Read (On-device)" else "On-device"
            )
        }
    }

    /**
     * Parses a JSON response from BYOK API or Zero-API Chat Handoff for Read the Table.
     * Supports either a JSON object `{"dishes":[...]}` or a direct JSON array `[...]`.
     */
    fun parseReadTableJson(
        rawText: String,
        fallbackDishIds: List<Long>,
        trackCalories: Boolean,
        sourceLabel: String
    ): List<DishReadResult> {
        val cleaned = extractJsonBlock(rawText)
        val arr = if (cleaned.startsWith("[")) JSONArray(cleaned)
        else JSONObject(cleaned).optJSONArray("dishes") ?: JSONArray()
        val results = mutableListOf<DishReadResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val dishId = obj.optLong("dishId", fallbackDishIds.getOrElse(i) { 0L })
            val name = obj.optString("name", obj.optString("suggestedName", "")).trim()
            if (name.isBlank()) continue
            val cuisine = obj.optString("cuisine", "").trim()
            val tagsArr = obj.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        tagsArr.optString(t).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }.take(3)
            val kcal = if (trackCalories && obj.has("calories") && !obj.isNull("calories")) {
                obj.optInt("calories", -1).takeIf { it in 10..4000 }
            } else null
            results += DishReadResult(
                dishId = dishId,
                suggestedName = name,
                cuisine = cuisine,
                tags = tags,
                roughCalories = kcal,
                sourceLabel = sourceLabel
            )
        }
        return results
    }

    // -------------------------------------------------------------------------
    // Ask Diary (Local pre-filter + Deterministic Q&A + Suggested Prompts)
    // -------------------------------------------------------------------------

    /**
     * Generates up to 6 personalized suggested Ask Diary prompts built locally from the user's real tables.
     */
    fun suggestedAskPrompts(
        moments: List<MomentFull>,
        places: List<PlaceEntity>,
        companions: List<CompanionEntity>
    ): List<String> {
        val prompts = mutableListOf<String>()
        val topDish = moments.flatMap { it.dishes }
            .map { it.dish.name.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }?.key
        if (topDish != null) prompts += "Where did I last have $topDish?"

        val topCompanion = moments.flatMap { it.companions }
            .groupingBy { it.name }
            .eachCount()
            .maxByOrNull { it.value }?.key ?: companions.firstOrNull()?.name
        if (topCompanion != null) prompts += "Where do I usually go with $topCompanion?"

        val topPlace = places.firstOrNull { it.status == PlaceStatus.VISITED }?.name
        if (topPlace != null) prompts += "What should I order at $topPlace?"

        prompts += "My best-rated dishes this year"
        prompts += "What were my priciest dinners?"
        prompts += "Weekend favorites"
        return prompts.distinct().take(6)
    }

    /**
     * Local pre-filter: returns only moments relevant to the user's question
     * so BYOK / Chat Handoff never sees the entire diary.
     */
    fun preFilterMomentsForQuestion(
        question: String,
        moments: List<MomentFull>,
        today: LocalDate = LocalDate.now()
    ): List<MomentFull> {
        val q = question.lowercase()
        val weekdays = DayOfWeek.entries.filter { dow ->
            q.contains(dow.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase()) ||
                q.contains(dow.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase())
        }.toSet()
        val wantsWeekend = q.contains("weekend")
        val wantsWeekday = q.contains("weekday")
        val mealFilter = listOf("breakfast", "lunch", "dinner", "snack").firstOrNull { q.contains(it) }
        val wantsThisYear = q.contains("this year") || q.contains(today.year.toString())
        val wantsThisMonth = q.contains("this month")
        val wantsThisWeek = q.contains("this week")
        val wantsHomeCooked = q.contains("home cooked") || q.contains("home-cooked") || q.contains("homemade")
        val wantsPriced = listOf("price", "priciest", "expensive", "cheap", "spent", "spend", "cost", "worth", "bang for buck").any { q.contains(it) }

        val stopWords = setOf(
            "where", "when", "what", "who", "did", "do", "does", "have", "had", "last", "time", "usually",
            "go", "with", "my", "the", "a", "an", "in", "at", "on", "to", "for", "of", "and", "or", "is",
            "are", "was", "were", "this", "year", "month", "week", "best", "rated", "top", "dishes", "dish",
            "food", "places", "place", "priciest", "expensive", "cheapest", "most", "should", "order", "eat",
            "ate", "favorite", "favorites", "favourite", "dinner", "dinners", "lunch", "breakfast", "snack",
            "weekend", "weekday", "spent", "spend", "cost", "worth", "it", "bang", "buck"
        )
        val keywords = Regex("[a-z0-9]+").findAll(q).map { it.value }
            .filter { it.length >= 2 && it !in stopWords }
            .toList()

        return moments.filter { m ->
            val mDate = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()
            if (wantsThisYear && mDate != null && mDate.year != today.year) return@filter false
            if (wantsThisMonth && mDate != null && (mDate.year != today.year || mDate.month != today.month)) return@filter false
            if (wantsThisWeek && mDate != null && mDate.isBefore(today.minusDays(7))) return@filter false
            if (weekdays.isNotEmpty() && mDate != null && mDate.dayOfWeek !in weekdays) return@filter false
            if (wantsWeekend && mDate != null && mDate.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) return@filter false
            if (wantsWeekday && mDate != null && mDate.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) return@filter false
            if (mealFilter != null && !m.moment.mealType.equals(mealFilter, ignoreCase = true)) return@filter false
            if (wantsHomeCooked && !m.moment.isHomeCooked) return@filter false
            if (wantsPriced && m.dishes.none { (it.dish.priceMinorUnits ?: 0L) > 0L }) return@filter false

            if (keywords.isEmpty()) true
            else {
                val haystack = buildString {
                    append(m.place?.name.orEmpty()).append(' ')
                    append(m.place?.city.orEmpty()).append(' ')
                    append(m.stamp?.name.orEmpty()).append(' ')
                    append(m.moment.title).append(' ')
                    append(m.moment.note).append(' ')
                    m.companions.forEach { append(it.name).append(' ') }
                    m.dishes.forEach { d ->
                        append(d.dish.name).append(' ')
                        append(d.dish.cuisine).append(' ')
                        append(d.dish.notes).append(' ')
                        d.tags.forEach { append(it.name).append(' ') }
                    }
                }.lowercase()
                keywords.any { kw -> haystack.contains(kw) }
            }
        }
    }

    /**
     * Plain-English Ask Diary Q&A engine (runs completely offline, knows weekdays, meal times, prices,
     * companions, ratings, and returns tappable Place, Dish Save, and Moment cards).
     */
    fun askDiaryOnDevice(
        question: String,
        moments: List<MomentFull>,
        places: List<PlaceEntity>,
        companions: List<CompanionEntity>,
        today: LocalDate = LocalDate.now()
    ): AskDiaryResult {
        val trimmed = question.trim()
        if (trimmed.isBlank()) {
            return AskDiaryResult(
                question = trimmed,
                answerText = "Ask anything about your dishes, places, companions, weekdays, or dining spend.",
                cards = emptyList(),
                matchedRowCount = 0
            )
        }
        val q = trimmed.lowercase()
        val matched = preFilterMomentsForQuestion(trimmed, moments, today)
            .sortedByDescending { it.moment.capturedAt }

        if (matched.isEmpty()) {
            return AskDiaryResult(
                question = trimmed,
                answerText = "I couldn't find matching tables for \"$trimmed\" yet. Try another dish, place, weekday, or companion name.",
                cards = emptyList(),
                matchedRowCount = 0
            )
        }

        // Companion query ("usually go with Ana")
        val matchedCompanion = companions.firstOrNull { q.contains(it.name.lowercase()) }
        if (matchedCompanion != null) {
            val withThem = matched.filter { m -> m.companions.any { it.id == matchedCompanion.id } }
            val topPlaces = withThem.mapNotNull { it.place }
                .groupingBy { it.id }
                .eachCount()
                .entries.sortedByDescending { it.value }
            val cards = topPlaces.take(3).mapNotNull { (pid, count) ->
                val p = places.firstOrNull { it.id == pid } ?: return@mapNotNull null
                AskResultCard(AskResultCardType.PLACE, p.id, p.name, "$count shared ${if (count == 1) "table" else "tables"} with ${matchedCompanion.name}", "${count}×")
            } + withThem.take(2).map { m ->
                AskResultCard(AskResultCardType.MOMENT, m.moment.id, m.place?.name ?: m.moment.mealType, "${m.moment.date} · ${m.dishes.size} saves", m.moment.mealType)
            }
            val topPlaceName = topPlaces.firstOrNull()?.let { (pid, c) ->
                places.firstOrNull { it.id == pid }?.let { "${it.name} (${c}×)" }
            }
            val answer = if (topPlaceName != null) {
                "With ${matchedCompanion.name}, you've shared ${withThem.size} tables — your go-to spot is $topPlaceName."
            } else {
                "You've shared ${withThem.size} tables with ${matchedCompanion.name}."
            }
            return AskDiaryResult(trimmed, answer, cards, withThem.size)
        }

        // Priciest / spend / cheap / worth-it query
        if (listOf("priciest", "expensive", "spent", "spend", "cost", "cheap", "worth", "bang for buck").any { q.contains(it) }) {
            val pricedDishes = matched.flatMap { m ->
                m.dishes.filter { (it.dish.priceMinorUnits ?: 0L) > 0L }.map { df -> df to m }
            }
            val sorted = when {
                q.contains("cheap") -> pricedDishes.sortedBy { it.first.dish.priceMinorUnits ?: Long.MAX_VALUE }
                q.contains("worth") || q.contains("bang") -> pricedDishes.sortedByDescending { (df, _) ->
                    val priceMajor = ((df.dish.priceMinorUnits ?: 100L) / 100.0).coerceAtLeast(1.0)
                    (df.dish.rating.coerceAtLeast(1) * 10.0) / priceMajor
                }
                else -> pricedDishes.sortedByDescending { it.first.dish.priceMinorUnits ?: 0L }
            }
            val byCurrency = pricedDishes.groupBy { (df, m) -> df.dish.currencyCode ?: m.moment.currencyCode }
                .mapValues { (_, list) -> list.sumOf { it.first.dish.priceMinorUnits ?: 0L } }
            val totalsText = byCurrency.entries.joinToString(" · ") { (cur, sum) ->
                CurrencyFormat.formatMinor(sum, cur)
            }
            val cards = sorted.take(4).map { (df, m) ->
                val cur = df.dish.currencyCode ?: m.moment.currencyCode
                val priceStr = CurrencyFormat.formatMinor(df.dish.priceMinorUnits ?: 0L, cur)
                AskResultCard(
                    AskResultCardType.DISH,
                    df.dish.id,
                    df.dish.name.ifBlank { "Table save" },
                    "${m.place?.name ?: m.moment.mealType} · ${m.moment.date}",
                    priceStr
                )
            }
            val top = sorted.firstOrNull()
            val topLabel = top?.let { (df, m) ->
                val cur = df.dish.currencyCode ?: m.moment.currencyCode
                "${df.dish.name.ifBlank { "dish" }} (${CurrencyFormat.formatMinor(df.dish.priceMinorUnits ?: 0L, cur)}) at ${m.place?.name ?: m.moment.mealType}"
            }
            val answer = buildString {
                if (topLabel != null) append("Top match: $topLabel. ")
                if (totalsText.isNotBlank()) append("Matched spend across ${pricedDishes.size} priced saves: $totalsText.")
            }
            return AskDiaryResult(trimmed, answer.ifBlank { "Found ${matched.size} matching tables." }, cards, matched.size)
        }

        // Best-rated / favorite / order again query
        if (listOf("best", "top", "favorite", "favourite", "5 star", "order at", "should i order").any { q.contains(it) }) {
            val topDishes = matched.flatMap { m -> m.dishes.map { df -> df to m } }
                .sortedWith(
                    compareByDescending<Pair<DishSaveFull, MomentFull>> { it.first.dish.rating }
                        .thenByDescending { if (it.first.dish.favorite) 1 else 0 }
                        .thenByDescending { it.second.moment.capturedAt }
                )
            val cards = topDishes.take(4).map { (df, m) ->
                val stars = if (df.dish.rating > 0) "★".repeat(df.dish.rating) else if (df.dish.favorite) "♥" else ""
                AskResultCard(
                    AskResultCardType.DISH,
                    df.dish.id,
                    df.dish.name.ifBlank { "Table save" },
                    "${m.place?.name ?: m.moment.mealType} · ${m.moment.date}",
                    stars
                )
            }
            val summaryNames = topDishes.take(3).map { it.first.dish.name.ifBlank { "Table save" } }.distinct()
            val answer = "Your standout picks (${matched.size} matching tables): ${summaryNames.joinToString(", ")}."
            return AskDiaryResult(trimmed, answer, cards, matched.size)
        }

        // Default / "Where did I last have X?" / recency query
        val latest = matched.first()
        val matchingDishes = matched.flatMap { m -> m.dishes.map { df -> df to m } }
            .filter { (df, _) ->
                val dn = df.dish.name.lowercase()
                dn.isNotBlank() && q.split(" ").any { tok -> tok.length >= 3 && dn.contains(tok) }
            }
        val leadDish = matchingDishes.firstOrNull()
        val answer = if (leadDish != null) {
            val (df, m) = leadDish
            "You last had ${df.dish.name} on ${m.moment.date} (${m.moment.mealType}) at ${m.place?.name ?: "home kitchen"} — ${matched.size} matching ${if (matched.size == 1) "table" else "tables"} total."
        } else {
            "Found ${matched.size} matching ${if (matched.size == 1) "table" else "tables"}. Most recent: ${latest.place?.name ?: latest.moment.mealType} on ${latest.moment.date} (${latest.dishes.size} saves)."
        }

        val cards = buildList {
            latest.place?.let { p ->
                add(AskResultCard(AskResultCardType.PLACE, p.id, p.name, p.city.ifBlank { "Visited place" }, "Latest"))
            }
            leadDish?.let { (df, m) ->
                add(AskResultCard(AskResultCardType.DISH, df.dish.id, df.dish.name, "${m.moment.date} · ${m.place?.name ?: m.moment.mealType}", if (df.dish.rating > 0) "${df.dish.rating}★" else ""))
            }
            matched.take(3).forEach { m ->
                add(AskResultCard(AskResultCardType.MOMENT, m.moment.id, m.place?.name ?: m.moment.mealType, "${m.moment.date} · ${m.dishes.size} saves", m.moment.mealType))
            }
        }.distinctBy { "${it.type}_${it.id}" }.take(5)

        return AskDiaryResult(trimmed, answer, cards, matched.size)
    }

    // -------------------------------------------------------------------------
    // Here Again (One-line place summary distilled from user's own notes)
    // -------------------------------------------------------------------------

    fun distillHereAgainOnDevice(place: PlaceEntity, placeMoments: List<MomentFull>): String {
        val memory = MomentGrouping.buildReturnVisitMemory(placeMoments)
        val notes = buildList {
            if (place.notes.isNotBlank()) add(place.notes.trim())
            placeMoments.sortedByDescending { it.moment.capturedAt }.forEach { m ->
                if (m.moment.note.isNotBlank()) add(m.moment.note.trim())
                m.dishes.forEach { d -> if (d.dish.notes.isNotBlank()) add(d.dish.notes.trim()) }
            }
        }.distinct()

        val parts = mutableListOf<String>()
        memory?.usualDish?.let { parts += "Go-to: $it" }
        memory?.lovedDishes?.firstOrNull()?.takeIf { it != memory.usualDish }?.let { parts += "Loved: $it" }
        memory?.skipDishes?.firstOrNull()?.let { parts += "Skip: $it" }
        notes.firstOrNull()?.let { n -> parts += "\"${n.take(65)}\"" }

        return if (parts.isEmpty()) {
            "Visited ${placeMoments.size}× — add a quick dish note next time to remember your order."
        } else {
            parts.joinToString(" · ")
        }
    }

    // -------------------------------------------------------------------------
    // Served AI Letter (Local narrative composer + offline cache key)
    // -------------------------------------------------------------------------

    fun composeServedAiLetterOnDevice(story: ServedStory): String {
        val dishLine = story.dishOfPeriod?.let { "You kept coming back to ${it.first} (${it.second}×)" }
            ?: "You explored a fresh mix of plates"
        val placeLine = story.regularPlace?.let { "making ${it.first} feel like your regular corner (${it.second} visits)" }
            ?: "wandering across ${story.uniquePlaces.coerceAtLeast(1)} different tables"
        val companyLine = story.topCompanion?.let { " with ${it.first} across the table most often (${it.second} meals)" }
            ?: " mostly savoring quiet solo meals"
        val newSpotLine = if (story.newPlacesCount > 0) {
            " Along the way, you opened the door to ${story.newPlacesCount} brand-new ${if (story.newPlacesCount == 1) "spot" else "spots"}."
        } else ""
        return "Dear ${story.periodLabel} table — $dishLine, $placeLine$companyLine.$newSpotLine Through ${story.totalSaves} saves and ${story.totalTables} tables, you earned your chapter as ${story.personalityTitle}. Keep the table warm."
    }

    // -------------------------------------------------------------------------
    // Smart Collection AI Fallback (Interprets leftover prompt tokens)
    // -------------------------------------------------------------------------

    fun refineSmartRuleOnDevice(
        baseRule: SmartCollectionRule,
        availableTags: List<String>,
        availableCuisines: List<String>
    ): SmartCollectionRule {
        if (baseRule.keywords.isEmpty()) return baseRule
        val remainingKeywords = mutableListOf<String>()
        var minRating = baseRule.minRating
        var category = baseRule.category
        var favoritesOnly = baseRule.favoritesOnly
        var homeCookedFilter = baseRule.homeCookedFilter
        var maxPriceMinor = baseRule.maxPriceMinor

        baseRule.keywords.forEach { raw ->
            val tok = raw.lowercase()
            when {
                tok in setOf("coffee", "cafe", "café", "boba", "tea", "cocktail", "wine", "beer", "latte", "matcha") -> {
                    category = category ?: DishCategory.DRINK
                    remainingKeywords += tok
                }
                tok in setOf("amazing", "best", "great", "epic", "elite") -> {
                    minRating = maxOf(minRating ?: 0, 4)
                }
                tok in setOf("fave", "faves", "heart", "hearted") -> {
                    favoritesOnly = true
                }
                tok in setOf("homemade", "kitchen", "diy") -> {
                    homeCookedFilter = true
                }
                tok in setOf("cheap", "budget", "affordable") -> {
                    maxPriceMinor = maxPriceMinor ?: 1500L
                }
                availableTags.any { it.equals(tok, ignoreCase = true) } ||
                    availableCuisines.any { it.contains(tok, ignoreCase = true) } -> {
                    remainingKeywords += tok
                }
                else -> remainingKeywords += raw
            }
        }
        return baseRule.copy(
            minRating = minRating,
            favoritesOnly = favoritesOnly,
            category = category,
            homeCookedFilter = homeCookedFilter,
            maxPriceMinor = maxPriceMinor,
            keywords = remainingKeywords.distinct()
        )
    }

    // -------------------------------------------------------------------------
    // Minimal Prompts for BYOK Direct API & Zero-API Chat Handoff
    // -------------------------------------------------------------------------

    fun buildReadTablePrompt(payload: ReadTablePayload): String = buildString {
        appendLine("You are Nouri's visual food memory assistant. Identify each dish cutout concisely.")
        payload.placeNameHint?.let { appendLine("Place hint: $it") }
        if (payload.priorDishNamesAtPlace.isNotEmpty()) {
            appendLine("Reuse these dish names if they match: ${payload.priorDishNamesAtPlace.joinToString(", ")}")
        }
        payload.userFixHint?.let { appendLine("User correction (prioritize these words): $it") }
        appendLine("Dish IDs in order: ${payload.dishIds.joinToString(", ")}")
        val calField = if (payload.includeRoughCalories) ", \"calories\": 450" else ""
        appendLine("Return ONLY valid JSON: {\"dishes\":[{\"dishId\":1,\"name\":\"Dish Name\",\"cuisine\":\"Cuisine\",\"tags\":[\"tag1\",\"tag2\",\"tag3\"]$calField}]}")
    }

    fun buildAskDiaryPrompt(question: String, filteredMoments: List<MomentFull>): String = buildString {
        appendLine("Answer the user's question concisely using ONLY these pre-filtered food diary rows:")
        appendLine("Question: $question")
        filteredMoments.take(25).forEach { m ->
            val dishes = m.dishes.joinToString("; ") { df ->
                val price = df.dish.priceMinorUnits?.let { " " + CurrencyFormat.formatMinor(it, df.dish.currencyCode ?: m.moment.currencyCode) }.orEmpty()
                val rating = if (df.dish.rating > 0) " ${df.dish.rating}★" else ""
                "${df.dish.name.ifBlank { "other" }}$rating$price"
            }
            val comps = if (m.companions.isEmpty()) "solo" else m.companions.joinToString(",") { it.name }
            appendLine("- ${m.moment.date} (${m.moment.mealType}) @ ${m.place?.name ?: "Home"} with $comps: $dishes")
        }
        appendLine("Respond in 1-3 warm, factual sentences.")
    }

    fun buildHereAgainPrompt(place: PlaceEntity, placeMoments: List<MomentFull>): String = buildString {
        appendLine("Distill ONE short sentence (<=110 chars) reminding the diner what to remember at ${place.name}:")
        if (place.notes.isNotBlank()) appendLine("Place note: ${place.notes}")
        placeMoments.take(10).forEach { m ->
            val line = m.dishes.joinToString(", ") { "${it.dish.name.ifBlank { "dish" }} (${it.dish.rating}★ ${it.dish.notes})" }
            appendLine("- ${m.moment.date}: ${m.moment.note} | $line")
        }
    }

    fun buildServedLetterPrompt(story: ServedStory): String = buildString {
        appendLine("Write a warm 3-sentence closing letter for a food diary recap (no emojis, no bullet points):")
        appendLine("Period: ${story.periodLabel} · ${story.totalSaves} saves · ${story.totalTables} tables · ${story.uniquePlaces} places · ${story.newPlacesCount} new places")
        story.dishOfPeriod?.let { appendLine("Dish of period: ${it.first} (${it.second}×)") }
        story.regularPlace?.let { appendLine("Regular place: ${it.first} (${it.second} visits)") }
        story.topCompanion?.let { appendLine("Top companion: ${it.first} (${it.second} tables)") }
        appendLine("Table personality: ${story.personalityTitle}")
    }

    internal fun extractJsonBlock(raw: String): String {
        val trimmed = raw.trim()
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(trimmed)?.groupValues?.get(1)?.trim()
        if (!fence.isNullOrBlank()) return fence
        val objStart = trimmed.indexOf('{')
        val arrStart = trimmed.indexOf('[')
        return when {
            arrStart != -1 && (objStart == -1 || arrStart < objStart) -> trimmed.substring(arrStart, trimmed.lastIndexOf(']').coerceAtLeast(arrStart) + 1)
            objStart != -1 -> trimmed.substring(objStart, trimmed.lastIndexOf('}').coerceAtLeast(objStart) + 1)
            else -> trimmed
        }
    }
}

/**
 * Direct BYOK HTTPS client supporting Gemini, OpenAI, and Anthropic without extra third-party SDKs.
 * Strictly sends only the already-sanitized minimal text/cutout payload.
 */
object ByokAiClient {
    suspend fun callTextOrCutouts(
        provider: ByokProvider,
        apiKey: String,
        prompt: String,
        cutoutBase64Images: List<String> = emptyList()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (provider) {
                ByokProvider.GEMINI -> callGemini(apiKey, prompt, cutoutBase64Images)
                ByokProvider.OPENAI -> callOpenAi(apiKey, prompt, cutoutBase64Images)
                ByokProvider.ANTHROPIC -> callAnthropic(apiKey, prompt, cutoutBase64Images)
            }
        }
    }

    private fun callGemini(apiKey: String, prompt: String, images: List<String>): String {
        // The key travels in the x-goog-api-key header, never in the URL (URLs leak into logs).
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${ByokProvider.GEMINI.defaultModel}:generateContent")
        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            images.take(6).forEach { b64 ->
                put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
            }
        }
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        val raw = postJson(url, body.toString(), mapOf("x-goog-api-key" to apiKey))
        return JSONObject(raw)
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
            .trim()
    }

    private fun callOpenAi(apiKey: String, prompt: String, images: List<String>): String {
        val url = URL("https://api.openai.com/v1/chat/completions")
        val content = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", prompt))
            images.take(6).forEach { b64 ->
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64").put("detail", "low"))
                )
            }
        }
        val body = JSONObject()
            .put("model", ByokProvider.OPENAI.defaultModel)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
            .put("max_tokens", 500)
        val raw = postJson(url, body.toString(), mapOf("Authorization" to "Bearer $apiKey"))
        return JSONObject(raw)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
            .trim()
    }

    private fun callAnthropic(apiKey: String, prompt: String, images: List<String>): String {
        val url = URL("https://api.anthropic.com/v1/messages")
        val content = JSONArray().apply {
            images.take(6).forEach { b64 ->
                put(
                    JSONObject()
                        .put("type", "image")
                        .put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", b64))
                )
            }
            put(JSONObject().put("type", "text").put("text", prompt))
        }
        val body = JSONObject()
            .put("model", ByokProvider.ANTHROPIC.defaultModel)
            .put("max_tokens", 500)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        val raw = postJson(
            url,
            body.toString(),
            mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01")
        )
        return JSONObject(raw)
            .getJSONArray("content")
            .getJSONObject(0)
            .getString("text")
            .trim()
    }

    private fun postJson(url: URL, body: String, headers: Map<String, String>): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            // Never let a redirect re-send a key-bearing request to another location.
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            // Bounded read: an unbounded body could exhaust the heap (OOM).
            val responseText = stream?.use { NetIo.readBoundedText(it, NetIo.MAX_AI_RESPONSE_BYTES) }.orEmpty()
            check(code in 200..299) { "Provider returned HTTP $code" }
            responseText
        } finally {
            conn.disconnect()
        }
    }
}
