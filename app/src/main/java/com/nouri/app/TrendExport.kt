package com.nouri.app

import java.time.LocalDate

/** A bounded, aggregate-only table. Missing intake stays blank, rather than becoming observed zero. */
internal fun trendCsv(days: List<ChartDay>): String {
    require(days.size in 1..366)
    require(days.zipWithNext().all { (a, b) -> b.date == a.date.plusDays(1) })
    return "date,journal_status,food_count,calories_recorded,protein_g,carbs_g,fat_g,data_source\r\n" +
        days.joinToString("\r\n") { day ->
            val totals = day.entries.nutritionTotals()
            val nutrients = if (day.logged) listOf(totals.calories, totals.protein, totals.carbs, totals.fat).map { it.toString() }
                else List(4) { "" }
            (listOf(day.date.toString(), if (day.logged) "recorded_may_be_incomplete" else "no_entry", day.entries.size.toString()) +
                nutrients + "Nouri journal").joinToString(",")
        }
}

internal fun trendExportFileName(from: LocalDate, through: LocalDate) = "nouri-daily-nutrition-$from-to-$through.csv"
