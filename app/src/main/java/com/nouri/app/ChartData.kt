package com.nouri.app

import java.time.LocalDate
import kotlin.math.roundToInt

internal data class NutritionTotals(val calories: Int, val protein: Double, val carbs: Double, val fat: Double)
internal fun List<Entry>.nutritionTotals() = NutritionTotals(calories(), sumOf { it.protein * it.servings },
    sumOf { it.carbs * it.servings }, sumOf { it.fat * it.servings })

internal data class NutritionSlice(val label: String, val value: Double)
internal fun NutritionTotals.macroSlices() = listOf(NutritionSlice("Protein", protein * 4),
    NutritionSlice("Carbs", carbs * 4), NutritionSlice("Fat", fat * 9))
internal fun List<Entry>.mealSlices() = listOf("Breakfast", "Lunch", "Dinner", "Snack").map { meal ->
    NutritionSlice(meal, filter { it.meal == meal }.sumOf { it.calories * it.servings })
}
internal data class ChartDay(val date: LocalDate, val entries: List<Entry>) {
    val calories get() = entries.calories()
    val logged get() = entries.isNotEmpty()
}
internal fun chartDays(entries: List<Entry>, end: LocalDate, count: Int): List<ChartDay> {
    require(count in 1..366)
    val first = end.minusDays((count - 1).toLong()).toString()
    val last = end.toString()
    val grouped = entries.asSequence().filter { it.date >= first && it.date <= last }.groupBy { it.date }
    return (count - 1 downTo 0).map { offset ->
        val date = end.minusDays(offset.toLong())
        ChartDay(date, grouped[date.toString()].orEmpty())
    }
}
internal fun List<ChartDay>.loggedDayAverage(): Int? = filter { it.logged }.takeIf { it.isNotEmpty() }
    ?.let { days -> days.sumOf { it.calories }.toDouble().div(days.size).roundToInt() }
internal fun List<ChartDay>.cumulativeCalories(): List<Int> {
    var running = 0
    return map { running += it.calories; running }
}
