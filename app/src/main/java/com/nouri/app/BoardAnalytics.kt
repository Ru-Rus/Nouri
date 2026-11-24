package com.nouri.app

import java.time.LocalDate
import java.time.YearMonth

enum class DiarySourceFilter(val label: String) {
    ALL("All"),
    EATING_OUT("Eating out"),
    HOME_COOKED("Home-cooked")
}

data class CalendarDaySummary(
    val date: LocalDate,
    val saveCount: Int,
    val heroDish: DishSaveEntity,
    val momentIds: List<Long>
)

data class DishListItem(
    val dishFull: DishSaveFull,
    val moment: MomentFull,
    val repeatCount: Int
)

data class PlaceMenuDish(
    val name: String,
    val count: Int,
    val bestRating: Int,
    val sampleDish: DishSaveEntity
)

data class PlaceDirectorySummary(
    val place: PlaceEntity,
    val visitCount: Int,
    val totalSaves: Int,
    val usualDish: String?,
    val menu: List<PlaceMenuDish>,
    val moments: List<MomentFull>,
    val memory: MomentGrouping.ReturnVisitMemory?
)

data class CompanionTasteMatch(
    val sharedCuisines: List<String>,
    val topJointDishes: List<String>,
    val suggestedWishlistSpots: List<PlaceEntity>
)

data class CompanionDirectorySummary(
    val companion: CompanionEntity,
    val sharedMomentCount: Int,
    val firstMealDate: String?,
    val firstPlaceName: String?,
    val usualTogether: String?,
    val favoriteSpots: List<String>,
    val moments: List<MomentFull>,
    val tasteMatch: CompanionTasteMatch
)

data class UnifiedSearchResults(
    val matchingMoments: List<MomentFull>,
    val matchingDishes: List<DishListItem>,
    val matchingPlaces: List<PlaceEntity>,
    val matchingCompanions: List<CompanionEntity>
)

/**
 * Pure Kotlin analytics & query projection engine for all 5 views of the Board,
 * unified offline diary search, and Nouri's Edge Companion Taste Match.
 */
object BoardAnalytics {

    fun filterMoments(moments: List<MomentFull>, filter: DiarySourceFilter): List<MomentFull> = when (filter) {
        DiarySourceFilter.ALL -> moments
        DiarySourceFilter.EATING_OUT -> moments.filter { !it.moment.isHomeCooked }
        DiarySourceFilter.HOME_COOKED -> moments.filter { it.moment.isHomeCooked }
    }

    /** Builds the Month visual food calendar: maps each LocalDate in [month] to its hero dish cutout. */
    fun buildMonthCalendar(moments: List<MomentFull>, month: YearMonth): Map<LocalDate, CalendarDaySummary> {
        val grouped = moments
            .mapNotNull { m ->
                val date = runCatching { LocalDate.parse(m.moment.date) }.getOrNull() ?: return@mapNotNull null
                if (YearMonth.from(date) != month) return@mapNotNull null
                date to m
            }
            .groupBy({ it.first }, { it.second })

        return grouped.mapNotNull { (date, dayMoments) ->
            val allDishes = dayMoments.flatMap { it.dishes }.map { it.dish }
            if (allDishes.isEmpty()) return@mapNotNull null
            val hero = allDishes
                .sortedWith(
                    compareByDescending<DishSaveEntity> { it.favorite }
                        .thenByDescending { it.rating }
                        .thenByDescending { it.cutoutPath != null || it.thumbnailPath != null }
                        .thenByDescending { it.createdAt }
                )
                .first()
            date to CalendarDaySummary(
                date = date,
                saveCount = allDishes.size,
                heroDish = hero,
                momentIds = dayMoments.map { it.moment.id }
            )
        }.toMap()
    }

    /** Builds the List view with repeat count (`5×`) per normalized dish name. */
    fun buildDishList(moments: List<MomentFull>, sortByFrequency: Boolean = false): List<DishListItem> {
        val allPairs = moments.flatMap { m -> m.dishes.map { d -> d to m } }
        val countsByName = allPairs
            .mapNotNull { (d, _) -> d.dish.name.trim().lowercase().takeIf { it.isNotEmpty() } }
            .groupingBy { it }
            .eachCount()

        val items = allPairs.map { (d, m) ->
            val key = d.dish.name.trim().lowercase()
            val repeats = if (key.isEmpty()) 1 else countsByName[key] ?: 1
            DishListItem(d, m, repeats)
        }
        return if (sortByFrequency) {
            items.sortedWith(
                compareByDescending<DishListItem> { it.repeatCount }
                    .thenByDescending { it.dishFull.dish.rating }
                    .thenByDescending { it.moment.moment.capturedAt }
            )
        } else {
            items.sortedByDescending { it.moment.moment.capturedAt }
        }
    }

    /** Groups dishes by YYYY-MM for PlateDiary's "Manage saves" monthly archive. */
    fun groupDishesByMonth(items: List<DishListItem>): List<Pair<String, List<DishListItem>>> {
        return items
            .groupBy { it.moment.moment.date.take(7) }
            .entries
            .sortedByDescending { it.key }
            .map { it.key to it.value }
    }

    /** Builds the Places directory with visit counts, usual dish, ordered menu, and return-visit memory. */
    fun buildPlacesDirectory(
        places: List<PlaceEntity>,
        moments: List<MomentFull>
    ): List<PlaceDirectorySummary> {
        val momentsByPlace = moments.filter { it.moment.placeId != null }.groupBy { it.moment.placeId!! }
        return places
            .filter { it.status == PlaceStatus.VISITED || momentsByPlace.containsKey(it.id) }
            .map { place ->
                val visits = momentsByPlace[place.id].orEmpty().sortedByDescending { it.moment.capturedAt }
                val dishes = visits.flatMap { it.dishes }.map { it.dish }
                val menu = dishes
                    .filter { it.name.isNotBlank() }
                    .groupBy { it.name.trim().lowercase() }
                    .values
                    .map { group ->
                        val sample = group.firstOrNull { it.name.trim().firstOrNull()?.isUpperCase() == true }
                            ?: group.maxByOrNull { it.rating }
                            ?: group.first()
                        PlaceMenuDish(
                            name = sample.name.trim(),
                            count = group.size,
                            bestRating = group.maxOf { it.rating },
                            sampleDish = sample
                        )
                    }
                    .sortedWith(compareByDescending<PlaceMenuDish> { it.count }.thenByDescending { it.bestRating })
                PlaceDirectorySummary(
                    place = place,
                    visitCount = visits.size,
                    totalSaves = dishes.size,
                    usualDish = menu.firstOrNull()?.name,
                    menu = menu,
                    moments = visits,
                    memory = MomentGrouping.buildReturnVisitMemory(visits)
                )
            }
            .sortedWith(compareByDescending<PlaceDirectorySummary> { it.visitCount }.thenBy { it.place.name.lowercase() })
    }

    /** Builds Companions directory + Nouri Edge Companion Taste Match & Wishlist recommendations. */
    fun buildCompanionsDirectory(
        companions: List<CompanionEntity>,
        moments: List<MomentFull>,
        wishlistPlaces: List<PlaceEntity>
    ): List<CompanionDirectorySummary> {
        return companions.map { companion ->
            val shared = moments
                .filter { m -> m.companions.any { it.id == companion.id } }
                .sortedByDescending { it.moment.capturedAt }
            val earliest = shared.minByOrNull { it.moment.capturedAt }
            val allDishes = shared.flatMap { it.dishes }.map { it.dish }

            val usual = allDishes
                .filter { it.name.isNotBlank() }
                .groupingBy { it.name.trim().lowercase() }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?.let { key -> allDishes.first { it.name.trim().lowercase() == key }.name.trim() }

            val spots = shared
                .mapNotNull { it.place?.name?.takeIf { n -> n.isNotBlank() } }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .map { it.key }
                .take(4)

            val sharedCuisines = allDishes
                .map { it.cuisine.trim() }
                .filter { it.isNotEmpty() }
                .groupingBy { it.lowercase() }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .map { entry -> allDishes.first { it.cuisine.trim().equals(entry.key, ignoreCase = true) }.cuisine.trim() }
                .take(3)

            val topJointDishes = allDishes
                .filter { it.name.isNotBlank() && (it.rating >= 4 || it.favorite) }
                .sortedWith(compareByDescending<DishSaveEntity> { it.rating }.thenByDescending { it.favorite })
                .map { it.name.trim() }
                .distinctBy { it.lowercase() }
                .take(3)

            val suggestedWishlist = wishlistPlaces
                .filter { it.status == PlaceStatus.WANT_TO_TRY }
                .filter { wish ->
                    val haystack = "${wish.name} ${wish.mustOrderDish} ${wish.wishlistNotes}".lowercase()
                    sharedCuisines.any { it.lowercase() in haystack } ||
                        topJointDishes.any { dish -> dish.lowercase().split(' ').any { w -> w.length >= 4 && w in haystack } }
                }
                .take(3)

            CompanionDirectorySummary(
                companion = companion,
                sharedMomentCount = shared.size,
                firstMealDate = earliest?.moment?.date,
                firstPlaceName = earliest?.place?.name,
                usualTogether = usual,
                favoriteSpots = spots,
                moments = shared,
                tasteMatch = CompanionTasteMatch(
                    sharedCuisines = sharedCuisines,
                    topJointDishes = topJointDishes,
                    suggestedWishlistSpots = suggestedWishlist
                )
            )
        }.sortedWith(compareByDescending<CompanionDirectorySummary> { it.sharedMomentCount }.thenBy { it.companion.name.lowercase() })
    }

    /** Instant offline search across dishes, places, stamps, cities, companions, cuisines, tags, and notes. */
    fun searchDiary(
        rawQuery: String,
        moments: List<MomentFull>,
        places: List<PlaceEntity>,
        companions: List<CompanionEntity>
    ): UnifiedSearchResults {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return UnifiedSearchResults(emptyList(), emptyList(), emptyList(), emptyList())

        val allDishes = buildDishList(moments)
        val matchedDishes = allDishes.filter { item ->
            val d = item.dishFull.dish
            val tagMatch = item.dishFull.tags.any { q in it.name.lowercase() }
            q in d.name.lowercase() ||
                q in d.cuisine.lowercase() ||
                q in d.notes.lowercase() ||
                q in (item.moment.place?.name?.lowercase().orEmpty()) ||
                q in (item.moment.stamp?.name?.lowercase().orEmpty()) ||
                tagMatch
        }
        val matchedMoments = moments.filter { m ->
            q in m.moment.title.lowercase() ||
                q in m.moment.note.lowercase() ||
                q in (m.place?.name?.lowercase().orEmpty()) ||
                q in (m.place?.city?.lowercase().orEmpty()) ||
                q in (m.stamp?.name?.lowercase().orEmpty()) ||
                m.companions.any { q in it.name.lowercase() } ||
                m.dishes.any { d ->
                    q in d.dish.name.lowercase() ||
                        q in d.dish.cuisine.lowercase() ||
                        d.tags.any { q in it.name.lowercase() }
                }
        }
        val matchedPlaces = places.filter { p ->
            q in p.name.lowercase() ||
                q in p.city.lowercase() ||
                q in p.address.lowercase() ||
                q in p.mustOrderDish.lowercase() ||
                q in p.notes.lowercase()
        }
        val matchedCompanions = companions.filter { c ->
            q in c.name.lowercase() || q in c.notes.lowercase()
        }
        return UnifiedSearchResults(matchedMoments, matchedDishes, matchedPlaces, matchedCompanions)
    }

    fun initialsFor(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "?"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "${parts.first().first()}${parts.last().first()}".uppercase()
        }
    }
}
