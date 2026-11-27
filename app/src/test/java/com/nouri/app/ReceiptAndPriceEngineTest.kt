package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class ReceiptAndPriceEngineTest {

    @Test
    fun formatsMultiCurrencyZeroAndTwoDecimalAmountsWithoutConversion() {
        assertEquals("USD 24.50", CurrencyFormat.formatMinor(2450L, "USD"))
        assertEquals("IDR 45,000", CurrencyFormat.formatMinor(4_500_000L, "IDR"))
        assertEquals("JPY 1,280", CurrencyFormat.formatMinor(128_000L, "JPY"))
        assertEquals(1875L, CurrencyFormat.parseMajorToMinor("18.75"))
    }

    @Test
    fun parsesUsdAndIdrPaperReceiptsWithServiceAndTax() {
        val usdReceipt = """
            KOYA SOHO
            Table 12
            1x Tuna Steak         24.00
            2x Garlic Fries       14.00
            Iced Matcha            6.00
            Subtotal              44.00
            Service 10%            4.40
            Tax 8%                 3.87
            TOTAL                $52.27
            THANK YOU
        """.trimIndent()

        val parsedUsd = ReceiptParser.parse(usdReceipt)
        assertEquals("USD", parsedUsd.currencyCode)
        assertEquals(3, parsedUsd.items.size)
        assertEquals("Tuna Steak", parsedUsd.items[0].name)
        assertEquals(2400L, parsedUsd.items[0].priceMinorUnits)
        assertEquals(2, parsedUsd.items[1].quantity)
        assertEquals(10.0, parsedUsd.servicePercent, 0.1)
        assertEquals(8.0, parsedUsd.taxPercent, 0.1)
        assertEquals(5227L, parsedUsd.totalMinor)

        val idrReceipt = """
            WARUNG BU SRI
            Sate Ayam         Rp 35.000
            Es Teh Manis      Rp 10.000
            PB1 10%           Rp  4.500
            TOTAL             Rp 49.500
        """.trimIndent()

        val parsedIdr = ReceiptParser.parse(idrReceipt)
        assertEquals("IDR", parsedIdr.currencyCode)
        assertEquals(2, parsedIdr.items.size)
        assertEquals(3_500_000L, parsedIdr.items[0].priceMinorUnits)
        assertEquals(10.0, parsedIdr.taxPercent, 0.1)
    }

    @Test
    fun matchesReceiptLinesToNamedAndUnnamedTableDishes() {
        val lines = listOf(
            ParsedReceiptLine("Seared Tuna Steak", 1, 2400L),
            ParsedReceiptLine("Iced Matcha Latte", 1, 600L)
        )
        val dishes = listOf(
            DishSaveEntity(id = 10, momentId = 1, name = ""),
            DishSaveEntity(id = 11, momentId = 1, name = "Tuna steak")
        )
        val matched = ReceiptParser.matchLinesToDishes(lines, dishes)
        assertEquals(11L, matched[0]) // token overlap on Tuna Steak
        assertEquals(10L, matched[1]) // fallback to unnamed save
    }

    @Test
    fun buildsMonthlyBillReceiptPreservingMultipleCurrenciesAndWorthItRanking() {
        val m1 = MomentFull(
            moment = MomentEntity(id = 1, placeId = 1, capturedAt = 1_760_000_000_000L, date = "2026-11-10", currencyCode = "USD"),
            place = PlaceEntity(id = 1, name = "Koya"),
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Wagyu", rating = 5, priceMinorUnits = 5000L, currencyCode = "USD")),
                DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Onigiri", rating = 5, priceMinorUnits = 450L, currencyCode = "USD"))
            )
        )
        val m2 = MomentFull(
            moment = MomentEntity(id = 2, placeId = 2, capturedAt = 1_760_200_000_000L, date = "2026-11-14", currencyCode = "GBP"),
            place = PlaceEntity(id = 2, name = "Bistro"),
            dishes = listOf(
                DishSaveFull(DishSaveEntity(id = 3, momentId = 2, name = "Tart", rating = 4, priceMinorUnits = 800L, currencyCode = "GBP"))
            )
        )

        val bill = PriceAnalytics.buildMonthlyBill(listOf(m1, m2), YearMonth.of(2026, 11))
        assertEquals(5450L, bill.totalsByCurrency["USD"])
        assertEquals(800L, bill.totalsByCurrency["GBP"])
        assertEquals("Wagyu", bill.priciestDishes.first().dish.name)
        assertEquals("Onigiri", bill.worthItDishes.first().dish.name)
        assertEquals(2, bill.tableCount)
    }

    @Test
    fun formatsShareableSplitSlipWithAllParticipantTotals() {
        val breakdown = SplitBillCalculator.BillBreakdown(
            subtotalMinor = 3000L,
            serviceMinor = 300L,
            taxMinor = 0L,
            tipMinor = 0L,
            grandTotalMinor = 3300L,
            unassignedMinor = 0L,
            participants = listOf(
                SplitBillCalculator.ParticipantTotal(1L, 2000L, 200L, 0L, 0L, 2200L),
                SplitBillCalculator.ParticipantTotal(2L, 1000L, 100L, 0L, 0L, 1100L)
            )
        )
        val slip = PriceAnalytics.formatSplitSlip(
            title = "Dinner at Koya",
            date = "2026-11-23",
            currencyCode = "USD",
            breakdown = breakdown,
            companionNames = mapOf(1L to "Ana", 2L to "Sam")
        )
        assertTrue("Ana: USD 22.00" in slip)
        assertTrue("Sam: USD 11.00" in slip)
        assertTrue("Total: USD 33.00" in slip)
    }
}
