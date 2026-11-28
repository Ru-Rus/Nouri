package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class LookAndServedEngineTest {

    @Test
    fun lookCatalogProvidesExactParityCountsAndSanitizesWordmark() {
        assertEquals(14, LookCatalog.palettes.size)
        assertEquals(20, LookCatalog.typeThemes.size)
        assertEquals(20, LookCatalog.curatedLooks.size)
        assertEquals(6, LookCatalog.appIcons.size)

        // Every curated look references a real palette & type theme
        LookCatalog.curatedLooks.forEach { look ->
            assertEquals(look.paletteId, LookCatalog.paletteById(look.paletteId).id)
            assertEquals(look.typeThemeId, LookCatalog.typeThemeById(look.typeThemeId).id)
        }

        assertEquals("MyFoodDiary!", LookCatalog.sanitizeWordmark("  MyFoodDiary!ExtraChars  "))
        assertEquals("Nouri", LookCatalog.sanitizeWordmark("   "))

        // Verify every palette meets WCAG AA contrast (>= 4.5:1) in both Light and Dark schemes
        fun lum(c: androidx.compose.ui.graphics.Color): Double {
            fun ch(v: Float) = if (v <= 0.03928f) v / 12.92 else Math.pow(((v + 0.055) / 1.055), 2.4)
            return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
        }
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
            val l1 = maxOf(lum(a), lum(b))
            val l2 = minOf(lum(a), lum(b))
            return (l1 + 0.05) / (l2 + 0.05)
        }
        LookCatalog.palettes.forEach { pal ->
            listOf(false, true).forEach { dark ->
                val cs = LookCatalog.toColorScheme(pal, forceDark = dark)
                assertTrue("${pal.id} (dark=$dark) onBackground contrast", contrast(cs.onBackground, cs.background) >= 7.0)
                assertTrue("${pal.id} (dark=$dark) onSurface contrast", contrast(cs.onSurface, cs.surface) >= 7.0)
                assertTrue("${pal.id} (dark=$dark) onSurfaceVariant contrast", contrast(cs.onSurfaceVariant, cs.surface) >= 4.5)
                assertTrue("${pal.id} (dark=$dark) primary on surface contrast", contrast(cs.primary, cs.surface) >= 4.5)
                assertTrue("${pal.id} (dark=$dark) onPrimary on primary contrast", contrast(cs.onPrimary, cs.primary) >= 4.5)
            }
        }
    }

    @Test
    fun shareStudioProvidesTwelveTemplatesTwentyCardsAndValidLayouts() {
        assertEquals(12, StudioTemplate.entries.size)
        assertEquals(11, CutoutOutline.all.size) // 10 outlines + NONE
        assertEquals(8, KeepsakeCardType.entries.size)
        assertEquals(8, TextStyleBg.entries.size)
        assertEquals(4, StudioAspectRatio.entries.size)
        assertEquals(20, ShareCardTemplate.entries.size) // 17 PlateDiary + 3 Nouri Edge
        assertEquals(3, ShareCardTemplate.entries.count { it.isNouriEdge })

        StudioTemplate.entries.forEach { tpl ->
            val pts = ServedEngine.layoutPositionsForTemplate(tpl, dishCount = 6, shuffleSeed = 2)
            assertEquals(6, pts.size)
            assertTrue(pts.all { it.first in 0.05f..0.95f && it.second in 0.05f..0.95f })
        }
    }

    @Test
    fun servedStoryComputesDishRegularNewPlacesPersonalityAndLetter() {
        val koya = PlaceEntity(id = 1, name = "Koya", city = "London")
        val ana = CompanionEntity(id = 1, name = "Ana", initials = "AN")
        val moments = listOf(
            MomentFull(
                moment = MomentEntity(id = 1, placeId = 1, capturedAt = 1_760_000_000_000L, date = "2026-11-05", note = "Best Friday"),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Tuna steak", rating = 5, favorite = true)),
                    DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Garlic fries", rating = 4))
                ),
                companions = listOf(ana)
            ),
            MomentFull(
                moment = MomentEntity(id = 2, placeId = 1, capturedAt = 1_760_500_000_000L, date = "2026-11-12"),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 3, momentId = 2, name = "Tuna steak", rating = 5))
                ),
                companions = listOf(ana)
            )
        )

        val monthStory = ServedEngine.buildMonthStory(moments, YearMonth.of(2026, 11))
        assertEquals(3, monthStory.totalSaves)
        assertEquals(2, monthStory.totalTables)
        assertEquals(1, monthStory.uniqueCities)
        assertEquals(1, monthStory.newPlacesCount)
        assertEquals("Tuna steak" to 2, monthStory.dishOfPeriod)
        assertEquals("Koya" to 2, monthStory.regularPlace)
        assertEquals("Ana" to 2, monthStory.topCompanion)
        assertEquals("The Company Keeper", monthStory.personalityTitle)
        assertTrue(monthStory.letter.contains("Tuna steak"))

        val keepsakes = ServedEngine.tellTheStoryKeepsakes(moments.first())
        assertTrue(KeepsakeCardType.POSTMARK in keepsakes)
        assertTrue(KeepsakeCardType.COMPANIONS_TAG in keepsakes)
        assertTrue(KeepsakeCardType.STICKY_NOTE in keepsakes)
    }
}
