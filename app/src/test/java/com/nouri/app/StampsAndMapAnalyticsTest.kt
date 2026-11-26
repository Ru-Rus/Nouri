package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class StampsAndMapAnalyticsTest {

    private val koyaStamp = StampEntity(id = 1, name = "Koya", designStyle = StampDesignStyle.POSTMARK)
    private val sohoBranch = PlaceEntity(
        id = 10,
        name = "Koya Soho",
        city = "London",
        latitude = 51.5136,
        longitude = -0.1355,
        defaultStampId = 1,
        status = PlaceStatus.VISITED
    )
    private val cityBranch = PlaceEntity(
        id = 11,
        name = "Koya City",
        city = "London",
        latitude = 51.5125,
        longitude = -0.0910,
        status = PlaceStatus.VISITED
    )
    private val cheapNoodleSpot = PlaceEntity(
        id = 12,
        name = "Warung Bu Sri",
        city = "Bandung",
        latitude = -6.9175,
        longitude = 107.6191,
        status = PlaceStatus.VISITED
    )
    private val wishlistSpot = PlaceEntity(
        id = 13,
        name = "Kanada-Ya",
        city = "London",
        latitude = 51.5150,
        longitude = -0.1280,
        status = PlaceStatus.WANT_TO_TRY,
        mustOrderDish = "Truffle ramen"
    )

    private fun sampleMoments(): List<MomentFull> {
        return listOf(
            MomentFull(
                moment = MomentEntity(id = 1, placeId = 10, stampId = 1, capturedAt = 1_760_000_000_000L, date = "2026-11-10", currencyCode = "GBP"),
                place = sohoBranch,
                stamp = koyaStamp,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Tuna steak", category = DishCategory.FOOD, rating = 5, priceMinorUnits = 2400, currencyCode = "GBP", favorite = true))
                )
            ),
            MomentFull(
                moment = MomentEntity(id = 2, placeId = 11, stampId = null, capturedAt = 1_760_100_000_000L, date = "2026-11-12", currencyCode = "GBP"),
                place = cityBranch,
                stamp = null,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 2, momentId = 2, name = "Iced matcha", category = DishCategory.DRINK, rating = 4, priceMinorUnits = 500, currencyCode = "GBP"))
                )
            ),
            MomentFull(
                moment = MomentEntity(id = 3, placeId = 12, stampId = null, capturedAt = 1_760_200_000_000L, date = "2026-11-15", currencyCode = "USD"),
                place = cheapNoodleSpot,
                stamp = null,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 3, momentId = 3, name = "Sate ayam", category = DishCategory.FOOD, rating = 5, priceMinorUnits = 400, currencyCode = "USD"))
                )
            )
        )
    }

    @Test
    fun buildsStampsBookAggregatingBranchesAndUsualDish() {
        val book = StampsAndMapAnalytics.buildStampsBook(
            stamps = listOf(koyaStamp),
            places = listOf(sohoBranch, cityBranch),
            moments = sampleMoments()
        )
        assertEquals(1, book.size)
        val summary = book.single()
        assertEquals(1, summary.visitCount)
        assertEquals("Tuna steak", summary.usualDish)
        assertEquals(listOf(sohoBranch), summary.branches)
    }

    @Test
    fun bulkStampGroupsGuessExistingStampByNamePrefix() {
        val groups = StampsAndMapAnalytics.buildBulkStampGroups(
            places = listOf(sohoBranch, cityBranch, cheapNoodleSpot),
            moments = sampleMoments(),
            stamps = listOf(koyaStamp)
        )
        assertEquals(2, groups.size)
        val koyaCityGroup = groups.first { it.place.id == cityBranch.id }
        assertEquals(koyaStamp.id, koyaCityGroup.guessedStamp?.id)
        val warungGroup = groups.first { it.place.id == cheapNoodleSpot.id }
        assertNull(warungGroup.guessedStamp)
    }

    @Test
    fun filtersFoodMapByCategoryWishlistStampsAndBangForBuck() {
        val places = listOf(sohoBranch, cityBranch, cheapNoodleSpot, wishlistSpot)
        val moments = sampleMoments()
        val stamps = listOf(koyaStamp)

        assertEquals(4, StampsAndMapAnalytics.buildMapPins(places, moments, stamps, FoodMapFilter.ALL).size)
        assertEquals(1, StampsAndMapAnalytics.buildMapPins(places, moments, stamps, FoodMapFilter.WISHLIST).size)
        assertEquals(1, StampsAndMapAnalytics.buildMapPins(places, moments, stamps, FoodMapFilter.DRINKS).size)
        assertEquals(1, StampsAndMapAnalytics.buildMapPins(places, moments, stamps, FoodMapFilter.STAMPS).size)

        // Bang-for-Buck ranks 5★ $4.00 dish ahead of 5★ $24.00 dish
        val bestValue = StampsAndMapAnalytics.buildMapPins(places, moments, stamps, FoodMapFilter.BANG_FOR_BUCK)
        assertEquals(3, bestValue.size)
        assertEquals(cheapNoodleSpot.id, bestValue.first().place.id)
    }

    @Test
    fun webMercatorTileProjectionRoundTripsAccurately() {
        val lat = 51.5136
        val lon = -0.1355
        val (tx, ty) = StampsAndMapAnalytics.latLonToTileDouble(lat, lon, zoom = 14)
        val (backLat, backLon) = StampsAndMapAnalytics.tileDoubleToLatLon(tx, ty, zoom = 14)
        assertEquals(lat, backLat, 0.0001)
        assertEquals(lon, backLon, 0.0001)
    }
}
