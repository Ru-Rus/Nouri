package com.nouri.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/** Raw strings retain invalid/unfinished edits instead of reverting them on recreation. */
data class ReviewDraft(val name: String, val serving: String, val calories: String,
    val protein: String, val carbs: String, val fat: String, val source: String,
    val notes: String = "", val amount: String = "1", val basisQuantity: String? = null,
    val basisUnit: String? = null, val quantityUnit: String = "servings",
    val estimatedCount: String = "", val eatenCount: String = "") {
    fun factor(): Double? {
        val portion = portionFactor(amount, quantityUnit, basisQuantity?.toDoubleOrNull(), basisUnit) ?: return null
        val correction = if (estimatedCount.isBlank() && eatenCount.isBlank()) 1.0 else {
            val estimated = estimatedCount.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
            val eaten = eatenCount.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
            eaten / estimated
        }
        return (portion * correction).takeIf { it.isFinite() && it in .000001..10000.0 }
    }
    fun baseFood(): Food? = if (name.isNotBlank() && serving.isNotBlank() && calories.toIntOrNull() in 0..10000 &&
        validNumber(protein, 0.0, 1000.0) && validNumber(carbs, 0.0, 2000.0) && validNumber(fat, 0.0, 1000.0) && factor() != null &&
        (basisQuantity == null || basisQuantity.toDoubleOrNull() != null) && validBasis(basisQuantity?.toDoubleOrNull(), basisUnit))
        Food(name = name.trim(), serving = serving.trim(), calories = calories.toInt(), protein = protein.toDouble(),
            carbs = carbs.toDouble(), fat = fat.toDouble(), source = source, basisQuantity = basisQuantity?.toDoubleOrNull(), basisUnit = basisUnit) else null
    fun food(): Food? = baseFood()?.portion(factor()!!)
}

internal fun NutritionSuggestion.reviewDraft() = food.let { f -> ReviewDraft(f.name, f.serving, f.calories.toString(),
    f.protein.toString(), f.carbs.toString(), f.fat.toString(), f.source, notes, basisQuantity = f.basisQuantity?.toString(), basisUnit = f.basisUnit) }

data class CaptureDraft(val id: String = UUID.randomUUID().toString(), val date: String,
    val mode: String, val photoUri: String? = null, val capturePath: String? = null,
    val barcode: String = "", val meal: String = "Snack", val portions: String = "1",
    val review: List<ReviewDraft>? = null, val excluded: Set<Int> = emptySet(), val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()) {
    fun reviewed(result: Suggestions) = copy(review = result.items.map { it.reviewDraft() }, excluded = emptySet(), notes = result.notes, portions = "1")
    fun entries(): List<Entry>? {
        if (!validNumber(portions, .01, 100.0)) return null
        val rows = review?.filterIndexed { i, _ -> i !in excluded } ?: return null
        if (rows.isEmpty()) return null
        return rows.map { row ->
            val food = row.baseFood() ?: return null
            val factor = (portions.toDouble() * row.factor()!!).takeIf { it in .000001..10000.0 } ?: return null
            food.entry(LocalDate.parse(date), factor, meal)
        }
    }
}

internal fun encodeDraft(d: CaptureDraft): String = JSONObject().put("version", 1).put("id", d.id)
    .put("date", d.date).put("mode", d.mode).put("photoUri", d.photoUri ?: JSONObject.NULL)
    .put("capturePath", d.capturePath ?: JSONObject.NULL).put("barcode", d.barcode).put("meal", d.meal)
    .put("portions", d.portions).put("notes", d.notes).put("updatedAt", d.updatedAt)
    .put("excluded", JSONArray(d.excluded.sorted())).put("review", d.review?.let { rows -> JSONArray().apply {
        rows.forEach { r -> put(JSONObject().put("name", r.name).put("serving", r.serving).put("calories", r.calories)
            .put("protein", r.protein).put("carbs", r.carbs).put("fat", r.fat).put("source", r.source).put("notes", r.notes).put("amount", r.amount)
            .put("basisQuantity", r.basisQuantity ?: JSONObject.NULL).put("basisUnit", r.basisUnit ?: JSONObject.NULL).put("quantityUnit", r.quantityUnit)
            .put("estimatedCount", r.estimatedCount).put("eatenCount", r.eatenCount)) }
    } } ?: JSONObject.NULL).toString()

internal fun decodeDraft(text: String): CaptureDraft {
    require(text.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Draft is too large." }
    val o = JSONObject(text)
    require(o.getInt("version") == 1)
    val id = o.getString("id").also { UUID.fromString(it) }
    val date = o.getString("date").also { LocalDate.parse(it) }
    val mode = o.getString("mode").also { require(it in listOf("photo", "barcode")) }
    val review = if (o.isNull("review")) null else o.getJSONArray("review").let { a ->
        require(a.length() <= 20)
        (0 until a.length()).map { i -> a.getJSONObject(i).let { r ->
            ReviewDraft(r.getString("name"), r.getString("serving"), r.getString("calories"), r.getString("protein"),
                r.getString("carbs"), r.getString("fat"), r.getString("source"), r.getString("notes"), r.getString("amount"),
                if (r.isNull("basisQuantity")) null else r.getString("basisQuantity"),
                if (r.isNull("basisUnit")) null else r.getString("basisUnit"), r.optString("quantityUnit", "servings"),
                r.optString("estimatedCount", ""), r.optString("eatenCount", ""))
        } }
    }
    val excluded = o.getJSONArray("excluded").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }
    require(excluded.all { it in (review?.indices ?: IntRange.EMPTY) })
    return CaptureDraft(id, date, mode, if (o.isNull("photoUri")) null else o.getString("photoUri"),
        if (o.isNull("capturePath")) null else o.getString("capturePath"), o.getString("barcode"),
        o.getString("meal").also { require(it in listOf("Breakfast", "Lunch", "Dinner", "Snack")) },
        o.getString("portions"), review, excluded, o.getString("notes"), o.getLong("updatedAt"))
}

internal class CaptureDraftStore(context: Context, fileName: String = "capture-draft.json") {
    private val atomic = AtomicFile(context.filesDir.resolve(fileName))
    fun read(): CaptureDraft? = if (!atomic.baseFile.exists() && !java.io.File(atomic.baseFile.path + ".bak").exists()) null else atomic.openRead().use {
        decodeDraft(String(readBounded(it, MAX_BACKUP_BYTES), Charsets.UTF_8))
    }
    fun write(draft: CaptureDraft) {
        val bytes = encodeDraft(draft).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BACKUP_BYTES)
        val stream = atomic.startWrite()
        try { stream.write(bytes); atomic.finishWrite(stream) }
        catch (e: Exception) { atomic.failWrite(stream); throw e }
    }
    fun clear() {
        atomic.delete()
        check(!atomic.baseFile.exists() && !java.io.File(atomic.baseFile.path + ".bak").exists()) { "Draft could not be deleted." }
    }
}

internal fun readBounded(input: java.io.InputStream, limit: Int): ByteArray {
    require(limit >= 0) { "Invalid file size limit." }
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (output.size() <= limit) {
        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), limit.toLong() + 1 - output.size()).toInt())
        if (count < 0) break
        if (count > 0) output.write(buffer, 0, count)
        else {
            // A provider returning zero must not trap the reader in a busy loop.
            val next = input.read()
            if (next < 0) break
            output.write(next)
        }
    }
    require(output.size() <= limit) { "File exceeds the size limit." }
    return output.toByteArray()
}
