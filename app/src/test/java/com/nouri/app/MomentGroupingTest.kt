package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class MomentGroupingTest {

    private val baseTime = 1_760_000_000_000L

    @Test
    fun groupsSnapsAtSamePlaceWithinNinetyMinutes() {
        val koya = PlaceEntity(id = 10, name = "Koya", latitude = 51.5136, longitude = -0.1355)
        val existing = MomentFull(
            moment = MomentEntity(id = 1, placeId = 10, capturedAt = baseTime, date = "2026-11-23"),
            place = koya
        )

        val inside = MomentGrouping.findMatchingMoment(
            candidates = listOf(existing),
            capturedAt = baseTime + 45 * 60 * 1000L,
            placeId = 10
        )
        assertEquals(1L, inside?.moment?.id)

        val outside = MomentGrouping.findMatchingMoment(
            candidates = listOf(existing),
            capturedAt = baseTime + 95 * 60 * 1000L,
            placeId = 10
        )
        assertNull(outside)

        val otherPlace = MomentGrouping.findMatchingMoment(
            candidates = listOf(existing),
            capturedAt = baseTime + 15 * 60 * 1000L,
            placeId = 99
        )
        assertNull(otherPlace)
    }

    @Test
    fun groupsSnapsByGpsProximityWhenPlaceIdNotYetAssigned() {
        val place = PlaceEntity(id = 2, name = "Warung Bu Sri", latitude = -6.9175, longitude = 107.6191)
        val existing = MomentFull(
            moment = MomentEntity(id = 5, placeId = 2, capturedAt = baseTime, date = "2026-11-23"),
            place = place
        )

        // ~30 meters away
        val near = MomentGrouping.findMatchingMoment(
            candidates = listOf(existing),
            capturedAt = baseTime + 20 * 60 * 1000L,
            latitude = -6.9177,
            longitude = 107.6192
        )
        assertEquals(5L, near?.moment?.id)

        // ~2 km away
        val far = MomentGrouping.findMatchingMoment(
            candidates = listOf(existing),
            capturedAt = baseTime + 20 * 60 * 1000L,
            latitude = -6.9350,
            longitude = 107.6191
        )
        assertNull(far)
    }

    @Test
    fun findsNearbyWantToTryWishlistPlaceForAutoPromotion() {
        val visited = PlaceEntity(id = 1, name = "Already Visited", latitude = 35.6812, longitude = 139.7671, status = PlaceStatus.VISITED)
        val wishlist = PlaceEntity(
            id = 2,
            name = "Ramen Nagi",
            latitude = 35.6814,
            longitude = 139.7672,
            status = PlaceStatus.WANT_TO_TRY,
            mustOrderDish = "Niboshi Ramen"
        )

        val match = MomentGrouping.findNearbyWishlistPlace(listOf(visited, wishlist), 35.6813, 139.7671)
        assertEquals(2L, match?.id)
        assertEquals("Niboshi Ramen", match?.mustOrderDish)
    }

    @Test
    fun buildsReturnVisitMemoryWithUsualLovedAndSkipDishes() {
        val m1 = MomentFull(
            moment = MomentEntity(id = 1, placeId = 10, capturedAt = baseTime - 86_400_000L * 14, date = "2026-11-01", note = "Ask for extra chili oil"),
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Tuna steak", rating = 5, favorite = true)),
                DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Soggy fries", rating = 2))
            )
        )
        val m2 = MomentFull(
            moment = MomentEntity(id = 2, placeId = 10, capturedAt = baseTime - 86_400_000L * 3, date = "2026-11-20", note = "Sit by the counter"),
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 3, momentId = 2, name = "tuna steak", rating = 5)),
                DishSaveFull(DishSaveEntity(id = 4, momentId = 2, name = "Iced matcha", rating = 4))
            )
        )

        val memory = MomentGrouping.buildReturnVisitMemory(listOf(m1, m2))!!
        assertEquals(3, memory.visitNumber)
        assertEquals("2026-11-20", memory.lastVisitDate)
        assertTrue(memory.usualDish.equals("Tuna steak", ignoreCase = true))
        assertTrue(memory.lovedDishes.any { it.equals("Tuna steak", ignoreCase = true) })
        assertTrue(memory.lovedDishes.contains("Iced matcha"))
        assertEquals(listOf("Soggy fries"), memory.skipDishes)
        assertEquals("Sit by the counter", memory.lastNote)
    }
}
