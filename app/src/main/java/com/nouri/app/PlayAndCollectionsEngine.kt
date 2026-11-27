package com.nouri.app

import org.json.JSONArray
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

data class SmartCollectionRule(
    val minRating: Int? = null,
    val favoritesOnly: Boolean = false,
    val category: String? = null,
    val homeCookedFilter: Boolean? = null,
    val maxPriceMinor: Long? = null,
    val minProteinGrams: Double? = null,
    val minPlaceVisits: Int? = null,
    val year: Int? = null,
    val month: Int? = null,
    val companionQuery: String? = null,
    val placeOrCityQuery: String? = null,
    val keywords: List<String> = emptyList()
)

enum class CravingMood(val label: String) {
    ALL("All"),
    FOOD("Food"),
    DRINKS("Drinks"),
    FOUR_STAR_PLUS("4★+")
}

data class WheelOption(
    val dish: DishSaveEntity,
    val placeName: String?,
    val date: String
)

data class YouPageSummary(
    val totalSaves: Int,
    val totalTables: Int,
    val totalPlaces: Int,
    val totalCompanions: Int,
    val newestSaves: List<DishSaveEntity>,
    val anniversaryMemory: MomentFull?,
    val anniversaryLabel: String?,
    val busiestDayOfWeek: String?,
    val favoriteMealTime: String?,
    val topDishes: List<Pair<String, Int>>,
    val topPlaces: List<Pair<String, Int>>,
    val firstMoment: MomentFull?
)

/**
 * PlateDiary 2.1–2.2 on-device Smart Collection sentence parser + Nouri Edge budget/macro/visit rules.
 * Reads sentences like:
 * - "Dinners at Koya with Ana"
 * - "ramen with Mia this year"
 * - "5 stars under $15"
 * - "high protein home cooked"
 * - "September drinks"
 */
object SmartCollectionEngine {

    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "of", "for", "my", "all", "me", "to", "from", "on", "this", "last",
        "in", "at", "with", "under", "below", "less", "than", "stars", "star", "high", "protein", "food",
        "foods", "meals", "meal", "dishes", "dish", "saves", "save", "year", "month", "visited", "times",
        "home", "cooked", "eating", "out", "favorites", "favorite", "fav", "favs", "drinks", "drink"
    )

    private val monthNames = Month.entries.associateBy { it.name.lowercase() } +
        Month.entries.associateBy { it.name.take(3).lowercase() }

    fun parsePrompt(
        prompt: String,
        today: LocalDate = LocalDate.now(),
        knownCompanions: List<String> = emptyList(),
        knownPlacesAndCities: List<String> = emptyList()
    ): SmartCollectionRule {
        val raw = prompt.trim()
        if (raw.isEmpty()) return SmartCollectionRule()
        val lower = raw.lowercase()

        val starRegex = Regex("""(\d)\s*(?:\+)?\s*(?:stars?|★)""")
        val minRating = starRegex.find(lower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 5)

        val favoritesOnly = Regex("""\b(?:fav|favs|favorites?|loved)\b""").containsMatchIn(lower)

        val category = when {
            Regex("""\b(?:drinks?|coffee|tea|matcha|cocktails?|boba|beer|wine)\b""").containsMatchIn(lower) &&
                !Regex("""\b(?:food|ramen|noodles|dinner|lunch|breakfast)\b""").containsMatchIn(lower) -> DishCategory.DRINK
            Regex("""\b(?:food|dishes?|meals?)\b""").containsMatchIn(lower) -> DishCategory.FOOD
            else -> null
        }

        val homeCookedFilter = when {
            "home cooked" in lower || "home-cooked" in lower || "homemade" in lower -> true
            "eating out" in lower || "restaurant" in lower -> false
            else -> null
        }

        // Nouri Edge: Budget & Macro & Visit count rules
        val underPriceRegex = Regex("""(?:under|below|<)\s*(?:[$£€¥₱฿₩]|usd|gbp|eur|idr|sgd)?\s*(\d+(?:\.\d{1,2})?)""")
        val maxPriceMinor = underPriceRegex.find(lower)?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 100.0).toLong() }

        val minProtein = if ("high protein" in lower || "high-protein" in lower) 20.0 else null

        val visitsRegex = Regex("""visited\s*(\d+)\+?\s*times?""")
        val minVisits = visitsRegex.find(lower)?.groupValues?.get(1)?.toIntOrNull()

        // Dates: "this year", "this month", "last month", explicit year, or month name
        var year: Int? = Regex("""\b(20\d{2})\b""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        var month: Int? = null
        if ("this year" in lower) year = today.year
        if ("last year" in lower) year = today.year - 1
        if ("this month" in lower) {
            year = today.year
            month = today.monthValue
        }
        if ("last month" in lower) {
            val prev = YearMonth.from(today).minusMonths(1)
            year = prev.year
            month = prev.monthValue
        }
        if (month == null) {
            for ((name, m) in monthNames) {
                if (Regex("""\b$name\b""").containsMatchIn(lower)) {
                    month = m.value
                    break
                }
            }
        }

        // Companion extraction: "with <Name>" or matching a known companion name
        val withMatch = Regex("""\bwith\s+([a-z][a-z0-9'-]{1,20})""").find(lower)?.groupValues?.get(1)
        val companionQuery = withMatch ?: knownCompanions.firstOrNull { c ->
            c.isNotBlank() && Regex("""\b${Regex.escape(c.trim().lowercase())}\b""").containsMatchIn(lower)
        }?.trim()?.lowercase()

        // Place/City extraction: "at <Place>" / "in <City>" or matching known places/cities
        val atOrInMatch = Regex("""\b(?:at|in)\s+([a-z0-9][a-z0-9\s'-]{1,24}?)(?:\s+(?:with|under|below|this|last|in|at|\d)|$)""")
            .find(lower)?.groupValues?.get(1)?.trim()
        val placeOrCityQuery = atOrInMatch?.takeIf { it !in monthNames && it !in stopWords }
            ?: knownPlacesAndCities.firstOrNull { p ->
                p.isNotBlank() && p.trim().length >= 3 && p.trim().lowercase() in lower
            }?.trim()?.lowercase()

        // Remaining dish / tag / cuisine keywords
        val consumedTokens = buildSet {
            addAll(stopWords)
            addAll(monthNames.keys)
            companionQuery?.split(' ')?.let { addAll(it) }
            placeOrCityQuery?.split(' ')?.let { addAll(it) }
            if (year != null) add(year.toString())
        }
        val keywords = lower
            .replace(underPriceRegex, " ")
            .replace(starRegex, " ")
            .split(Regex("""[^a-z0-9#]+"""))
            .map { it.removePrefix("#") }
            .filter { it.length >= 2 && it !in consumedTokens && it.toIntOrNull() == null }
            .distinct()

        return SmartCollectionRule(
            minRating = minRating,
            favoritesOnly = favoritesOnly,
            category = category,
            homeCookedFilter = homeCookedFilter,
            maxPriceMinor = maxPriceMinor,
            minProteinGrams = minProtein,
            minPlaceVisits = minVisits,
            year = year,
            month = month,
            companionQuery = companionQuery,
            placeOrCityQuery = placeOrCityQuery,
            keywords = keywords
        )
    }

    fun evaluate(rule: SmartCollectionRule, moments: List<MomentFull>): List<DishListItem> {
        val visitsByPlace = moments.mapNotNull { it.moment.placeId }.groupingBy { it }.eachCount()
        val allItems = BoardAnalytics.buildDishList(moments)

        return allItems.filter { item ->
            val d = item.dishFull.dish
            val m = item.moment
            val date = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()

            if (rule.minRating != null && d.rating < rule.minRating) return@filter false
            if (rule.favoritesOnly && !d.favorite) return@filter false
            if (rule.category != null && d.category != rule.category) return@filter false
            if (rule.homeCookedFilter != null && m.moment.isHomeCooked != rule.homeCookedFilter) return@filter false
            if (rule.maxPriceMinor != null) {
                val price = d.priceMinorUnits ?: return@filter false
                if (price > rule.maxPriceMinor) return@filter false
            }
            if (rule.minProteinGrams != null) {
                val p = d.protein ?: return@filter false
                if (p < rule.minProteinGrams) return@filter false
            }
            if (rule.minPlaceVisits != null) {
                val pid = m.moment.placeId ?: return@filter false
                if ((visitsByPlace[pid] ?: 0) < rule.minPlaceVisits) return@filter false
            }
            if (rule.year != null && date?.year != rule.year) return@filter false
            if (rule.month != null && date?.monthValue != rule.month) return@filter false
            if (rule.companionQuery != null) {
                if (m.companions.none { rule.companionQuery in it.name.lowercase() }) return@filter false
            }
            if (rule.placeOrCityQuery != null) {
                val hay = "${m.place?.name.orEmpty()} ${m.place?.city.orEmpty()} ${m.stamp?.name.orEmpty()}".lowercase()
                if (rule.placeOrCityQuery !in hay) return@filter false
            }
            if (rule.keywords.isNotEmpty()) {
                val dishHay = buildString {
                    append(d.name).append(' ')
                    append(d.cuisine).append(' ')
                    append(d.notes).append(' ')
                    append(m.moment.mealType).append(' ')
                    append(m.moment.note).append(' ')
                    append(m.place?.name.orEmpty()).append(' ')
                    item.dishFull.tags.forEach { append(it.name).append(' ') }
                }.lowercase()
                if (rule.keywords.none { kw -> kw in dishHay }) return@filter false
            }
            true
        }
    }
}

/**
 * PlateDiary Craving Wheel engine + Nouri Edge Group Veto Round.
 * Strictly excludes DishCategory.OTHER so every answer is something you can eat or drink.
 */
object CravingWheelEngine {

    const val MAX_CUSTOM_WHEELS = 12
    const val MIN_CUSTOM_WHEEL_SAVES = 5

    fun eligibleOptions(moments: List<MomentFull>, mood: CravingMood): List<WheelOption> {
        val all = moments.flatMap { m ->
            m.dishes
                .map { it.dish }
                .filter { it.category == DishCategory.FOOD || it.category == DishCategory.DRINK }
                .map { WheelOption(it, m.place?.name, m.moment.date) }
        }
        return when (mood) {
            CravingMood.ALL -> all
            CravingMood.FOOD -> all.filter { it.dish.category == DishCategory.FOOD }
            CravingMood.DRINKS -> all.filter { it.dish.category == DishCategory.DRINK }
            CravingMood.FOUR_STAR_PLUS -> all.filter { it.dish.rating >= 4 || it.dish.favorite }
        }
    }

    /** Deals up to 10 options: distinct named dishes go on first, unnamed saves fill remaining slots. */
    fun dealOptions(
        eligible: List<WheelOption>,
        maxCount: Int = 10,
        seed: Long = System.nanoTime()
    ): List<WheelOption> {
        val rng = java.util.Random(seed)
        val namedDistinct = eligible
            .filter { it.dish.name.isNotBlank() }
            .groupBy { it.dish.name.trim().lowercase() }
            .values
            .map { group -> group.maxByOrNull { it.dish.rating } ?: group.first() }
            .shuffled(rng)

        val unnamed = eligible.filter { it.dish.name.isBlank() }.shuffled(rng)
        return (namedDistinct + unnamed).take(maxCount)
    }

    /** Nouri Edge: removes vetoed dish IDs while guaranteeing at least 2 options remain on the wheel. */
    fun applyGroupVetoes(dealt: List<WheelOption>, vetoedDishIds: Set<Long>): List<WheelOption> {
        val remaining = dealt.filter { it.dish.id !in vetoedDishIds }
        return if (remaining.size >= 2) remaining else dealt.take(2)
    }

    fun encodeDishIds(ids: List<Long>): String = JSONArray(ids).toString()

    fun decodeDishIds(json: String): List<Long> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { arr.getLong(it) }
    }.getOrDefault(emptyList())
}

/** PlateDiary's "You" Page stats & "Memory from a year ago" engine. */
object YouPageAnalytics {

    fun buildSummary(
        moments: List<MomentFull>,
        places: List<PlaceEntity>,
        companions: List<CompanionEntity>,
        today: LocalDate = LocalDate.now()
    ): YouPageSummary {
        val allDishes = moments.flatMap { it.dishes }.map { it.dish }
        val newest = allDishes.sortedByDescending { it.createdAt }.take(18)

        // Prioritize anniversaries (same month/day in a prior year, within ±7 days), else oldest moment
        val priorYearMoments = moments.mapNotNull { m ->
            val d = runCatching { LocalDate.parse(m.moment.date) }.getOrNull() ?: return@mapNotNull null
            if (d.year < today.year) {
                val thisYearAnniv = d.withYear(today.year)
                val dayDiff = abs(ChronoUnit.DAYS.between(today, thisYearAnniv))
                Triple(m, d, dayDiff)
            } else null
        }
        val anniversaryTriple = priorYearMoments.filter { it.third <= 7 }.minByOrNull { it.third }
        val memoryMoment: MomentFull?
        val memoryLabel: String?
        if (anniversaryTriple != null) {
            val yearsAgo = today.year - anniversaryTriple.second.year
            memoryMoment = anniversaryTriple.first
            memoryLabel = if (yearsAgo == 1) "A year ago" else "$yearsAgo years ago"
        } else {
            val throwback = moments.minByOrNull { it.moment.capturedAt }?.takeIf { moments.size >= 2 }
            memoryMoment = throwback
            memoryLabel = throwback?.let { "From ${it.moment.date}" }
        }

        val dayCounts = moments.mapNotNull { m ->
            runCatching { LocalDate.parse(m.moment.date).dayOfWeek }.getOrNull()
        }.groupingBy { it }.eachCount()
        val busiestDay = dayCounts.maxByOrNull { it.value }?.key
            ?.getDisplayName(TextStyle.FULL, Locale.getDefault())

        val favoriteMealTime = moments
            .map { it.moment.mealType }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val topDishes = allDishes
            .filter { it.name.isNotBlank() }
            .groupBy { it.name.trim().lowercase() }
            .values
            .map { group ->
                val display = group.firstOrNull { it.name.trim().firstOrNull()?.isUpperCase() == true }?.name?.trim()
                    ?: group.first().name.trim()
                display to group.size
            }
            .sortedByDescending { it.second }
            .take(5)

        val topPlaces = moments
            .mapNotNull { it.place?.name?.takeIf { n -> n.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
            .take(5)

        return YouPageSummary(
            totalSaves = allDishes.size,
            totalTables = moments.size,
            totalPlaces = places.count { it.status == PlaceStatus.VISITED },
            totalCompanions = companions.size,
            newestSaves = newest,
            anniversaryMemory = memoryMoment,
            anniversaryLabel = memoryLabel,
            busiestDayOfWeek = busiestDay,
            favoriteMealTime = favoriteMealTime,
            topDishes = topDishes,
            topPlaces = topPlaces,
            firstMoment = moments.minByOrNull { it.moment.capturedAt }
        )
    }
}
