package com.nouri.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Advisory only: retain the entered calories and never block saving on macro estimates. */
internal fun nutritionReviewNote(calories: String, protein: String, carbs: String, fat: String): String? {
    val values = listOf(calories, protein, carbs, fat).map { text ->
        text.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
    }
    val macroEnergy = values[1] * 4 + values[2] * 4 + values[3] * 9
    if (!macroEnergy.isFinite() || abs(values[0] - macroEnergy) <= max(100.0, max(values[0], macroEnergy) * .2)) return null
    return "Check the portion basis: macros suggest about ${macroEnergy.roundToInt()} kcal, compared with ${values[0].roundToInt()} kcal entered. Rounding, fibre and other label components can explain differences. Your values will be kept as entered."
}
