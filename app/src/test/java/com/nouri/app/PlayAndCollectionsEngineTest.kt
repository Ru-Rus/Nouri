package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PlayAndCollectionsEngineTest {

    private val ana = CompanionEntity(id = 1, name = "Ana", initials = "AN")
    private val koya = PlaceEntity(id = 10, name = "Koya", city = "London")

    private fun sampleMoments(): List<MomentFull> {
        val m1 = MomentFull(
            moment = MomentEntity(id = 1, placeId = 10, capturedAt = 1_760_000_000_000L, date = "2026-09-12", mealType = "Dinner"),
            place = koya,
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Tonkotsu ramen", category = DishCategory.FOOD, rating = 5, priceMinorUnits = 1200L, protein = 28.0, favorite = true)),
                DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Iced matcha", category = DishCategory.DRINK, rating = 4, priceMinorUnits = 500L)),
                DishSaveFull(DishSaveEntity(id = 3, momentId = 1, name = "Table candle", category = DishCategory.OTHER))
            ),
            companions = listOf(ana)
        )
        val m2 = MomentFull(
            moment = MomentEntity(id = 2, placeId = 10, capturedAt = 1_726_000_000_000L, date = "2025-11-26", mealType = "Dinner"),
            place = koya,
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 4, momentId = 2, name = "Wagyu don", category = DishCategory.FOOD, rating = 5, priceMinorUnits = 3500L, protein = 34.0))
            ),
            companions = listOf(ana)
        )
        val m3 = MomentFull(
            moment = MomentEntity(id = 3, placeId = null, capturedAt = 1_761_000_000_000L, date = "2026-11-20", mealType = "Lunch", isHomeCooked = true),
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 5, momentId = 3, name = "Chicken bowl", category = DishCategory.FOOD, rating = 4, protein = 42.0))
            )
        )
        return listOf(m1, m2, m3)
    }

    @Test
    fun smartCollectionsParsesComplexSentencesWithBudgetMacroAndCompanionRules() {
        val moments = sampleMoments()
        val today = LocalDate.of(2026, 11, 26)

        val rule1 = SmartCollectionEngine.parsePrompt(
            prompt = "5 stars ramen with Ana under $15 this year",
            today = today,
            knownCompanions = listOf("Ana"),
            knownPlacesAndCities = listOf("Koya", "London")
        )
        val matched1 = SmartCollectionEngine.evaluate(rule1, moments)
        assertEquals(1, matched1.size)
        assertEquals("Tonkotsu ramen", matched1.single().dishFull.dish.name)

        val rule2 = SmartCollectionEngine.parsePrompt("high protein home cooked", today = today)
        val matched2 = SmartCollectionEngine.evaluate(rule2, moments)
        assertEquals(1, matched2.size)
        assertEquals("Chicken bowl", matched2.single().dishFull.dish.name)

        val rule3 = SmartCollectionEngine.parsePrompt("September drinks", today = today)
        val matched3 = SmartCollectionEngine.evaluate(rule3, moments)
        assertEquals(1, matched3.size)
        assertEquals("Iced matcha", matched3.single().dishFull.dish.name)
    }

    @Test
    fun cravingWheelExcludesOtherAndAppliesGroupVetoesSafely() {
        val moments = sampleMoments()
        val eligible = CravingWheelEngine.eligibleOptions(moments, CravingMood.ALL)
        assertEquals(4, eligible.size)
        assertTrue(eligible.none { it.dish.category == DishCategory.OTHER })

        val dealt = CravingWheelEngine.dealOptions(eligible, maxCount = 10, seed = 42L)
        assertEquals(4, dealt.size)

        // Veto 2 of 4 -> 2 remain
        val vetoedTwo = CravingWheelEngine.applyGroupVetoes(dealt, setOf(dealt[0].dish.id, dealt[1].dish.id))
        assertEquals(2, vetoedTwo.size)

        // Trying to veto all 4 still preserves at least 2 options so the wheel can spin
        val vetoedAll = CravingWheelEngine.applyGroupVetoes(dealt, dealt.map { it.dish.id }.toSet())
        assertEquals(2, vetoedAll.size)

        val ids = listOf(1L, 2L, 4L, 5L, 9L)
        assertEquals(ids, CravingWheelEngine.decodeDishIds(CravingWheelEngine.encodeDishIds(ids)))
    }

    @Test
    fun youPageSummaryFindsOneYearAgoAnniversaryAndRhythm() {
        val summary = YouPageAnalytics.buildSummary(
            moments = sampleMoments(),
            places = listOf(koya),
            companions = listOf(ana),
            today = LocalDate.of(2026, 11, 26)
        )
        assertEquals(5, summary.totalSaves)
        assertEquals(3, summary.totalTables)
        assertEquals("A year ago", summary.anniversaryLabel)
        assertEquals(2L, summary.anniversaryMemory?.moment?.id)
        assertEquals("Dinner", summary.favoriteMealTime)
    }
}
