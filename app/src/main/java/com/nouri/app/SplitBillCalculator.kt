package com.nouri.app

import kotlin.math.roundToLong

/**
 * Nouri Edge: Live Tabletop Split-Bill Engine.
 * Works purely in integer minor units (e.g., cents) to avoid floating-point drift,
 * supports weighted dish sharing across companions, and honors regional
 * service -> tax -> tip calculation orders.
 */
object SplitBillCalculator {

    data class ParticipantTotal(
        val companionId: Long,
        val subtotalMinor: Long,
        val serviceMinor: Long,
        val taxMinor: Long,
        val tipMinor: Long,
        val totalMinor: Long
    )

    data class BillBreakdown(
        val subtotalMinor: Long,
        val serviceMinor: Long,
        val taxMinor: Long,
        val tipMinor: Long,
        val grandTotalMinor: Long,
        val unassignedMinor: Long,
        val participants: List<ParticipantTotal>
    )

    fun calculate(
        dishes: List<DishSaveFull>,
        bill: MomentBillEntity
    ): BillBreakdown {
        val pricedDishes = dishes.filter { (it.dish.priceMinorUnits ?: 0L) > 0L }
        val subtotal = pricedDishes.sumOf { it.dish.priceMinorUnits ?: 0L }
        if (subtotal == 0L) {
            return BillBreakdown(0L, 0L, 0L, 0L, 0L, 0L, emptyList())
        }

        val servicePct = bill.servicePercent.coerceAtLeast(0.0) / 100.0
        val taxPct = bill.taxPercent.coerceAtLeast(0.0) / 100.0
        val tipPct = bill.tipPercent.coerceAtLeast(0.0) / 100.0

        val (serviceTotal, taxTotal, tipTotal) = when (bill.calculationOrder) {
            BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP -> {
                val svc = (subtotal * servicePct).roundToLong()
                val tax = ((subtotal + svc) * taxPct).roundToLong()
                val tip = ((subtotal + svc + tax) * tipPct).roundToLong()
                Triple(svc, tax, tip)
            }
            BillCalculationOrder.TAX_THEN_SERVICE_THEN_TIP -> {
                val tax = (subtotal * taxPct).roundToLong()
                val svc = ((subtotal + tax) * servicePct).roundToLong()
                val tip = ((subtotal + tax + svc) * tipPct).roundToLong()
                Triple(svc, tax, tip)
            }
            else -> {
                val svc = (subtotal * servicePct).roundToLong()
                val tax = (subtotal * taxPct).roundToLong()
                val tip = (subtotal * tipPct).roundToLong()
                Triple(svc, tax, tip)
            }
        }
        val grandTotal = subtotal + serviceTotal + taxTotal + tipTotal

        val rawSubtotals = linkedMapOf<Long, Double>()
        var unassigned = 0L
        pricedDishes.forEach { full ->
            val price = full.dish.priceMinorUnits ?: 0L
            val validAssignments = full.splitAssignments.filter { it.weight > 0.0 }
            val totalWeight = validAssignments.sumOf { it.weight }
            if (totalWeight <= 0.0) {
                unassigned += price
            } else {
                validAssignments.forEach { a ->
                    val share = price * (a.weight / totalWeight)
                    rawSubtotals[a.companionId] = (rawSubtotals[a.companionId] ?: 0.0) + share
                }
            }
        }

        val assignedSubtotal = subtotal - unassigned
        val companionIds = rawSubtotals.keys.toList()
        if (companionIds.isEmpty() || assignedSubtotal <= 0L) {
            return BillBreakdown(subtotal, serviceTotal, taxTotal, tipTotal, grandTotal, unassigned, emptyList())
        }

        val weights = companionIds.map { rawSubtotals[it] ?: 0.0 }
        val allocatedSubtotals = allocateProportionally(assignedSubtotal, weights)
        val assignedRatio = assignedSubtotal.toDouble() / subtotal.toDouble()
        val allocatedService = allocateProportionally((serviceTotal * assignedRatio).roundToLong(), weights)
        val allocatedTax = allocateProportionally((taxTotal * assignedRatio).roundToLong(), weights)
        val allocatedTip = allocateProportionally((tipTotal * assignedRatio).roundToLong(), weights)

        val participants = companionIds.indices.map { i ->
            val sub = allocatedSubtotals[i]
            val svc = allocatedService[i]
            val tax = allocatedTax[i]
            val tip = allocatedTip[i]
            ParticipantTotal(
                companionId = companionIds[i],
                subtotalMinor = sub,
                serviceMinor = svc,
                taxMinor = tax,
                tipMinor = tip,
                totalMinor = sub + svc + tax + tip
            )
        }

        return BillBreakdown(
            subtotalMinor = subtotal,
            serviceMinor = serviceTotal,
            taxMinor = taxTotal,
            tipMinor = tipTotal,
            grandTotalMinor = grandTotal,
            unassignedMinor = unassigned,
            participants = participants
        )
    }

    /** Largest-remainder allocation so integer minor units always sum exactly to [total]. */
    internal fun allocateProportionally(total: Long, weights: List<Double>): List<Long> {
        if (weights.isEmpty()) return emptyList()
        if (total == 0L) return List(weights.size) { 0L }
        val weightSum = weights.sum()
        if (weightSum <= 0.0) return List(weights.size) { 0L }
        val exact = weights.map { total * (it / weightSum) }
        val floors = exact.map { it.toLong() }.toMutableList()
        var remainder = total - floors.sum()
        val order = exact.indices.sortedByDescending { exact[it] - floors[it] }
        var idx = 0
        while (remainder > 0 && idx < order.size) {
            floors[order[idx]] += 1L
            remainder--
            idx++
        }
        return floors
    }
}
