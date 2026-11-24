package com.nouri.app

import org.junit.Assert.*
import org.junit.Test

class SplitBillCalculatorTest {

    @Test
    fun splitsSharedAndIndividualDishesWithServiceThenTaxThenTip() {
        val ana = 1L
        val sam = 2L
        val dewi = 3L

        // Shared nachos ($15.00 split 3 ways = $5 each), Ana's tuna ($25.00), Sam's ramen ($20.00), Dewi's tea ($5.00)
        // Subtotal = $65.00 (6500 cents)
        // Service 10% = 650 -> 7150
        // Tax 10% on (subtotal + service) = 715 -> 7865
        // Tip 0% = 0 -> Grand Total = 7865
        val dishes = listOf(
            DishSaveFull(
                dish = DishSaveEntity(id = 1, momentId = 1, name = "Nachos", priceMinorUnits = 1500),
                splitAssignments = listOf(
                    DishSplitAssignmentEntity(1, ana, 1.0),
                    DishSplitAssignmentEntity(1, sam, 1.0),
                    DishSplitAssignmentEntity(1, dewi, 1.0)
                )
            ),
            DishSaveFull(
                dish = DishSaveEntity(id = 2, momentId = 1, name = "Tuna steak", priceMinorUnits = 2500),
                splitAssignments = listOf(DishSplitAssignmentEntity(2, ana, 1.0))
            ),
            DishSaveFull(
                dish = DishSaveEntity(id = 3, momentId = 1, name = "Ramen", priceMinorUnits = 2000),
                splitAssignments = listOf(DishSplitAssignmentEntity(3, sam, 1.0))
            ),
            DishSaveFull(
                dish = DishSaveEntity(id = 4, momentId = 1, name = "Tea", priceMinorUnits = 500),
                splitAssignments = listOf(DishSplitAssignmentEntity(4, dewi, 1.0))
            )
        )
        val bill = MomentBillEntity(
            momentId = 1,
            currencyCode = "USD",
            servicePercent = 10.0,
            taxPercent = 10.0,
            tipPercent = 0.0,
            calculationOrder = BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP
        )

        val result = SplitBillCalculator.calculate(dishes, bill)
        assertEquals(6500L, result.subtotalMinor)
        assertEquals(650L, result.serviceMinor)
        assertEquals(715L, result.taxMinor)
        assertEquals(0L, result.tipMinor)
        assertEquals(7865L, result.grandTotalMinor)
        assertEquals(0L, result.unassignedMinor)

        // Largest-remainder guarantees participant totals sum EXACTLY to grand total
        assertEquals(result.grandTotalMinor, result.participants.sumOf { it.totalMinor })
        assertEquals(3000L, result.participants.first { it.companionId == ana }.subtotalMinor)
        assertEquals(2500L, result.participants.first { it.companionId == sam }.subtotalMinor)
        assertEquals(1000L, result.participants.first { it.companionId == dewi }.subtotalMinor)
    }

    @Test
    fun handlesParallelTaxServiceTipAndUnassignedItems() {
        val dishes = listOf(
            DishSaveFull(
                dish = DishSaveEntity(id = 1, momentId = 1, name = "Shared Pitch", priceMinorUnits = 1000),
                splitAssignments = listOf(
                    DishSplitAssignmentEntity(1, 1L, 1.0),
                    DishSplitAssignmentEntity(1, 2L, 1.0),
                    DishSplitAssignmentEntity(1, 3L, 1.0)
                )
            ),
            DishSaveFull(
                dish = DishSaveEntity(id = 2, momentId = 1, name = "Unclaimed Dessert", priceMinorUnits = 500),
                splitAssignments = emptyList()
            )
        )
        val bill = MomentBillEntity(
            momentId = 1,
            servicePercent = 5.0,
            taxPercent = 10.0,
            tipPercent = 10.0,
            calculationOrder = BillCalculationOrder.PARALLEL_ON_SUBTOTAL
        )

        val result = SplitBillCalculator.calculate(dishes, bill)
        assertEquals(1500L, result.subtotalMinor)
        assertEquals(75L, result.serviceMinor)
        assertEquals(150L, result.taxMinor)
        assertEquals(150L, result.tipMinor)
        assertEquals(1875L, result.grandTotalMinor)
        assertEquals(500L, result.unassignedMinor)
        assertEquals(1000L, result.participants.sumOf { it.subtotalMinor })
    }
}
