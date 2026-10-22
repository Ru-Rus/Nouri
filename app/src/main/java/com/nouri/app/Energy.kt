package com.nouri.app

import kotlin.math.roundToInt

internal data class EnergyEstimate(val bmi: Double, val low: Int, val high: Int)

// Mifflin–St Jeor resting energy, multiplied by the selected activity estimate.
// Without a selected equation, show both equation results as a range.
internal fun estimateEnergy(age: Int, height: Double, weight: Double, activity: String, equation: String): EnergyEstimate? {
    if (age !in 18..120 || !height.isFinite() || height !in 50.0..260.0 || !weight.isFinite() || weight !in 20.0..500.0) return null
    val factor = when (activity) { "Light" -> 1.375; "Active" -> 1.725; "Sedentary" -> 1.2; else -> 1.55 }
    val base = 10 * weight + 6.25 * height - 5 * age
    val low = ((base + if (equation == "Male") 5 else -161) * factor).roundToInt()
    val high = ((base + if (equation == "Female") -161 else 5) * factor).roundToInt()
    return EnergyEstimate(weight / ((height / 100) * (height / 100)), low, high)
}
