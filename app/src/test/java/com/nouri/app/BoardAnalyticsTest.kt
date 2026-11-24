package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class BoardAnalyticsTest {

    private val koya = PlaceEntity(id = 1, name = "Koya", city = "London")
    private val wishlistRamen = PlaceEntity(
        id = 9,
        name = "Kanada-Ya",
        city = "London",
        status = PlaceStatus.WANT_TO_TRY,
        mustOrderDish = "Tonkotsu ramen",
        wishlistNotes = "Japanese noodle spot"
    )
    private val ana = CompanionEntity(id = 10, name = "Ana", initials = "AN")

    private fun sampleMoments(): List<MomentFull> {
        val m1 = MomentFull(
            moment = MomentEntity(id = 1, placeId = 1, capturedAt = 1_760_000_000_000L, date = "2026-11-05", note = "Rainy night"),
            place = koya,
            stamp = StampEntity(id = 1, name = "Koya"),
            dishes = listOf(
                DishSaveFull(
                    dish = DishSaveEntity(id = 1, momentId = 1, name = "Tuna steak", cuisine = "Japanese", rating = 5, favorite = true),
                    tags = listOf(TagEntity(id = 1, name = "seared"))
                ),
                DishSaveFull(
                    dish = DishSaveEntity(id = 2, momentId = 1, name = "Iced matcha", category = DishCategory.DRINK, cuisine = "Japanese", rating = 4)
                )
            ),
            companions = listOf(ana)
        )
        val m2 = MomentFull(
            moment = MomentEntity(id = 2, placeId = 1, capturedAt = 1_760_500_000_000L, date = "2026-11-18", isHomeCooked = false),
            place = koya,
            dishes = listOf(
                DishSaveFull(
                    dish = DishSaveEntity(id = 3, momentId = 2, name = "tuna steak", cuisine = "Japanese", rating = 5)
                )
            ),
            companions = listOf(ana)
        )
        val m3 = MomentFull(
            moment = MomentEntity(id = 3, placeId = null, capturedAt = 1_760_600_000_000L, date = "2026-11-18", isHomeCooked = true),
            dishes = listOf(
                DishSaveFull(
                    dish = DishSaveEntity(id = 4, momentId = 3, name = "Oatmeal", rating = 3)
                )
            )
        )
        return listOf(m1, m2, m3)
    }

    @Test
    fun filtersEatingOutVersusHomeCookedMoments() {
        val moments = sampleMoments()
        assertEquals(3, BoardAnalytics.filterMoments(moments, DiarySourceFilter.ALL).size)
        assertEquals(2, BoardAnalytics.filterMoments(moments, DiarySourceFilter.EATING_OUT).size)
        assertEquals(1, BoardAnalytics.filterMoments(moments, DiarySourceFilter.HOME_COOKED).size)
    }

    @Test
    fun buildsMonthCalendarPickingHighestRatedOrFavoriteHeroDish() {
        val calendar = BoardAnalytics.buildMonthCalendar(sampleMoments(), YearMonth.of(2026, 11))
        assertEquals(2, calendar.size)
        val nov5 = calendar[LocalDate.of(2026, 11, 5)]!!
        assertEquals(2, nov5.saveCount)
        assertEquals("Tuna steak", nov5.heroDish.name)

        val nov18 = calendar[LocalDate.of(2026, 11, 18)]!!
        assertEquals(2, nov18.saveCount)
        assertEquals("tuna steak", nov18.heroDish.name)
    }

    @Test
    fun computesRepeatCountsAndGroupsByMonth() {
        val list = BoardAnalytics.buildDishList(sampleMoments(), sortByFrequency = true)
        assertEquals(4, list.size)
        assertEquals(2, list.first().repeatCount)
        val byMonth = BoardAnalytics.groupDishesByMonth(list)
        assertEquals(listOf("2026-11"), byMonth.map { it.first })
    }

    @Test
    fun buildsPlacesDirectoryAndCompanionTasteMatchWithWishlistRecommendation() {
        val moments = sampleMoments()
        val placesDir = BoardAnalytics.buildPlacesDirectory(listOf(koya, wishlistRamen), moments)
        assertEquals(1, placesDir.size)
        assertEquals(2, placesDir.single().visitCount)
        assertEquals("Tuna steak", placesDir.single().usualDish)

        val companionsDir = BoardAnalytics.buildCompanionsDirectory(listOf(ana), moments, listOf(wishlistRamen))
        val anaSummary = companionsDir.single()
        assertEquals(2, anaSummary.sharedMomentCount)
        assertEquals("2026-11-05", anaSummary.firstMealDate)
        assertEquals("Koya", anaSummary.firstPlaceName)
        assertTrue(anaSummary.usualTogether.equals("Tuna steak", ignoreCase = true))
        assertEquals(listOf("Japanese"), anaSummary.tasteMatch.sharedCuisines)
        assertEquals(listOf(wishlistRamen), anaSummary.tasteMatch.suggestedWishlistSpots)
    }

    @Test
    fun unifiedSearchMatchesDishesTagsCitiesCompanionsAndNotes() {
        val moments = sampleMoments()
        assertEquals(1, BoardAnalytics.searchDiary("seared", moments, listOf(koya), listOf(ana)).matchingDishes.size)
        assertEquals(1, BoardAnalytics.searchDiary("london", moments, listOf(koya), listOf(ana)).matchingPlaces.size)
        assertEquals(2, BoardAnalytics.searchDiary("ana", moments, listOf(koya), listOf(ana)).matchingMoments.size)
        assertEquals(1, BoardAnalytics.searchDiary("rainy", moments, listOf(koya), listOf(ana)).matchingMoments.size)
        assertEquals("AN", BoardAnalytics.initialsFor("Ana"))
        assertEquals("JD", BoardAnalytics.initialsFor("Jane Doe"))
    }
}
