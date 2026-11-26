package com.nouri.app

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToLong

data class ParsedReceiptLine(
    val name: String,
    val quantity: Int = 1,
    val priceMinorUnits: Long
)

data class ParsedReceipt(
    val currencyCode: String,
    val items: List<ParsedReceiptLine>,
    val subtotalMinor: Long?,
    val servicePercent: Double,
    val taxPercent: Double,
    val tipPercent: Double,
    val totalMinor: Long?
)

data class PricedDishLedgerItem(
    val dish: DishSaveEntity,
    val moment: MomentFull,
    val currencyCode: String,
    val priceMinorUnits: Long
)

data class PlaceSpendSummary(
    val placeName: String,
    val currencyCode: String,
    val totalMinor: Long,
    val visitCount: Int
)

data class MonthlyBillSummary(
    val month: YearMonth,
    val totalsByCurrency: Map<String, Long>,
    val pricedSaveCount: Int,
    val tableCount: Int,
    val priciestDishes: List<PricedDishLedgerItem>,
    val worthItDishes: List<PricedDishLedgerItem>,
    val topPlaces: List<PlaceSpendSummary>,
    val ledger: List<PricedDishLedgerItem>
)

/** Multi-currency formatting preserving every original currency without forced conversion. */
object CurrencyFormat {

    private val zeroDecimalCurrencies = setOf("JPY", "KRW", "IDR", "VND", "CLP", "HUF", "TWD")

    fun decimalsFor(currencyCode: String?): Int =
        if (currencyCode?.uppercase() in zeroDecimalCurrencies) 0 else 2

    fun formatMinor(minorUnits: Long, currencyCode: String?): String {
        val code = currencyCode?.trim()?.uppercase().orEmpty()
        val decimals = decimalsFor(code)
        val amount = if (decimals == 0) {
            String.format(Locale.US, "%,d", minorUnits / 100L)
        } else {
            String.format(Locale.US, "%,.2f", minorUnits / 100.0)
        }
        return if (code.isEmpty()) amount else "$code $amount"
    }

    fun parseMajorToMinor(raw: String): Long? {
        val cleaned = raw.trim().replace(",", "")
        val value = cleaned.toDoubleOrNull() ?: return null
        if (!value.isFinite() || value < 0.0) return null
        return (value * 100.0).roundToLong()
    }
}

/**
 * Pure Kotlin offline paper-receipt OCR parser and dish matcher.
 * Parses multi-currency receipts (USD, EUR, GBP, IDR, JPY, SGD, MYR, THB, PHP, KRW)
 * into line items, service/tax/tip percentages, and totals.
 */
object ReceiptParser {

    private val ignoredKeywords = listOf(
        "subtotal", "sub total", "sub-total", "total", "grand total", "amount due", "balance",
        "tax", "vat", "gst", "ppn", "pb1", "service", "svc", "gratuity", "tip",
        "cash", "change", "visa", "mastercard", "amex", "card", "payment", "paid", "tender",
        "thank you", "terima kasih", "receipt", "invoice", "table", "guest", "server", "cashier",
        "date", "time", "tel", "phone", "www.", "http", "discount", "rounding"
    )

    private val trailingAmountRegex = Regex(
        """(?i)(?:rp\.?|idr|usd|eur|gbp|sgd|myr|rm|thb|php|jpy|krw|[$£€¥₱฿₩])?\s*([0-9]{1,3}(?:[.,][0-9]{3})*(?:[.,][0-9]{1,2})?|[0-9]+(?:[.,][0-9]{1,2})?)\s*$"""
    )
    private val leadingQtyRegex = Regex("""^(\d{1,2})\s*[xX×]?\s+(.+)$""")
    private val percentRegex = Regex("""(\d{1,2}(?:\.\d{1,2})?)\s*%""")

    fun detectCurrency(text: String, fallback: String = "USD"): String {
        val upper = text.uppercase()
        return when {
            "IDR" in upper || Regex("""(?i)\bRP\.?\s*\d""").containsMatchIn(text) -> "IDR"
            "GBP" in upper || "£" in text -> "GBP"
            "EUR" in upper || "€" in text -> "EUR"
            "JPY" in upper || "¥" in text -> "JPY"
            "KRW" in upper || "₩" in text -> "KRW"
            "PHP" in upper || "₱" in text -> "PHP"
            "THB" in upper || "฿" in text -> "THB"
            "SGD" in upper || "S$" in upper -> "SGD"
            "MYR" in upper || Regex("""(?i)\bRM\s*\d""").containsMatchIn(text) -> "MYR"
            "USD" in upper || "$" in text -> "USD"
            else -> fallback.uppercase().ifBlank { "USD" }
        }
    }

    /** Parses an amount token into integer minor units (always x100 internal precision). */
    internal fun parseAmountToken(token: String, currency: String): Long? {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return null
        val isZeroDec = CurrencyFormat.decimalsFor(currency) == 0

        // Handle thousand separators like 45.000 (IDR) or 1,250.50 (USD) or 12,50 (EUR)
        val dotCount = trimmed.count { it == '.' }
        val commaCount = trimmed.count { it == ',' }
        val normalized = when {
            isZeroDec && (dotCount > 0 || commaCount > 0) -> {
                // e.g. 45.000 or 45,000 -> 45000 major units
                val lastSep = maxOf(trimmed.lastIndexOf('.'), trimmed.lastIndexOf(','))
                val digitsAfter = trimmed.length - lastSep - 1
                if (digitsAfter == 3) trimmed.replace(".", "").replace(",", "")
                else trimmed.replace(",", ".")
            }
            dotCount > 0 && commaCount > 0 -> {
                if (trimmed.lastIndexOf('.') > trimmed.lastIndexOf(',')) {
                    trimmed.replace(",", "")
                } else {
                    trimmed.replace(".", "").replace(",", ".")
                }
            }
            commaCount == 1 && dotCount == 0 -> {
                val digitsAfter = trimmed.length - trimmed.lastIndexOf(',') - 1
                if (digitsAfter == 2) trimmed.replace(",", ".") else trimmed.replace(",", "")
            }
            dotCount > 1 -> trimmed.replace(".", "")
            commaCount > 1 -> trimmed.replace(",", "")
            else -> trimmed
        }
        val major = normalized.toDoubleOrNull() ?: return null
        if (!major.isFinite() || major <= 0.0 || major > 100_000_000.0) return null
        return (major * 100.0).roundToLong()
    }

    fun parse(rawOcrText: String, fallbackCurrency: String = "USD"): ParsedReceipt {
        val currency = detectCurrency(rawOcrText, fallbackCurrency)
        val lines = rawOcrText.lines().map { it.trim() }.filter { it.length >= 3 }

        val items = mutableListOf<ParsedReceiptLine>()
        var subtotalMinor: Long? = null
        var serviceMinor: Long? = null
        var servicePctExplicit: Double? = null
        var taxMinor: Long? = null
        var taxPctExplicit: Double? = null
        var tipMinor: Long? = null
        var tipPctExplicit: Double? = null
        var totalMinor: Long? = null

        for (line in lines) {
            val match = trailingAmountRegex.find(line) ?: continue
            val amountToken = match.groupValues[1]
            val minor = parseAmountToken(amountToken, currency) ?: continue
            val labelPart = line.substring(0, match.range.first).trim().trimEnd('-', ':', '.', '*')
            val lower = labelPart.lowercase()

            when {
                "subtotal" in lower || "sub total" in lower || "sub-total" in lower -> {
                    subtotalMinor = minor
                }
                "service" in lower || "svc" in lower || "sc " in lower -> {
                    serviceMinor = minor
                    percentRegex.find(line)?.groupValues?.get(1)?.toDoubleOrNull()?.let { servicePctExplicit = it }
                }
                "tax" in lower || "vat" in lower || "gst" in lower || "ppn" in lower || "pb1" in lower -> {
                    taxMinor = minor
                    percentRegex.find(line)?.groupValues?.get(1)?.toDoubleOrNull()?.let { taxPctExplicit = it }
                }
                "tip" in lower || "gratuity" in lower -> {
                    tipMinor = minor
                    percentRegex.find(line)?.groupValues?.get(1)?.toDoubleOrNull()?.let { tipPctExplicit = it }
                }
                ("total" in lower || "amount due" in lower) && "subtotal" !in lower -> {
                    totalMinor = minor
                }
                labelPart.length >= 2 && ignoredKeywords.none { kw -> kw in lower } && labelPart.any { it.isLetter() } -> {
                    val qtyMatch = leadingQtyRegex.matchEntire(labelPart)
                    val (qty, cleanName) = if (qtyMatch != null) {
                        val q = qtyMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 99) ?: 1
                        q to qtyMatch.groupValues[2].trim()
                    } else {
                        1 to labelPart
                    }
                    if (cleanName.length >= 2) {
                        items += ParsedReceiptLine(name = cleanName, quantity = qty, priceMinorUnits = minor)
                    }
                }
            }
        }

        val effectiveSubtotal = subtotalMinor ?: items.sumOf { it.priceMinorUnits }.takeIf { it > 0L }
        val resolvedServicePct = servicePctExplicit ?: if (serviceMinor != null && effectiveSubtotal != null && effectiveSubtotal > 0L) {
            ((serviceMinor.toDouble() / effectiveSubtotal.toDouble()) * 1000.0).roundToLong() / 10.0
        } else 0.0

        val taxBase = (effectiveSubtotal ?: 0L) + (serviceMinor ?: 0L)
        val resolvedTaxPct = taxPctExplicit ?: if (taxMinor != null && taxBase > 0L) {
            ((taxMinor.toDouble() / taxBase.toDouble()) * 1000.0).roundToLong() / 10.0
        } else 0.0

        val tipBase = taxBase + (taxMinor ?: 0L)
        val resolvedTipPct = tipPctExplicit ?: if (tipMinor != null && tipBase > 0L) {
            ((tipMinor.toDouble() / tipBase.toDouble()) * 1000.0).roundToLong() / 10.0
        } else 0.0

        return ParsedReceipt(
            currencyCode = currency,
            items = items,
            subtotalMinor = effectiveSubtotal,
            servicePercent = resolvedServicePct.coerceIn(0.0, 50.0),
            taxPercent = resolvedTaxPct.coerceIn(0.0, 40.0),
            tipPercent = resolvedTipPct.coerceIn(0.0, 50.0),
            totalMinor = totalMinor
        )
    }

    /**
     * Maps parsed receipt lines onto existing DishSaveEntity items in a Moment:
     * 1. Matches named dishes by token overlap (case-insensitive).
     * 2. Assigns remaining receipt lines to unnamed dishes sequentially.
     * Returns Map<receiptLineIndex, dishSaveId>.
     */
    fun matchLinesToDishes(lines: List<ParsedReceiptLine>, dishes: List<DishSaveEntity>): Map<Int, Long> {
        val result = linkedMapOf<Int, Long>()
        val usedDishIds = mutableSetOf<Long>()

        fun tokens(text: String): Set<String> =
            text.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.toSet()

        // Pass 1: named dish token-overlap matching
        lines.forEachIndexed { idx, line ->
            val lineTokens = tokens(line.name)
            if (lineTokens.isEmpty()) return@forEachIndexed
            val best = dishes
                .filter { it.id !in usedDishIds && it.name.isNotBlank() }
                .map { dish ->
                    val dTokens = tokens(dish.name)
                    val overlap = lineTokens.intersect(dTokens).size
                    dish to overlap
                }
                .filter { (_, overlap) -> overlap > 0 }
                .maxByOrNull { (_, overlap) -> overlap }
                ?.first
            if (best != null) {
                result[idx] = best.id
                usedDishIds += best.id
            }
        }

        // Pass 2: sequential fallback for unnamed dishes
        val remainingDishes = dishes.filter { it.id !in usedDishIds && it.name.isBlank() }.toMutableList()
        lines.indices.forEach { idx ->
            if (idx !in result && remainingDishes.isNotEmpty()) {
                val dish = remainingDishes.removeAt(0)
                result[idx] = dish.id
                usedDishIds += dish.id
            }
        }
        return result
    }
}

/**
 * PlateDiary 2.2 Monthly Bill Receipt & Ledger engine + Nouri Edge Shareable Split Slip.
 */
object PriceAnalytics {

    fun buildMonthlyBill(moments: List<MomentFull>, month: YearMonth): MonthlyBillSummary {
        val monthMoments = moments.filter { m ->
            val date = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()
            date != null && YearMonth.from(date) == month
        }

        val ledger = mutableListOf<PricedDishLedgerItem>()
        monthMoments.forEach { m ->
            m.dishes.forEach { dFull ->
                val price = dFull.dish.priceMinorUnits
                if (price != null && price > 0L) {
                    val currency = dFull.dish.currencyCode?.takeIf { it.isNotBlank() }
                        ?: m.moment.currencyCode.takeIf { it.isNotBlank() }
                        ?: "USD"
                    ledger += PricedDishLedgerItem(dFull.dish, m, currency.uppercase(), price)
                }
            }
        }

        val sortedLedger = ledger.sortedByDescending { it.moment.moment.capturedAt }
        val totalsByCurrency = sortedLedger
            .groupBy { it.currencyCode }
            .mapValues { (_, list) -> list.sumOf { it.priceMinorUnits } }
            .toSortedMap()

        val priciest = sortedLedger
            .sortedByDescending { it.priceMinorUnits }
            .take(3)

        // "The ones worth it": 4★+ or favorited dishes ranked by highest rating per unit cost
        val worthIt = sortedLedger
            .filter { it.dish.rating >= 4 || it.dish.favorite }
            .sortedByDescending { item ->
                val score = maxOf(item.dish.rating, if (item.dish.favorite) 4 else 0)
                (score * 10_000.0) / item.priceMinorUnits.toDouble().coerceAtLeast(1.0)
            }
            .take(3)

        val topPlaces = sortedLedger
            .groupBy { (it.moment.place?.name ?: if (it.moment.moment.isHomeCooked) "Home kitchen" else "Unplaced") to it.currencyCode }
            .map { (key, list) ->
                PlaceSpendSummary(
                    placeName = key.first,
                    currencyCode = key.second,
                    totalMinor = list.sumOf { it.priceMinorUnits },
                    visitCount = list.map { it.moment.moment.id }.distinct().size
                )
            }
            .sortedByDescending { it.totalMinor }
            .take(5)

        val pricedTableCount = sortedLedger.map { it.moment.moment.id }.distinct().size
        return MonthlyBillSummary(
            month = month,
            totalsByCurrency = totalsByCurrency,
            pricedSaveCount = sortedLedger.size,
            tableCount = pricedTableCount,
            priciestDishes = priciest,
            worthItDishes = worthIt,
            topPlaces = topPlaces,
            ledger = sortedLedger
        )
    }

    /** Formats a shareable "Who Owes What" slip for WhatsApp / Messages. */
    fun formatSplitSlip(
        title: String,
        date: String,
        currencyCode: String,
        breakdown: SplitBillCalculator.BillBreakdown,
        companionNames: Map<Long, String>
    ): String = buildString {
        appendLine("$title · $date")
        appendLine("------------------------------")
        breakdown.participants.forEach { p ->
            val who = companionNames[p.companionId] ?: "Guest #${p.companionId}"
            appendLine("$who: ${CurrencyFormat.formatMinor(p.totalMinor, currencyCode)}")
        }
        if (breakdown.unassignedMinor > 0L) {
            appendLine("Unassigned: ${CurrencyFormat.formatMinor(breakdown.unassignedMinor, currencyCode)}")
        }
        appendLine("------------------------------")
        appendLine("Subtotal: ${CurrencyFormat.formatMinor(breakdown.subtotalMinor, currencyCode)}")
        if (breakdown.serviceMinor > 0L) appendLine("Service: ${CurrencyFormat.formatMinor(breakdown.serviceMinor, currencyCode)}")
        if (breakdown.taxMinor > 0L) appendLine("Tax: ${CurrencyFormat.formatMinor(breakdown.taxMinor, currencyCode)}")
        if (breakdown.tipMinor > 0L) appendLine("Tip: ${CurrencyFormat.formatMinor(breakdown.tipMinor, currencyCode)}")
        append("Total: ${CurrencyFormat.formatMinor(breakdown.grandTotalMinor, currencyCode)}")
    }
}
