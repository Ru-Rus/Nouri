package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AiKitchenAndPlateTest {

    private fun sampleData(): Triple<List<MomentFull>, List<PlaceEntity>, List<CompanionEntity>> {
        val koya = PlaceEntity(id = 1, name = "Koya", city = "London", notes = "Sit at the counter")
        val warung = PlaceEntity(id = 2, name = "Warung Sate", city = "Jakarta")
        val ana = CompanionEntity(id = 1, name = "Ana", initials = "AN")
        val moments = listOf(
            MomentFull(
                moment = MomentEntity(
                    id = 1, placeId = 1, capturedAt = 1_760_000_000_000L,
                    date = "2026-11-07", mealType = "Dinner", currencyCode = "GBP", note = "Ask for extra broth"
                ),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 10, momentId = 1, name = "Pork Udon", rating = 5, favorite = true, priceMinorUnits = 1850, currencyCode = "GBP")),
                    DishSaveFull(DishSaveEntity(id = 11, momentId = 1, name = "Matcha Latte", category = DishCategory.DRINK, rating = 4, priceMinorUnits = 550, currencyCode = "GBP"))
                ),
                companions = listOf(ana)
            ),
            MomentFull(
                moment = MomentEntity(
                    id = 2, placeId = 2, capturedAt = 1_760_600_000_000L,
                    date = "2026-11-14", mealType = "Dinner", currencyCode = "IDR", note = "Smoky peanut sauce"
                ),
                place = warung,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 12, momentId = 2, name = "Sate Ayam", rating = 5, priceMinorUnits = 4500000, currencyCode = "IDR")),
                    DishSaveFull(DishSaveEntity(id = 13, momentId = 2, name = "Cold Soup", rating = 2, priceMinorUnits = 2000000, currencyCode = "IDR"))
                ),
                companions = emptyList()
            ),
            MomentFull(
                moment = MomentEntity(
                    id = 3, placeId = 1, capturedAt = 1_760_900_000_000L,
                    date = "2026-11-15", mealType = "Lunch", currencyCode = "GBP"
                ),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 14, momentId = 3, name = "", category = DishCategory.FOOD))
                ),
                companions = listOf(ana)
            )
        )
        return Triple(moments, listOf(koya, warung), listOf(ana))
    }

    @Test
    fun readTheTableNeverOverwritesUserNameRespectsCaloriesToggleAndSupportsFixARead() {
        val (moments, _, _) = sampleData()
        val koyaDinner = moments[0]
        val koyaReturn = moments[2]

        // 1. Prior names at Koya are reused for unnamed return dishes
        val prior = AiKitchenEngine.priorDishNamesAtPlace(1L, moments)
        assertTrue("Pork Udon" in prior)

        val readOff = AiKitchenEngine.readTableOnDevice(koyaReturn, moments, trackCalories = false)
        assertEquals(1, readOff.size)
        assertEquals("Pork Udon", readOff.first().suggestedName)
        assertNull(readOff.first().roughCalories)

        val readOn = AiKitchenEngine.readTableOnDevice(koyaReturn, moments, trackCalories = true)
        assertNotNull(readOn.first().roughCalories)

        // 2. applyReadResult NEVER overwrites a manually typed dish name
        val existingNamed = koyaDinner.dishes[0].dish
        val aiSuggestion = DishReadResult(
            dishId = existingNamed.id,
            suggestedName = "Ramen Bowl",
            cuisine = "Japanese",
            tags = listOf("noodles", "broth", "warm"),
            roughCalories = 610
        )
        val mergedWithoutCals = AiKitchenEngine.applyReadResult(existingNamed, aiSuggestion, trackCalories = false)
        assertEquals("Pork Udon", mergedWithoutCals.name)
        assertEquals("Ramen Bowl", mergedWithoutCals.aiSuggestedName)
        assertEquals("Japanese", mergedWithoutCals.cuisine)
        assertNull(mergedWithoutCals.calories)

        val mergedWithCals = AiKitchenEngine.applyReadResult(existingNamed, aiSuggestion, trackCalories = true)
        assertEquals("Pork Udon", mergedWithCals.name)
        assertEquals(610, mergedWithCals.calories)

        // 3. Fix a Read prioritizes the user's own words
        val fixed = AiKitchenEngine.readTableOnDevice(
            moment = koyaReturn,
            allMoments = moments,
            trackCalories = true,
            targetDishId = 14L,
            userFixHint = "chicken katsu curry"
        )
        assertEquals("Chicken katsu curry", fixed.first().suggestedName)
        assertEquals("Japanese", fixed.first().cuisine)

        // 4. Parses fenced JSON from BYOK / Zero-API Chat Handoff
        val fenced = """
            ```json
            {"dishes":[{"dishId":14,"name":"Tempura Udon","cuisine":"Japanese","tags":["crispy","noodles"],"calories":640}]}
            ```
        """.trimIndent()
        val parsed = AiKitchenEngine.parseReadTableJson(fenced, listOf(14L), trackCalories = true, sourceLabel = "Chat Handoff")
        assertEquals(1, parsed.size)
        assertEquals("Tempura Udon", parsed[0].suggestedName)
        assertEquals(640, parsed[0].roughCalories)
    }

    @Test
    fun askDiaryUnderstandsCompanionsPricesDishesAndLocalPreFiltering() {
        val (moments, places, companions) = sampleData()
        val today = LocalDate.of(2026, 11, 20)

        // Companion Q&A
        val withAna = AiKitchenEngine.askDiaryOnDevice("Where do I usually go with Ana?", moments, places, companions, today)
        assertTrue(withAna.answerText.contains("Koya"))
        assertTrue(withAna.cards.any { it.type == AskResultCardType.PLACE && it.title == "Koya" })

        // Dish recency Q&A
        val lastSate = AiKitchenEngine.askDiaryOnDevice("Where did I last have sate?", moments, places, companions, today)
        assertTrue(lastSate.answerText.contains("Warung Sate"))
        assertEquals(1, lastSate.matchedRowCount)

        // Priciest dinner Q&A
        val priciest = AiKitchenEngine.askDiaryOnDevice("What were my priciest dinners?", moments, places, companions, today)
        assertTrue(priciest.cards.any { it.type == AskResultCardType.DISH })
        assertTrue(priciest.answerText.contains("Matched spend"))

        // Suggested prompts generated locally from real tables
        val prompts = AiKitchenEngine.suggestedAskPrompts(moments, places, companions)
        assertTrue(prompts.isNotEmpty())
        assertTrue(prompts.any { it.contains("Ana") })
    }

    @Test
    fun hereAgainServedLetterAndSmartCollectionFallbackWorkOffline() {
        val (moments, places, _) = sampleData()
        val koya = places[0]
        val koyaMoments = moments.filter { it.moment.placeId == koya.id }

        val hereAgain = AiKitchenEngine.distillHereAgainOnDevice(koya, koyaMoments)
        assertTrue(hereAgain.contains("Pork Udon"))

        val story = ServedEngine.buildMonthStory(moments, YearMonth.of(2026, 11))
        val aiLetter = AiKitchenEngine.composeServedAiLetterOnDevice(story)
        assertTrue(aiLetter.contains(story.periodLabel))
        assertTrue(aiLetter.contains(story.personalityTitle))

        // Smart collection fallback refines leftover words like "amazing", "homemade", "budget"
        val base = SmartCollectionEngine.parsePrompt("amazing homemade budget coffee")
        val refined = AiKitchenEngine.refineSmartRuleOnDevice(base, emptyList(), emptyList())
        assertEquals(4, refined.minRating)
        assertEquals(true, refined.homeCookedFilter)
        assertEquals(1500L, refined.maxPriceMinor)
        assertEquals(DishCategory.DRINK, refined.category)
    }

    @Test
    fun caloriesOnAPlateAggregatesWithoutDoubleCountingAndRespectsOptInTarget() {
        val date = LocalDate.of(2026, 11, 15)
        val linkedEntry = Entry(id = 50, date = date.toString(), meal = "Lunch", name = "Oats", serving = "1 bowl", servings = 1.0, calories = 350, protein = 14.0, carbs = 55.0, fat = 7.0)
        val moments = listOf(
            MomentFull(
                moment = MomentEntity(id = 1, date = date.toString(), mealType = "Dinner"),
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Oats", calories = 350, legacyEntryId = 50)),
                    DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Salmon Bowl", calories = 600, protein = 35.0, carbs = 45.0, fat = 20.0))
                )
            )
        )

        // When trackCalories is OFF, rimProgress stays null (no target pressure)
        val calmProfile = Profile(trackCalories = false, calories = 2000)
        val offSummary = CaloriesPlateEngine.buildDaySummary(date, moments, listOf(linkedEntry), calmProfile)
        assertEquals(950, offSummary.totalCalories) // 350 (entry, not double counted) + 600 (unlinked dish)
        assertNull(offSummary.targetCalories)
        assertNull(offSummary.rimProgress)

        // When trackCalories is ON with target 2000, rim fills proportionally
        val activeProfile = Profile(trackCalories = true, calories = 2000)
        val onSummary = CaloriesPlateEngine.buildDaySummary(date, moments, listOf(linkedEntry), activeProfile)
        assertEquals(950, onSummary.totalCalories)
        assertEquals(49.0, onSummary.proteinGrams, 0.01)
        assertEquals(2000, onSummary.targetCalories)
        assertEquals(0.475f, onSummary.rimProgress ?: 0f, 0.001f)

        // Radial dish coordinates stay cleanly inside plate bounds
        val coords = CaloriesPlateEngine.radialDishPositions(8)
        assertEquals(8, coords.size)
        assertTrue(coords.all { (x, y) -> x in 0.1f..0.9f && y in 0.1f..0.9f })
    }
}
