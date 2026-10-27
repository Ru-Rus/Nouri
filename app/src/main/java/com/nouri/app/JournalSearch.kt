package com.nouri.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class JournalFilter(val query: String = "", val meal: String? = null,
    val source: String? = null, val from: LocalDate? = null, val through: LocalDate? = null)

internal fun filterJournal(entries: List<Entry>, filter: JournalFilter): List<Entry> {
    require(filter.from == null || filter.through == null || filter.from <= filter.through)
    val words = filter.query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return entries.asSequence().filter { entry ->
        (filter.meal == null || entry.meal == filter.meal) &&
            (filter.source == null || entry.source == filter.source) &&
            (filter.from == null || entry.date >= filter.from.toString()) &&
            (filter.through == null || entry.date <= filter.through.toString()) &&
            words.all { word -> listOf(entry.name, entry.serving, entry.source).any { it.contains(word, ignoreCase = true) } }
    }.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.id }).toList()
}

/** Bounds both rendering work and the inclusive calendar-day denominator. */
internal fun trendRangeCount(from: String, through: String): Int? {
    val start = runCatching { LocalDate.parse(from) }.getOrNull() ?: return null
    val end = runCatching { LocalDate.parse(through) }.getOrNull() ?: return null
    return (ChronoUnit.DAYS.between(start, end) + 1).takeIf { it in 1L..366L }?.toInt()
}

internal fun libraryBatch(foods: List<Food>, amounts: List<String>, units: List<String>, date: LocalDate, meal: String): List<Entry>? {
    if (foods.isEmpty() || foods.size > 20 || amounts.size != foods.size || units.size != foods.size ||
        meal !in listOf("Breakfast", "Lunch", "Dinner", "Snack")) return null
    return foods.mapIndexed { index, food ->
        val factor = portionFactor(amounts[index], units[index], food.basisQuantity, food.basisUnit) ?: return null
        food.entry(date, factor, meal)
    }
}
