package com.nouri.app

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val DEFAULT_MOMENT_GROUP_WINDOW_MS = 90L * 60 * 1000
const val DEFAULT_PLACE_PROXIMITY_METERS = 150.0

/**
 * Pure domain helper for PlateDiary's auto-grouping (~90 minutes at the same place)
 * and Nouri's Smart Ordering Memory ("Loved vs. Skip" on return visits).
 */
object MomentGrouping {

    /** Computes Haversine surface distance in meters between two WGS84 coordinates. */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /**
     * Finds the best existing Moment to absorb a new snap:
     * - Must be within [windowMs] (default 90 minutes) of `capturedAt`
     * - Matches either the same `placeId` OR GPS coordinates within [proximityMeters]
     * - If neither has a place or coordinates, falls back to same-day window match only when `allowUnplacedTimeMatch` is true
     */
    fun findMatchingMoment(
        candidates: List<MomentFull>,
        capturedAt: Long,
        placeId: Long? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        windowMs: Long = DEFAULT_MOMENT_GROUP_WINDOW_MS,
        proximityMeters: Double = DEFAULT_PLACE_PROXIMITY_METERS,
        allowUnplacedTimeMatch: Boolean = true
    ): MomentFull? {
        return candidates
            .asSequence()
            .filter { abs(it.moment.capturedAt - capturedAt) <= windowMs }
            .filter { candidate ->
                when {
                    placeId != null && candidate.moment.placeId != null ->
                        candidate.moment.placeId == placeId
                    latitude != null && longitude != null &&
                        candidate.place?.latitude != null && candidate.place.longitude != null ->
                        distanceMeters(
                            latitude, longitude,
                            candidate.place.latitude, candidate.place.longitude
                        ) <= proximityMeters
                    placeId == null && candidate.moment.placeId == null ->
                        allowUnplacedTimeMatch
                    else -> false
                }
            }
            .minByOrNull { abs(it.moment.capturedAt - capturedAt) }
    }

    /** Finds a matching Want-to-Try wishlist place within [proximityMeters] for auto-promotion. */
    fun findNearbyWishlistPlace(
        wishlistPlaces: List<PlaceEntity>,
        latitude: Double,
        longitude: Double,
        proximityMeters: Double = DEFAULT_PLACE_PROXIMITY_METERS
    ): PlaceEntity? {
        return wishlistPlaces
            .asSequence()
            .filter { it.status == PlaceStatus.WANT_TO_TRY && it.latitude != null && it.longitude != null }
            .map { place -> place to distanceMeters(latitude, longitude, place.latitude!!, place.longitude!!) }
            .filter { (_, dist) -> dist <= proximityMeters }
            .minByOrNull { (_, dist) -> dist }
            ?.first
    }

    data class ReturnVisitMemory(
        val visitNumber: Int,
        val lastVisitDate: String?,
        val usualDish: String?,
        val lovedDishes: List<String>,
        val skipDishes: List<String>,
        val lastNote: String?
    )

    /**
     * Builds PlateDiary's "Last time here" summary + Nouri's Edge ("Order Again vs. Skip" + past note)
     * from prior moments at the same place.
     */
    fun buildReturnVisitMemory(pastMomentsAtPlace: List<MomentFull>): ReturnVisitMemory? {
        if (pastMomentsAtPlace.isEmpty()) return null
        val sorted = pastMomentsAtPlace.sortedByDescending { it.moment.capturedAt }
        val namedDishes = sorted.flatMap { it.dishes }.map { it.dish }.filter { it.name.isNotBlank() }

        val usual = namedDishes
            .groupingBy { it.name.trim().lowercase() }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?.let { key -> namedDishes.first { it.name.trim().lowercase() == key }.name.trim() }

        val loved = namedDishes
            .filter { it.rating >= 4 || it.favorite }
            .map { it.name.trim() }
            .distinctBy { it.lowercase() }
            .take(3)

        val skips = namedDishes
            .filter { it.rating in 1..2 && !it.favorite }
            .map { it.name.trim() }
            .distinctBy { it.lowercase() }
            .filterNot { skip -> loved.any { it.equals(skip, ignoreCase = true) } }
            .take(3)

        val lastNote = sorted.firstNotNullOfOrNull { m ->
            m.moment.note.trim().takeIf { it.isNotEmpty() }
                ?: m.dishes.firstNotNullOfOrNull { d -> d.dish.notes.trim().takeIf { it.isNotEmpty() } }
        }

        return ReturnVisitMemory(
            visitNumber = sorted.size + 1,
            lastVisitDate = sorted.first().moment.date,
            usualDish = usual,
            lovedDishes = loved,
            skipDishes = skips,
            lastNote = lastNote
        )
    }
}
