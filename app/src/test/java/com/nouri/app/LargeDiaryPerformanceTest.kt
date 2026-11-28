package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Phase 10: Large-Diary Performance & Memory Hygiene Stress Suite (1,000+ dishes / 250 moments).
 */
class LargeDiaryPerformanceTest {

    private fun buildThousandDishDiary(): Triple<List<MomentFull>, List<PlaceEntity>, List<CompanionEntity>> {
        val places = (1..25).map { i ->
            PlaceEntity(
                id = i.toLong(),
                name = "Bistro $i",
                city = if (i % 2 == 0) "Tokyo" else "Jakarta",
                status = if (i <= 20) PlaceStatus.VISITED else PlaceStatus.WANT_TO_TRY
            )
        }
        val companions = (1..10).map { i ->
            CompanionEntity(id = i.toLong(), name = "Friend$i", initials = "F$i")
        }
        val stamps = (1..8).map { i ->
            StampEntity(id = i.toLong(), name = "Brand $i")
        }
        val currencies = listOf("USD", "JPY", "IDR", "GBP")
        val dishCatalog = listOf("Tonkotsu Ramen", "Pork Udon", "Sate Ayam", "Matcha Latte", "Tuna Steak", "Wood-Fired Pizza", "Croissant", "Beef Rendang")
        val meals = listOf("Breakfast", "Lunch", "Dinner", "Snack")
        val startDate = LocalDate.of(2026, 1, 1)

        var dishId = 1L
        val moments = (1..250).map { mIdx ->
            val date = startDate.plusDays((mIdx - 1).toLong())
            val place = places[(mIdx - 1) % 20]
            val stamp = stamps[(mIdx - 1) % stamps.size]
            val cur = currencies[(mIdx - 1) % currencies.size]
            val comp = companions[(mIdx - 1) % companions.size]
            val dishes = (0 until 4).map { dIdx ->
                val id = dishId++
                val isDrink = dIdx == 3
                val name = dishCatalog[(mIdx + dIdx) % dishCatalog.size]
                DishSaveFull(
                    dish = DishSaveEntity(
                        id = id,
                        momentId = mIdx.toLong(),
                        category = if (isDrink) DishCategory.DRINK else DishCategory.FOOD,
                        name = name,
                        cuisine = if (isDrink) "Café" else "Japanese",
                        rating = ((mIdx + dIdx) % 5) + 1,
                        favorite = (id % 5L == 0L),
                        priceMinorUnits = (800L + (dIdx * 450L)),
                        currencyCode = cur,
                        calories = if (isDrink) 140 else 520,
                        protein = if (isDrink) 4.0 else 28.0
                    )
                )
            }
            MomentFull(
                moment = MomentEntity(
                    id = mIdx.toLong(),
                    placeId = place.id,
                    stampId = stamp.id,
                    capturedAt = 1_767_225_600_000L + (mIdx * 86_400_000L),
                    date = date.toString(),
                    mealType = meals[mIdx % meals.size],
                    currencyCode = cur,
                    isHomeCooked = (mIdx % 7 == 0)
                ),
                place = place,
                stamp = stamp,
                dishes = dishes,
                companions = listOf(comp)
            )
        }
        return Triple(moments, places, companions)
    }

    @Test
    fun analyticsEnginesHandleOneThousandDishesDeterministicallyAndFast() {
        val (moments, places, companions) = buildThousandDishDiary()
        val wishlist = places.filter { it.status == PlaceStatus.WANT_TO_TRY }
        assertEquals(250, moments.size)
        assertEquals(1000, moments.sumOf { it.dishes.size })

        val startMs = System.currentTimeMillis()

        val dishList = BoardAnalytics.buildDishList(moments)
        assertEquals(1000, dishList.size)

        val placesDir = BoardAnalytics.buildPlacesDirectory(places, moments)
        assertEquals(20, placesDir.size)

        val compsDir = BoardAnalytics.buildCompanionsDirectory(companions, moments, wishlist)
        assertEquals(10, compsDir.size)

        val smartRule = SmartCollectionEngine.parsePrompt(
            prompt = "5 stars with Friend1",
            knownCompanions = companions.map { it.name },
            knownPlacesAndCities = places.map { it.name }
        )
        val smartMatches = SmartCollectionEngine.evaluate(smartRule, moments)
        assertTrue(smartMatches.isNotEmpty())
        assertTrue(smartMatches.all { it.dishFull.dish.rating == 5 })

        val monthReceipt = PriceAnalytics.buildMonthlyBill(moments, YearMonth.of(2026, 3))
        assertTrue(monthReceipt.totalsByCurrency.isNotEmpty())

        val yearStory = ServedEngine.buildYearStory(moments, 2026)
        assertEquals(1000, yearStory.totalSaves)
        assertEquals(250, yearStory.totalTables)
        assertNotNull(yearStory.dishOfPeriod)

        val widgetSnap = WidgetSnapshotEngine.buildSnapshot(moments, emptyList(), selectedJarId = null, today = LocalDate.of(2026, 11, 28))
        assertTrue(widgetSnap.cravingPool.size <= 20)
        assertTrue(widgetSnap.saveWallDishes.size <= 6)

        val askResult = AiKitchenEngine.askDiaryOnDevice("Where do I usually go with Friend1?", moments, places, companions, LocalDate.of(2026, 11, 28))
        assertTrue(askResult.cards.isNotEmpty())

        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected 1,000-dish full analytics pass under 5 seconds, took ${elapsedMs}ms", elapsedMs < 5_000L)
    }

    @Test
    fun bitmapMemoryPoolComputesPowerOfTwoDownsamplingCorrectly() {
        assertEquals(1, BitmapMemoryPool.computeInSampleSize(400, 300, maxDim = 480))
        assertEquals(1, BitmapMemoryPool.computeInSampleSize(960, 720, maxDim = 480))
        assertEquals(2, BitmapMemoryPool.computeInSampleSize(1200, 900, maxDim = 480))
        assertEquals(8, BitmapMemoryPool.computeInSampleSize(4032, 3024, maxDim = 480))
        assertEquals(1, BitmapMemoryPool.computeInSampleSize(0, 0, maxDim = 480))
    }
}
