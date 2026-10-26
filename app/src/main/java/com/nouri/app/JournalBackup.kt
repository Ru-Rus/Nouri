package com.nouri.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.Instant

internal const val MAX_BACKUP_BYTES = 10 * 1024 * 1024
data class JournalBackup(val profile: Profile, val foods: List<Food>, val entries: List<Entry>,
    val exportedAt: String? = null, val appVersion: String? = null, val formatVersion: Int = 2)

internal fun encodeBackup(backup: JournalBackup): String {
    fun food(f: Food) = JSONObject().put("name", f.name).put("serving", f.serving)
        .put("calories", f.calories).put("protein", f.protein).put("carbs", f.carbs).put("fat", f.fat).put("source", f.source).put("favorite", f.favorite)
        .put("basisQuantity", f.basisQuantity ?: JSONObject.NULL).put("basisUnit", f.basisUnit ?: JSONObject.NULL)
    val p = backup.profile
    return JSONObject().put("format", "nouri-journal").put("version", 2)
        .put("exportedAt", backup.exportedAt ?: Instant.now().toString())
        .put("appVersion", backup.appVersion ?: BuildConfig.VERSION_NAME)
        .put("included", JSONArray(listOf("profile", "foods", "entries")))
        .put("counts", JSONObject().put("foods", backup.foods.size).put("entries", backup.entries.size))
        .put("profile", JSONObject().put("name", p.name).put("age", p.age).put("heightCm", p.heightCm)
            .put("weightKg", p.weightKg).put("activity", p.activity).put("goal", p.goal).put("preferences", p.preferences)
            .put("trackCalories", p.trackCalories).put("calories", p.calories).put("protein", p.protein).put("carbs", p.carbs).put("fat", p.fat))
        .put("foods", JSONArray().apply { backup.foods.forEach { put(food(it)) } })
        .put("entries", JSONArray().apply { backup.entries.forEach { e -> put(food(e.libraryFood())
            .put("date", e.date).put("servings", e.servings).put("meal", e.meal)) } }).toString(2).also { decodeBackup(it) }
}

internal fun decodeBackup(text: String): JournalBackup {
    require(text.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Backup exceeds the 10 MB limit." }
    try {
        val root = JSONObject(text)
        require(root.opt("format") == "nouri-journal") { "This is not a Nouri journal backup." }
        require(root.opt("version") is Number && root.getDouble("version") in listOf(1.0, 2.0)) { "Unsupported backup version. Update Nouri or choose a version 1 or 2 journal backup." }
        fun JSONObject.string(key: String): String = (get(key) as? String) ?: error("$key must be text")
        fun JSONObject.number(key: String, min: Double, max: Double): Double =
            (get(key) as? Number)?.toDouble()?.also { require(it.isFinite() && it in min..max) } ?: error("$key must be a number")
        fun JSONObject.integer(key: String, min: Int, max: Int): Int = number(key, min.toDouble(), max.toDouble()).also { require(it % 1.0 == 0.0) }.toInt()
        fun food(o: JSONObject): Food {
            val quantity = if (!o.has("basisQuantity") || o.isNull("basisQuantity")) null else o.number("basisQuantity", Double.MIN_VALUE, Double.MAX_VALUE)
            val unit = if (!o.has("basisUnit") || o.isNull("basisUnit")) null else o.string("basisUnit")
            require(validBasis(quantity, unit))
            return Food(name = o.string("name").also { require(it.isNotBlank()) },
            serving = o.string("serving").also { require(it.isNotBlank()) }, calories = o.integer("calories", 0, Int.MAX_VALUE),
            protein = o.number("protein", 0.0, Double.MAX_VALUE), carbs = o.number("carbs", 0.0, Double.MAX_VALUE), fat = o.number("fat", 0.0, Double.MAX_VALUE), source = o.string("source"),
            favorite = if (o.has("favorite")) (o.get("favorite") as? Boolean) ?: error("favorite must be true or false") else false,
            basisQuantity = quantity, basisUnit = unit)
        }
        val p = root.getJSONObject("profile")
        val profile = Profile(name = p.string("name"), age = p.integer("age", 18, 120), heightCm = p.number("heightCm", 50.0, 260.0),
            weightKg = p.number("weightKg", 20.0, 500.0), activity = p.string("activity"), goal = p.string("goal"), preferences = p.string("preferences"),
            trackCalories = (p.get("trackCalories") as? Boolean) ?: error("trackCalories must be true or false"), calories = p.integer("calories", 0, 10000), protein = p.integer("protein", 0, 1000),
            carbs = p.integer("carbs", 0, 2000), fat = p.integer("fat", 0, 1000))
        fun array(key: String) = root.getJSONArray(key).also { require(it.length() <= 50000) }
        val foods = array("foods").let { a -> (0 until a.length()).map { food(a.getJSONObject(it)) } }
        val entries = array("entries").let { a -> (0 until a.length()).map {
            val o = a.getJSONObject(it)
            food(o).entry(LocalDate.parse(o.string("date")), o.number("servings", .000001, 10000.0),
                o.string("meal").also { meal -> require(meal in listOf("Breakfast", "Lunch", "Dinner", "Snack")) })
        } }
        val exportedAt = if (root.has("exportedAt")) root.string("exportedAt").also { Instant.parse(it) } else null
        val appVersion = if (root.has("appVersion")) root.string("appVersion") else null
        if (root.has("counts")) {
            val counts = root.getJSONObject("counts")
            require(counts.integer("foods", 0, 50000) == foods.size && counts.integer("entries", 0, 50000) == entries.size) { "Backup record counts do not match." }
        }
        return JournalBackup(profile, foods, entries, exportedAt, appVersion, root.getInt("version"))
    } catch (e: Exception) {
        if (e is IllegalArgumentException && e.message?.startsWith("Unsupported backup version") == true) throw e
        throw IllegalArgumentException("Invalid backup. Choose an unmodified Nouri journal JSON file. Your journal has not changed.", e)
    }
}

/** CSV is an analysis format, never a restorable journal. Neutralize spreadsheet formulas. */
internal fun journalCsv(entries: List<Entry>): String {
    fun cell(value: String): String {
        val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return "\"${safe.replace("\"", "\"\"")}\""
    }
    val header = "date,meal,food,serving,servings,calories_eaten,protein_g,carbs_g,fat_g,source,basis_quantity,basis_unit"
    return header + "\r\n" + entries.joinToString("\r\n") { e ->
        listOf(e.date, e.meal, e.name, e.serving, e.servings.toString(), (e.calories * e.servings).toString(),
            (e.protein * e.servings).toString(), (e.carbs * e.servings).toString(), (e.fat * e.servings).toString(), e.source,
            e.basisQuantity?.toString().orEmpty(), e.basisUnit.orEmpty()).joinToString(",", transform = ::cell)
    }
}

