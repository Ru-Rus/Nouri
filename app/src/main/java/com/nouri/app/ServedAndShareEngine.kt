package com.nouri.app

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

enum class StudioTemplate(val label: String, val minSavesHint: Int = 1) {
    DEFAULT("Default"),
    RECEIPT("Receipt"),
    POSTCARD("Postcard"),
    DATE_NIGHT("Date night"),
    SCRAPBOOK("Scrapbook"),
    SPOTLIGHT("Spotlight"),
    MENU("Menu"),
    PILE("Pile"),
    PICNIC("Picnic"),
    PARTY("Party"),
    MOSAIC("Mosaic", 10),
    THROW_IT_ALL_ON("Throw it all on", 10)
}

enum class StudioAspectRatio(val label: String, val widthPx: Int, val heightPx: Int) {
    STORY("Story 9:16", 1080, 1920),
    SQUARE("1:1", 1080, 1080),
    WIDE("4:3", 1440, 1080),
    PORTRAIT("3:4", 1080, 1440)
}

enum class KeepsakeCardType(val label: String) {
    RECEIPT("Receipt"),
    TICKET_STUB("Ticket stub"),
    POSTMARK("Postmark"),
    FILM_DATE("Film date"),
    NTH_TIME_ROSETTE("Nth time rosette"),
    STARS("Stars"),
    STICKY_NOTE("Sticky note"),
    COMPANIONS_TAG("Companions tag")
}

enum class TextStyleBg(val label: String) {
    CARD("Card"),
    PILL("Pill"),
    MARKER("Marker"),
    TAPE("Tape"),
    BUBBLE("Bubble"),
    TICKET("Ticket"),
    BRUSH("Brush"),
    OUTLINE("Outline")
}

enum class ShareCardTemplate(val id: String, val title: String, val subtitle: String, val isNouriEdge: Boolean = false) {
    MONTH_CALENDAR("month_calendar", "Month Calendar", "Your month in cutouts"),
    TOP_DISHES("top_dishes", "Top Dishes", "Most repeated saves"),
    YEAR_IN_NUMBERS("year_numbers", "Year in Numbers", "Tables, saves & cities"),
    RESTAURANT_MENU("menu", "Your Menu", "Curated tasting menu"),
    NIGHT_RECEIPT("night_receipt", "Night Receipt", "Thermal slip of the night"),
    PASSPORT_PLACES("passport", "Passport of Places", "Every spot & city"),
    FOOD_BINGO("food_bingo", "Food Bingo", "3×3 card of your saves"),
    STAMP_STORY("stamp_story", "Stamp Story", "Who fed you most"),
    COMPANIONS_TABLE("companions", "Around the Table", "Who shared your meals"),
    TABLE_PERSONALITY("personality", "Table Personality", "Your dining archetype"),
    DISH_OF_MONTH("dish_month", "Dish of the Month", "Your signature order"),
    BIGGEST_NIGHT("biggest_night", "Biggest Night", "The fullest spread"),
    DRINK_CLUB("drink_club", "Café & Drinks", "Cups, matcha & cocktails"),
    FIVE_STAR_HALL("five_star", "5★ Hall of Fame", "Only proven hits"),
    CUISINE_WHEEL("cuisines", "Cuisine Map", "Your favorite kitchens"),
    FIRST_AND_LATEST("first_latest", "First vs Latest", "Where it started to now"),
    MONTHLY_LETTER("letter", "Letter from the Month", "Your story in words"),
    // 3 Nouri Edge Bonus Cards (unlocked, zero watermark)
    SPLIT_BILL_SLIP("edge_split", "Split-Bill Slip", "Nouri Edge · Who owes what", isNouriEdge = true),
    BANG_FOR_BUCK("edge_value", "Bang-for-Buck Top 5", "Nouri Edge · Best 4★+ value", isNouriEdge = true),
    MACRO_BALANCE("edge_macros", "Plate & Macro Recap", "Nouri Edge · Opt-in nutrition", isNouriEdge = true)
}

data class ServedStory(
    val periodLabel: String,
    val isYearStory: Boolean,
    val totalSaves: Int,
    val totalTables: Int,
    val uniqueCities: Int,
    val uniquePlaces: Int,
    val dishOfPeriod: Pair<String, Int>?,
    val regularPlace: Pair<String, Int>?,
    val newPlacesCount: Int,
    val topCompanion: Pair<String, Int>?,
    val biggestNight: MomentFull?,
    val personalityTitle: String,
    val personalityBlurb: String,
    val letter: String,
    val heroDish: DishSaveEntity?
)

/**
 * Pure Kotlin engine for Served (Month & Year Stories) and Share Studio/Card data summaries.
 * 100% offline & JVM unit-testable (and ready for optional Phase 8 AI letter enrichment).
 */
object ServedEngine {

    fun buildMonthStory(moments: List<MomentFull>, month: YearMonth): ServedStory {
        val periodMoments = moments.filter { m ->
            val d = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()
            d != null && YearMonth.from(d) == month
        }
        val priorPlaceIds = moments
            .filter { m ->
                val d = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()
                d != null && YearMonth.from(d) < month
            }
            .mapNotNull { it.moment.placeId }
            .toSet()

        return buildStory(
            periodLabel = month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
            shortName = month.format(DateTimeFormatter.ofPattern("MMMM")),
            isYearStory = false,
            periodMoments = periodMoments,
            priorPlaceIds = priorPlaceIds
        )
    }

    fun buildYearStory(moments: List<MomentFull>, year: Int): ServedStory {
        val periodMoments = moments.filter { m ->
            runCatching { LocalDate.parse(m.moment.date).year == year }.getOrDefault(false)
        }
        val priorPlaceIds = moments
            .filter { m -> runCatching { LocalDate.parse(m.moment.date).year < year }.getOrDefault(false) }
            .mapNotNull { it.moment.placeId }
            .toSet()

        return buildStory(
            periodLabel = "$year in Food",
            shortName = year.toString(),
            isYearStory = true,
            periodMoments = periodMoments,
            priorPlaceIds = priorPlaceIds
        )
    }

    private fun buildStory(
        periodLabel: String,
        shortName: String,
        isYearStory: Boolean,
        periodMoments: List<MomentFull>,
        priorPlaceIds: Set<Long>
    ): ServedStory {
        val allDishes = periodMoments.flatMap { it.dishes }.map { it.dish }
        val places = periodMoments.mapNotNull { it.place }
        val uniquePlaceIds = places.map { it.id }.toSet()
        val uniqueCities = places.map { it.city.trim() }.filter { it.isNotEmpty() }.map { it.lowercase() }.distinct().size
        val newPlacesCount = uniquePlaceIds.count { it !in priorPlaceIds }

        val dishOfPeriod = allDishes
            .filter { it.name.isNotBlank() }
            .groupBy { it.name.trim().lowercase() }
            .values
            .maxByOrNull { it.size }
            ?.let { group ->
                val display = group.firstOrNull { it.name.trim().firstOrNull()?.isUpperCase() == true }?.name?.trim()
                    ?: group.first().name.trim()
                display to group.size
            }

        val regularPlace = periodMoments
            .mapNotNull { it.place?.name?.takeIf { n -> n.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.let { it.key to it.value }

        val topCompanion = periodMoments
            .flatMap { it.companions }
            .groupingBy { it.name }
            .eachCount()
            .maxByOrNull { it.value }
            ?.let { it.key to it.value }

        val biggestNight = periodMoments.maxByOrNull { it.dishes.size }

        val sharedRatio = if (periodMoments.isEmpty()) 0.0 else {
            periodMoments.count { it.companions.isNotEmpty() }.toDouble() / periodMoments.size.toDouble()
        }
        val homeRatio = if (periodMoments.isEmpty()) 0.0 else {
            periodMoments.count { it.moment.isHomeCooked }.toDouble() / periodMoments.size.toDouble()
        }
        val (personalityTitle, personalityBlurb) = when {
            homeRatio >= 0.5 && periodMoments.isNotEmpty() ->
                "The Home Chef" to "You cooked at home for ${periodMoments.count { it.moment.isHomeCooked }} of your ${periodMoments.size} tables."
            sharedRatio >= 0.6 && topCompanion != null ->
                "The Company Keeper" to "${periodMoments.count { it.companions.isNotEmpty() }} of ${periodMoments.size} tables had company — ${topCompanion.first} was across from you ${topCompanion.second}×."
            regularPlace != null && regularPlace.second >= 3 ->
                "The Regular" to "You kept coming back to ${regularPlace.first} (${regularPlace.second} visits). They practically know your order."
            newPlacesCount >= 4 ->
                "The Explorer" to "You tried $newPlacesCount brand-new spots across $periodLabel — always hunting for the next great plate."
            else ->
                "The Collector" to "You preserved ${allDishes.size} die-cut food memories across ${periodMoments.size} tables."
        }

        val letter = buildString {
            append("Dear you — ")
            if (periodMoments.isEmpty()) {
                append("$shortName is still an open table waiting for its first snap.")
            } else {
                append("$shortName tasted like ")
                append(dishOfPeriod?.first ?: "good company")
                regularPlace?.let { append(" and returning to ${it.first}") }
                topCompanion?.let { append(" with ${it.first} across the table") }
                append(". ${allDishes.size} saves across ${periodMoments.size} tables kept forever. — $shortName")
            }
        }

        val heroDish = allDishes
            .sortedWith(compareByDescending<DishSaveEntity> { it.favorite }.thenByDescending { it.rating })
            .firstOrNull()

        return ServedStory(
            periodLabel = periodLabel,
            isYearStory = isYearStory,
            totalSaves = allDishes.size,
            totalTables = periodMoments.size,
            uniqueCities = uniqueCities,
            uniquePlaces = uniquePlaceIds.size,
            dishOfPeriod = dishOfPeriod,
            regularPlace = regularPlace,
            newPlacesCount = newPlacesCount,
            topCompanion = topCompanion,
            biggestNight = biggestNight,
            personalityTitle = personalityTitle,
            personalityBlurb = personalityBlurb,
            letter = letter,
            heroDish = heroDish
        )
    }

    /** Generates one-tap "Tell the story" keepsake selection for Share Studio. */
    fun tellTheStoryKeepsakes(moment: MomentFull): Set<KeepsakeCardType> = buildSet {
        add(KeepsakeCardType.FILM_DATE)
        if (moment.place != null || moment.stamp != null) add(KeepsakeCardType.POSTMARK)
        if (moment.companions.isNotEmpty()) add(KeepsakeCardType.COMPANIONS_TAG)
        if (moment.dishes.any { it.dish.rating >= 4 }) add(KeepsakeCardType.STARS)
        if (moment.moment.note.isNotBlank()) add(KeepsakeCardType.STICKY_NOTE)
        if (moment.dishes.any { (it.dish.priceMinorUnits ?: 0L) > 0L }) add(KeepsakeCardType.RECEIPT)
    }

    /** Computes deterministic or shuffled dish positions for all 12 Share Studio templates. */
    fun layoutPositionsForTemplate(
        template: StudioTemplate,
        dishCount: Int,
        shuffleSeed: Int = 0
    ): List<Triple<Float, Float, Float>> {
        if (dishCount <= 0) return emptyList()
        val rng = java.util.Random(shuffleSeed.toLong() * 31L + template.ordinal)
        return (0 until dishCount).map { i ->
            when (template) {
                StudioTemplate.SPOTLIGHT -> {
                    if (i == 0) Triple(0.5f, 0.44f, 1.35f)
                    else {
                        val t = (i - 1).toFloat() / (dishCount - 1).coerceAtLeast(1)
                        Triple(0.18f + t * 0.64f, 0.78f, 0.72f)
                    }
                }
                StudioTemplate.MENU, StudioTemplate.RECEIPT -> {
                    val row = i / 2
                    val col = i % 2
                    val rows = ((dishCount + 1) / 2).coerceAtLeast(1)
                    Triple(0.30f + col * 0.40f, 0.24f + (row.toFloat() / rows) * 0.56f, 0.85f)
                }
                StudioTemplate.MOSAIC, StudioTemplate.THROW_IT_ALL_ON -> {
                    val cols = if (dishCount >= 9) 4 else 3
                    val row = i / cols
                    val col = i % cols
                    val jitterX = if (template == StudioTemplate.THROW_IT_ALL_ON) (rng.nextFloat() - 0.5f) * 0.14f else 0f
                    val jitterY = if (template == StudioTemplate.THROW_IT_ALL_ON) (rng.nextFloat() - 0.5f) * 0.14f else 0f
                    Triple(
                        (0.16f + col * (0.68f / (cols - 1).coerceAtLeast(1)) + jitterX).coerceIn(0.12f, 0.88f),
                        (0.20f + row * 0.20f + jitterY).coerceIn(0.16f, 0.84f),
                        0.72f
                    )
                }
                StudioTemplate.PILE -> {
                    Triple(
                        (0.5f + (rng.nextFloat() - 0.5f) * 0.36f).coerceIn(0.18f, 0.82f),
                        (0.5f + (rng.nextFloat() - 0.5f) * 0.36f).coerceIn(0.22f, 0.78f),
                        0.96f
                    )
                }
                else -> {
                    val cols = if (dishCount <= 2) dishCount else 2
                    val row = i / cols
                    val col = i % cols
                    val shift = if (shuffleSeed > 0) (rng.nextFloat() - 0.5f) * 0.12f else 0f
                    Triple(
                        (0.28f + col * 0.44f + shift).coerceIn(0.16f, 0.84f),
                        (0.26f + row * 0.24f + shift).coerceIn(0.18f, 0.82f),
                        if (i == 0) 1.08f else 0.88f
                    )
                }
            }
        }
    }
}
