package com.nouri.app

/** Returns a serving multiplier; weight and volume are deliberately never interchangeable. */
internal fun portionFactor(input: String, unit: String, basisQuantity: Double?, basisUnit: String?): Double? {
    val amount = input.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    val factor = if (unit == "servings") amount else {
        if (unit !in listOf("g", "ml") || unit != basisUnit || basisQuantity == null || !basisQuantity.isFinite() || basisQuantity <= 0) return null
        amount / basisQuantity
    }
    return factor.takeIf { it.isFinite() && it in .000001..10000.0 }
}

internal fun validBasis(quantity: Double?, unit: String?): Boolean =
    if (quantity == null && unit == null) true else quantity != null && quantity.isFinite() && quantity > 0 && unit in listOf("g", "ml")
