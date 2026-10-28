package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class PortionsTest {
    @Test fun switchingUnitsPreservesFractionalAmountsAcrossRepeatedEdits() {
        var amount = ".3"
        repeat(20) {
            amount = convertedPortionAmount(amount, "servings", "g", 100.0, "g")!!
            assertEquals(30.0, amount.toDouble(), .000001)
            amount = convertedPortionAmount(amount, "g", "servings", 100.0, "g")!!
            assertEquals(.3, amount.toDouble(), .000001)
        }
        assertEquals("250.0", convertedPortionAmount("2.5", "servings", "ml", 100.0, "ml"))
        assertEquals("2.5", convertedPortionAmount("250", "ml", "servings", 100.0, "ml"))
    }
    @Test fun invalidOrUnknownUnitSwitchNeverReinterpretsInput() {
        for (input in listOf("unfinished", "", "0", "NaN", "Infinity", "-1")) {
            assertNull(convertedPortionAmount(input, "servings", "g", 100.0, "g"))
        }
        assertNull(convertedPortionAmount("1", "servings", "g", null, null))
        assertNull(convertedPortionAmount("1", "g", "ml", 100.0, "g"))
        assertNull(convertedPortionAmount("1", "servings", "cups", 100.0, "cups"))
    }
    @Test fun unitConversionDoesNotApplyAiCountCorrectionTwice() {
        val row = ReviewDraft("Hotdogs", "3 hotdogs (150 g)", "450", "18", "6", "39", "AI chat estimate",
            estimatedCount = "3", eatenCount = "4", basisQuantity = "150", basisUnit = "g")
        val grams = convertedPortionAmount(row.amount, row.quantityUnit, "g", 150.0, "g")!!
        val changed = row.copy(amount = grams, quantityUnit = "g")
        assertEquals(600, changed.food()!!.calories)
        assertEquals(row.factor()!!, changed.factor()!!, .000001)
        assertNull(changed.copy(amount = "unfinished").factor())
    }
    @Test fun convertsOnlyMatchingKnownUnits() {
        assertEquals(.3, portionFactor("30", "g", 100.0, "g")!!, .000001)
        assertEquals(2.5, portionFactor("250", "ml", 100.0, "ml")!!, .000001)
        assertEquals(.25, portionFactor("100", "g", 400.0, "g")!!, .000001)
        assertNull(portionFactor("30", "ml", 100.0, "g"))
        assertNull(portionFactor("30", "g", null, null))
    }
    @Test fun rejectsInvalidAmountsWithoutGuessing() {
        listOf("NaN", "Infinity", "-1", "0", "1,000", "no").forEach { assertNull(portionFactor(it, "g", 100.0, "g")) }
        assertFalse(validBasis(0.0, "g"))
        assertFalse(validBasis(100.0, "cups"))
        assertTrue(validBasis(null, null))
    }
    @Test fun gramDraftPreservesBasisAndAvoidsIntermediateRounding() {
        val r = ReviewDraft("Oats", "100 g", "380", "13", "68", "7", "Label", amount = "30", basisQuantity = "100", basisUnit = "g", quantityUnit = "g")
        val d = CaptureDraft(date = "2026-10-26", mode = "barcode", portions = "2", review = listOf(r))
        val restored = decodeDraft(encodeDraft(d))
        assertEquals(d, restored)
        val entry = restored.entries()!!.single()
        assertEquals(228, listOf(entry).calories())
        assertEquals(.6, entry.servings, .000001)
        assertEquals(100.0, entry.libraryFood().basisQuantity!!, .000001)
        assertEquals("g", entry.basisUnit)
    }
    @Test fun backupPreservesDirectQuantityReferences() {
        val f = Food(name = "Milk", serving = "100 ml", calories = 60, protein = 3.0, carbs = 5.0, fat = 3.0, basisQuantity = 100.0, basisUnit = "ml")
        val b = JournalBackup(Profile(name = "Test"), listOf(f), listOf(f.entry(java.time.LocalDate.now(), 2.5, "Breakfast")))
        val actual = decodeBackup(encodeBackup(b))
        assertEquals(b, actual.copy(exportedAt = null, appVersion = null))
    }
}
