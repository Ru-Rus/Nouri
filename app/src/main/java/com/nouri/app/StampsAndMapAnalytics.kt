package com.nouri.app

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

data class StampBookSummary(
    val stamp: StampEntity,
    val visitCount: Int,
    val totalSaves: Int,
    val usualDish: String?,
    val branches: List<PlaceEntity>,
    val moments: List<MomentFull>,
    val heroDish: DishSaveEntity?
)

data class BulkStampGroup(
    val place: PlaceEntity,
    val unstampedMoments: List<MomentFull>,
    val guessedStamp: StampEntity?
)

enum class FoodMapFilter(val label: String) {
    ALL("All"),
    FOOD("Food"),
    DRINKS("Drinks"),
    OTHER("Other"),
    FAVORITES("Favorites"),
    FOUR_STAR_PLUS("4★+"),
    STAMPS("Stamped"),
    WISHLIST("Wishlist"),
    BANG_FOR_BUCK("Best value")
}

data class FoodMapPin(
    val place: PlaceEntity,
    val latitude: Double,
    val longitude: Double,
    val stamp: StampEntity?,
    val visitCount: Int,
    val saveCount: Int,
    val avgRating: Double,
    val avgPriceMinor: Long?,
    val currencyCode: String?,
    val valueScore: Double?,
    val heroCutoutPath: String?,
    val moments: List<MomentFull>,
    val isWishlist: Boolean
)

/**
 * Pure Kotlin analytics for PlateDiary 2.3 Stamps Book, Bulk Stamping,
 * Food Map filtering, Web Mercator projection math, and Nouri Edge Wishlist & Value Radar.
 */
object StampsAndMapAnalytics {

    fun buildStampsBook(
        stamps: List<StampEntity>,
        places: List<PlaceEntity>,
        moments: List<MomentFull>
    ): List<StampBookSummary> {
        return stamps.map { stamp ->
            val stampMoments = moments
                .filter { it.moment.stampId == stamp.id || it.place?.defaultStampId == stamp.id }
                .sortedByDescending { it.moment.capturedAt }
            val branches = (places.filter { it.defaultStampId == stamp.id } +
                stampMoments.mapNotNull { it.place })
                .distinctBy { it.id }
                .sortedBy { it.name.lowercase() }
            val dishes = stampMoments.flatMap { it.dishes }.map { it.dish }
            val usual = dishes
                .filter { it.name.isNotBlank() }
                .groupBy { it.name.trim().lowercase() }
                .maxByOrNull { it.value.size }
                ?.value
                ?.let { group ->
                    group.firstOrNull { it.name.trim().firstOrNull()?.isUpperCase() == true }?.name?.trim()
                        ?: group.first().name.trim()
                }
            val hero = dishes
                .sortedWith(
                    compareByDescending<DishSaveEntity> { it.favorite }
                        .thenByDescending { it.rating }
                        .thenByDescending { it.thumbnailPath != null || it.cutoutPath != null }
                )
                .firstOrNull()
            StampBookSummary(
                stamp = stamp,
                visitCount = stampMoments.size,
                totalSaves = dishes.size,
                usualDish = usual,
                branches = branches,
                moments = stampMoments,
                heroDish = hero
            )
        }.sortedWith(compareByDescending<StampBookSummary> { it.visitCount }.thenBy { it.stamp.name.lowercase() })
    }

    /**
     * PlateDiary 2.3 "Stamp a whole place at once":
     * Groups unstamped moments by Place and guesses the stamp you use most at that place
     * (or matching place.defaultStampId / stamp name prefix).
     */
    fun buildBulkStampGroups(
        places: List<PlaceEntity>,
        moments: List<MomentFull>,
        stamps: List<StampEntity>
    ): List<BulkStampGroup> {
        val stampById = stamps.associateBy { it.id }
        val placeById = places.associateBy { it.id }
        val unstampedByPlace = moments
            .filter { it.moment.placeId != null && it.moment.stampId == null }
            .groupBy { it.moment.placeId!! }

        return unstampedByPlace.mapNotNull { (placeId, unstamped) ->
            val place = placeById[placeId] ?: unstamped.firstOrNull()?.place ?: return@mapNotNull null
            val alreadyStampedAtPlace = moments
                .filter { it.moment.placeId == placeId && it.moment.stampId != null }
                .mapNotNull { it.moment.stampId }
            val mostUsedStampId = alreadyStampedAtPlace
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
            val guessed = place.defaultStampId?.let { stampById[it] }
                ?: mostUsedStampId?.let { stampById[it] }
                ?: stamps.firstOrNull { s ->
                    val sn = s.name.trim().lowercase()
                    val pn = place.name.trim().lowercase()
                    sn.isNotEmpty() && (pn == sn || pn.startsWith("$sn ") || sn in pn)
                }
            BulkStampGroup(
                place = place,
                unstampedMoments = unstamped.sortedByDescending { it.moment.capturedAt },
                guessedStamp = guessed
            )
        }.sortedByDescending { it.unstampedMoments.size }
    }

    /** Builds interactive Food Map pins (both Visited Places and Nouri Edge Want-to-Try Wishlist spots). */
    fun buildMapPins(
        places: List<PlaceEntity>,
        moments: List<MomentFull>,
        stamps: List<StampEntity>,
        filter: FoodMapFilter = FoodMapFilter.ALL
    ): List<FoodMapPin> {
        val stampById = stamps.associateBy { it.id }
        val momentsByPlace = moments.filter { it.moment.placeId != null }.groupBy { it.moment.placeId!! }

        val rawPins = places.mapNotNull { place ->
            val lat = place.latitude ?: return@mapNotNull null
            val lon = place.longitude ?: return@mapNotNull null
            val visits = momentsByPlace[place.id].orEmpty().sortedByDescending { it.moment.capturedAt }
            val dishes = visits.flatMap { it.dishes }.map { it.dish }
            val rated = dishes.filter { it.rating > 0 }
            val avgRating = if (rated.isEmpty()) 0.0 else rated.map { it.rating }.average()
            val priced = dishes.filter { (it.priceMinorUnits ?: 0L) > 0L }
            val avgPrice = if (priced.isEmpty()) null else priced.map { it.priceMinorUnits!! }.average().toLong()
            val currency = priced.firstOrNull()?.currencyCode
                ?: visits.firstOrNull { it.moment.currencyCode.isNotBlank() }?.moment?.currencyCode
            // Nouri Edge Value Score: higher rating per unit price (scaled for readability)
            val valueScore = if (avgRating >= 4.0 && avgPrice != null && avgPrice > 0L) {
                (avgRating * 1000.0) / avgPrice.toDouble()
            } else null

            val resolvedStamp = place.defaultStampId?.let { stampById[it] }
                ?: visits.firstNotNullOfOrNull { it.stamp }
            val heroCutout = dishes
                .sortedWith(compareByDescending<DishSaveEntity> { it.favorite }.thenByDescending { it.rating })
                .firstNotNullOfOrNull { it.thumbnailPath ?: it.cutoutPath }

            FoodMapPin(
                place = place,
                latitude = lat,
                longitude = lon,
                stamp = resolvedStamp,
                visitCount = visits.size,
                saveCount = dishes.size,
                avgRating = avgRating,
                avgPriceMinor = avgPrice,
                currencyCode = currency,
                valueScore = valueScore,
                heroCutoutPath = heroCutout,
                moments = visits,
                isWishlist = place.status == PlaceStatus.WANT_TO_TRY && visits.isEmpty()
            )
        }

        val filtered = when (filter) {
            FoodMapFilter.ALL -> rawPins
            FoodMapFilter.FOOD -> rawPins.filter { pin ->
                pin.moments.any { m -> m.dishes.any { it.dish.category == DishCategory.FOOD } }
            }
            FoodMapFilter.DRINKS -> rawPins.filter { pin ->
                pin.moments.any { m -> m.dishes.any { it.dish.category == DishCategory.DRINK } }
            }
            FoodMapFilter.OTHER -> rawPins.filter { pin ->
                pin.moments.any { m -> m.dishes.any { it.dish.category == DishCategory.OTHER } }
            }
            FoodMapFilter.FAVORITES -> rawPins.filter { pin ->
                pin.moments.any { m -> m.dishes.any { it.dish.favorite } }
            }
            FoodMapFilter.FOUR_STAR_PLUS -> rawPins.filter { pin ->
                pin.avgRating >= 4.0 || pin.moments.any { m -> m.dishes.any { it.dish.rating >= 4 } }
            }
            FoodMapFilter.STAMPS -> rawPins.filter { it.stamp != null }
            FoodMapFilter.WISHLIST -> rawPins.filter { it.isWishlist }
            FoodMapFilter.BANG_FOR_BUCK -> rawPins
                .filter { it.valueScore != null }
                .sortedByDescending { it.valueScore }
        }
        return filtered
    }

    // --- Web Mercator Slippy-Tile Math (OSM z/x/y) ---

    fun latLonToTileDouble(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val n = 2.0.pow(zoom)
        val x = (lon + 180.0) / 360.0 * n
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) / 2.0 * n
        return x to y
    }

    fun tileDoubleToLatLon(x: Double, y: Double, zoom: Int): Pair<Double, Double> {
        val n = 2.0.pow(zoom)
        val lon = x / n * 360.0 - 180.0
        val latRad = atan(sinh(PI * (1.0 - 2.0 * y / n)))
        val lat = Math.toDegrees(latRad)
        return lat.coerceIn(-85.0511, 85.0511) to lon.coerceIn(-180.0, 180.0)
    }

    /** Computes a centered (lat, lon, zoom) camera framing all given pins cleanly. */
    fun fitCameraToPins(pins: List<FoodMapPin>): Triple<Double, Double, Int> {
        if (pins.isEmpty()) return Triple(35.6812, 139.7671, 12) // Pleasant default center
        if (pins.size == 1) return Triple(pins[0].latitude, pins[0].longitude, 14)
        val minLat = pins.minOf { it.latitude }
        val maxLat = pins.maxOf { it.latitude }
        val minLon = pins.minOf { it.longitude }
        val maxLon = pins.maxOf { it.longitude }
        val centerLat = (minLat + maxLat) / 2.0
        val centerLon = (minLon + maxLon) / 2.0
        val span = max(maxLat - minLat, maxLon - minLon)
        val zoom = when {
            span < 0.005 -> 16
            span < 0.02 -> 14
            span < 0.08 -> 12
            span < 0.35 -> 10
            span < 1.5 -> 8
            span < 6.0 -> 6
            span < 25.0 -> 4
            else -> 2
        }
        return Triple(centerLat, centerLon, min(17, max(2, zoom)))
    }
}
