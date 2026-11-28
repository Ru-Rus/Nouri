package com.nouri.app

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Nouri Edge: Live Tabletop Split-Bill Sheet built directly into every Moment.
 * Tap companion chips on each dish (supports shared dishes), apply service/tax/tip
 * in regional order, persist to Room, and share an itemized "Who Owes What" slip.
 */
@Composable
fun SplitBillSheet(
    moment: MomentFull,
    allCompanions: List<CompanionEntity>,
    vm: NouriViewModel,
    onOpenReceiptScanner: () -> Unit,
    onDone: (String) -> Unit
) {
    val context = LocalContext.current
    val initialCurrency = moment.bill?.currencyCode?.takeIf { it.isNotBlank() }
        ?: moment.moment.currencyCode.takeIf { it.isNotBlank() }
        ?: moment.dishes.firstNotNullOfOrNull { it.dish.currencyCode }
        ?: "USD"

    var currency by remember(moment.moment.id) { mutableStateOf(initialCurrency) }
    var servicePct by remember(moment.moment.id) { mutableStateOf((moment.bill?.servicePercent ?: 0.0).let { if (it == 0.0) "" else it.toString() }) }
    var taxPct by remember(moment.moment.id) { mutableStateOf((moment.bill?.taxPercent ?: 0.0).let { if (it == 0.0) "" else it.toString() }) }
    var tipPct by remember(moment.moment.id) { mutableStateOf((moment.bill?.tipPercent ?: 0.0).let { if (it == 0.0) "" else it.toString() }) }
    var order by remember(moment.moment.id) { mutableStateOf(moment.bill?.calculationOrder ?: BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP) }

    // Active companions at this table (moment companions, or all companions if none attached yet)
    val tableCompanions = remember(moment.companions, allCompanions) {
        if (moment.companions.isNotEmpty()) moment.companions else allCompanions
    }

    // Dish -> set of companion IDs sharing that dish
    var assignmentsByDish by remember(moment.moment.id, moment.dishes) {
        mutableStateOf(
            moment.dishes.associate { dFull ->
                dFull.dish.id to dFull.splitAssignments.map { it.companionId }.toSet()
            }
        )
    }

    val liveBill = MomentBillEntity(
        momentId = moment.moment.id,
        currencyCode = currency.trim().uppercase().ifBlank { "USD" },
        servicePercent = servicePct.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: 0.0,
        taxPercent = taxPct.toDoubleOrNull()?.coerceIn(0.0, 40.0) ?: 0.0,
        tipPercent = tipPct.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: 0.0,
        calculationOrder = order
    )

    val liveDishes = remember(moment.dishes, assignmentsByDish) {
        moment.dishes.map { dFull ->
            val ids = assignmentsByDish[dFull.dish.id].orEmpty()
            dFull.copy(splitAssignments = ids.map { cid -> DishSplitAssignmentEntity(dFull.dish.id, cid, 1.0) })
        }
    }

    val breakdown = remember(liveDishes, liveBill) {
        SplitBillCalculator.calculate(liveDishes, liveBill)
    }
    val companionNames = remember(allCompanions, moment.companions) {
        (allCompanions + moment.companions).associate { it.id to it.name }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Live Tabletop Split-Bill", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${moment.place?.name ?: moment.moment.mealType} · ${moment.moment.date}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(onClick = onOpenReceiptScanner) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan receipt")
            }
        }

        // Service, Tax, Tip & Currency controls
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = currency,
                onValueChange = { currency = it.uppercase().take(4) },
                label = { Text("Curr") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = servicePct,
                onValueChange = { servicePct = it },
                label = { Text("Svc %") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = taxPct,
                onValueChange = { taxPct = it },
                label = { Text("Tax %") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = tipPct,
                onValueChange = { tipPct = it },
                label = { Text("Tip %") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
        }

        // Regional calculation order selector
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP to "Svc → Tax → Tip",
                BillCalculationOrder.TAX_THEN_SERVICE_THEN_TIP to "Tax → Svc → Tip",
                BillCalculationOrder.PARALLEL_ON_SUBTOTAL to "All on subtotal"
            ).forEach { (id, label) ->
                FilterChip(selected = order == id, onClick = { order = id }, label = { Text(label, style = MaterialTheme.typography.labelSmall) })
            }
        }

        // Assign dishes on the table to companions
        if (tableCompanions.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    "Add companions on the Board to assign dishes dish-by-dish. You can still scan a receipt and save the bill totals here.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        moment.dishes.forEach { dFull ->
            val d = dFull.dish
            val assignedIds = assignmentsByDish[d.id].orEmpty()
            val file = vm.mediaVault.resolve(d.thumbnailPath ?: d.cutoutPath)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (file != null && file.exists()) {
                            AsyncImage(model = file, contentDescription = d.name, modifier = Modifier.size(40.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(d.name.ifBlank { d.category.lowercase() }, fontWeight = FontWeight.SemiBold)
                            Text(
                                d.priceMinorUnits?.let { CurrencyFormat.formatMinor(it, d.currencyCode ?: currency) } ?: "No price set (edit save or scan receipt)",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (tableCompanions.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    val allIds = tableCompanions.map { it.id }.toSet()
                                    val next = if (assignedIds.size == allIds.size) emptySet() else allIds
                                    assignmentsByDish = assignmentsByDish + (d.id to next)
                                }
                            ) { Text(if (assignedIds.size == tableCompanions.size) "Clear" else "Split all") }
                        }
                    }
                    if (tableCompanions.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tableCompanions.forEach { person ->
                                val picked = person.id in assignedIds
                                FilterChip(
                                    selected = picked,
                                    onClick = {
                                        val next = if (picked) assignedIds - person.id else assignedIds + person.id
                                        assignmentsByDish = assignmentsByDish + (d.id to next)
                                    },
                                    label = { Text(person.name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live Thermal Receipt Breakdown Preview
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF5)),
            border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("WHO OWES WHAT", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (breakdown.participants.isEmpty()) {
                    Text("Tap names under dishes above to split.", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                } else {
                    breakdown.participants.forEach { p ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(companionNames[p.companionId] ?: "Guest", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                            Text(CurrencyFormat.formatMinor(p.totalMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (breakdown.unassignedMinor > 0L) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Unassigned", fontFamily = FontFamily.Monospace, color = Color(0xFFB91C1C))
                        Text(CurrencyFormat.formatMinor(breakdown.unassignedMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, color = Color(0xFFB91C1C))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0xFFE2DDD0))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text(CurrencyFormat.formatMinor(breakdown.subtotalMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                if (breakdown.serviceMinor > 0L) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Service (${liveBill.servicePercent}%)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Text(CurrencyFormat.formatMinor(breakdown.serviceMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (breakdown.taxMinor > 0L) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tax (${liveBill.taxPercent}%)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Text(CurrencyFormat.formatMinor(breakdown.taxMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (breakdown.tipMinor > 0L) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tip (${liveBill.tipPercent}%)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Text(CurrencyFormat.formatMinor(breakdown.tipMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("GRAND TOTAL", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                    Text(CurrencyFormat.formatMinor(breakdown.grandTotalMinor, liveBill.currencyCode), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                enabled = breakdown.grandTotalMinor > 0L,
                onClick = {
                    val slip = PriceAnalytics.formatSplitSlip(
                        title = moment.place?.name ?: moment.moment.mealType,
                        date = moment.moment.date,
                        currencyCode = liveBill.currencyCode,
                        breakdown = breakdown,
                        companionNames = companionNames
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, slip)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share split bill"))
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share slip")
            }
            Button(
                onClick = {
                    val flatAssignments = assignmentsByDish.flatMap { (dishId, cids) ->
                        cids.map { cid -> DishSplitAssignmentEntity(dishId, cid, 1.0) }
                    }
                    vm.saveSplitBill(liveBill, flatAssignments) {
                        onDone("Split bill saved")
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Save split") }
        }
        Spacer(Modifier.height(24.dp))
    }
}
