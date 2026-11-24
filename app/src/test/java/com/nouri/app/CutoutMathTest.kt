package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class CutoutMathTest {

    @Test
    fun filtersNoiseAndDeduplicatesOverlappingBoxes() {
        val plateA = NormBox(0.10f, 0.10f, 0.45f, 0.45f, confidence = 0.95f, suggestedCategory = DishCategory.FOOD)
        val duplicateA = NormBox(0.12f, 0.11f, 0.46f, 0.46f, confidence = 0.70f, suggestedCategory = DishCategory.FOOD)
        val drinkB = NormBox(0.60f, 0.15f, 0.85f, 0.48f, confidence = 0.88f, suggestedCategory = DishCategory.DRINK)
        val tinyNoise = NormBox(0.01f, 0.01f, 0.05f, 0.05f, confidence = 0.99f)
        val fullFrame = NormBox(0.0f, 0.0f, 1.0f, 1.0f, confidence = 0.99f)

        val kept = CutoutMath.filterAndDeduplicateBoxes(listOf(plateA, duplicateA, drinkB, tinyNoise, fullFrame))
        assertEquals(2, kept.size)
        assertEquals(plateA, kept[0])
        assertEquals(drinkB, kept[1])
    }

    @Test
    fun lassoPointInPolygonDetectsInteriorAndExterior() {
        val square = listOf(
            NormPoint(10f, 10f),
            NormPoint(50f, 10f),
            NormPoint(50f, 50f),
            NormPoint(10f, 50f)
        )
        assertTrue(CutoutMath.pointInPolygon(30f, 30f, square))
        assertFalse(CutoutMath.pointInPolygon(5f, 30f, square))
        assertFalse(CutoutMath.pointInPolygon(60f, 60f, square))
    }

    @Test
    fun foregroundMaskSeparatesColoredDishFromUniformTableBackground() {
        val w = 40
        val h = 40
        val woodBg = 0xFF_D8_C3_A5.toInt()
        val redDish = 0xFF_C8_28_28.toInt()
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val dx = x - 20
            val dy = y - 20
            if (dx * dx + dy * dy <= 10 * 10) redDish else woodBg
        }

        val alpha = CutoutMath.computeForegroundAlphaMask(pixels, w, h)
        // Corner background must be transparent; center of dish must be opaque
        assertEquals(0, alpha[0].toInt() and 0xFF)
        assertEquals(0, alpha[w - 1].toInt() and 0xFF)
        assertTrue((alpha[20 * w + 20].toInt() and 0xFF) > 200)

        // Die-cut dilation expands border beyond the raw dish radius
        val dilated = CutoutMath.dilateAlphaForDieCutBorder(alpha, w, h, radiusPx = 3)
        val originalOpaque = alpha.count { (it.toInt() and 0xFF) > 127 }
        val dilatedOpaque = dilated.count { (it.toInt() and 0xFF) > 127 }
        assertTrue(dilatedOpaque > originalOpaque)
    }

    @Test
    fun shapeMasksProduceExpectedOpacityAtCenterAndCorners() {
        val w = 40
        val h = 40
        CutoutShape.entries.forEach { shape ->
            val mask = CutoutMath.computeShapeAlphaMask(w, h, shape)
            assertEquals(255, mask[20 * w + 20].toInt() and 0xFF)
            assertEquals(0, mask[0].toInt() and 0xFF)
        }
    }

    @Test
    fun infersFoodDrinkOrOtherCategoryFromObjectLabel() {
        assertEquals(DishCategory.FOOD, CutoutMath.inferCategoryFromLabel("Food"))
        assertEquals(DishCategory.DRINK, CutoutMath.inferCategoryFromLabel("Coffee cup"))
        assertEquals(DishCategory.OTHER, CutoutMath.inferCategoryFromLabel("Home good"))
        assertEquals(DishCategory.OTHER, CutoutMath.inferCategoryFromLabel(null))
    }
}
