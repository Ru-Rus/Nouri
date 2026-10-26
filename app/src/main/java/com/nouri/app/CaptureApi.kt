package com.nouri.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class NutritionSuggestion(val food: Food, val notes: String = "")
data class Suggestions(val items: List<NutritionSuggestion>, val notes: String)

internal fun Food.portion(amount: Double): Food = copy(
    serving = if (amount == 1.0) serving else "$amount × $serving",
    calories = (calories * amount).roundToInt(), protein = protein * amount,
    carbs = carbs * amount, fat = fat * amount, basisQuantity = basisQuantity?.times(amount)
)

private fun request(url: String): JSONObject {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "NouriPersonal/${BuildConfig.VERSION_NAME} (Android personal nutrition journal)")
        connection.setRequestProperty("Accept", "application/json")
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val text = stream?.use {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                require(output.size() <= 1024 * 1024) { "The service response was too large." }
            }
            val bytes = output.toByteArray()
            require(bytes.size <= 1024 * 1024) { "The service response was too large." }
            String(bytes, Charsets.UTF_8)
        }.orEmpty()
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (status !in 200..299) {
            if (status == 429) error("Product lookup is temporarily rate-limited. Wait a little before retrying, or create a custom food from the label.")
            if (status == 404) error("Product not found. Create a custom food from its label instead.")
            throw IllegalStateException(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Service returned HTTP $status. Please retry.")
        }
        return json ?: error("The service returned unreadable data.")
    } finally { connection.disconnect() }
}

suspend fun prepareSharedPhoto(context: Context, uri: Uri): Uri = withContext(Dispatchers.IO) {
    // Sharing a re-encoded copy excludes original EXIF/location metadata.
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0) { "This image could not be opened." }
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > 1600) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: error("This image could not be decoded.")
    val exif = context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
    val matrix = Matrix().apply {
        if (exif?.isFlipped == true) postScale(-1f, 1f)
        postRotate((exif?.rotationDegrees ?: 0).toFloat())
    }
    val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    val directory = java.io.File(context.cacheDir, "meal_photos").apply { mkdirs() }
    val file = java.io.File.createTempFile("shared_", ".jpg", directory)
    try {
        file.outputStream().use { require(oriented.compress(Bitmap.CompressFormat.JPEG, 85, it)) { "Could not prepare photo." } }
    } catch (error: Exception) { file.delete(); throw error }
    finally { if (oriented !== bitmap) oriented.recycle(); bitmap.recycle() }
    androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
}
suspend fun lookupBarcode(code: String): Suggestions = withContext(Dispatchers.IO) {
    require(code.matches(Regex("[0-9]{8}|[0-9]{12,14}"))) { "Enter an 8, 12, 13 or 14 digit product barcode." }
    val result = try {
        request("https://world.openfoodfacts.org/api/v2/product/$code.json?fields=product_name,brands,nutriments,quantity,nutrition_data_per")
    } catch (e: java.net.SocketTimeoutException) { throw IllegalStateException("Product lookup timed out. Retry when your connection improves, or log a custom food.", e) }
    catch (e: java.net.UnknownHostException) { throw IllegalStateException("Cannot reach the food database. Check your internet connection; local library and manual logging still work offline.", e) }
    catch (e: java.io.IOException) { throw IllegalStateException("Connection interrupted. Retry the lookup; nothing has been logged.", e) }
    parseBarcodeProduct(code, result)
}

internal fun parseBarcodeProduct(code: String, result: JSONObject): Suggestions {
    require(result.optInt("status") == 1) { "Product not found. Create a custom food from its label instead." }
    val product = result.getJSONObject("product")
    val nutrients = product.optJSONObject("nutriments") ?: error("No nutrition data for this product. Use its package label instead.")
    fun nutrient(key: String, max: Double): Double {
        val value = nutrients.optDouble(key, Double.NaN)
        require(value.isFinite() && value in 0.0..max) { "This product has missing or invalid nutrition values. Use its package label instead." }
        return value
    }
    // OFF uses *_100g keys for the reference quantity (100 g, or 100 ml for liquid products).
    val kcal = if (nutrients.has("energy-kcal_100g")) nutrient("energy-kcal_100g", 10000.0) else nutrient("energy_100g", 41840.0) / 4.184
    val name = product.optString("product_name").takeIf { it.isNotBlank() } ?: error("Product has no name. Create a custom food instead.")
    val source = "Open Food Facts · https://world.openfoodfacts.org/product/$code · ODbL"
    return Suggestions(listOf(NutritionSuggestion(Food(name = name, serving = "100 g / 100 ml (check label)", calories = kcal.roundToInt(),
        protein = nutrient("proteins_100g", 1000.0), carbs = nutrient("carbohydrates_100g", 2000.0), fat = nutrient("fat_100g", 1000.0), source = source))),
        "Community-supplied data. Check the package label. Values are per 100 g (or 100 ml for liquids), not per package. For 30 g, set servings to 0.3. Edit the serving description to match the label.")
}

