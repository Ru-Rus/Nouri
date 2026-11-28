package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * PlateDiary 2.2 Prices Page & Printed Monthly Thermal Bill Receipt + Nouri Edge Split-Bill & Receipt Scan.
 * Preserves every original currency with zero forced conversion.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PricesScreen(
    vm: NouriViewModel,
    onShowMessage: (String) -> Unit = {}
) {
    val moments by vm.moments.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()

    var month by remember { mutableStateOf(YearMonth.now()) }
    val summary = remember(moments, month) { PriceAnalytics.buildMonthlyBill(moments, month) }

    var activeSplitMomentId by remember { mutableStateOf<Long?>(null) }
    var scanningReceiptMomentId by remember { mutableStateOf<Long?>(null) }

    val activeSplitMoment = activeSplitMomentId?.let { id -> moments.firstOrNull { it.moment.id == id } }
    val scanningMoment = scanningReceiptMomentId?.let { id -> moments.firstOrNull { it.moment.id == id } }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Month Switcher
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { month = month.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${summary.pricedSaveCount} priced saves · ${summary.tableCount} tables",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { month = month.plusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                }
            }
        }

        // Printed Thermal Monthly Bill Receipt Card (PlateDiary 2.2)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFCF5)),
                border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("MONTHLY BILL", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                        Text(month.toString(), fontFamily = FontFamily.Monospace, color = Color(0xFF64748B))
                    }
                    Text("- - - - - - - - - - - - - - - - - - -", fontFamily = FontFamily.Monospace, color = Color(0xFFCBD5E1), maxLines = 1)

                    if (summary.totalsByCurrency.isEmpty()) {
                        Text(
                            "No prices recorded in ${month.format(DateTimeFormatter.ofPattern("MMMM"))} yet. Add prices to saves or scan a receipt on any table.",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF475569)
                        )
                    } else {
                        Text("TOTAL BY CURRENCY", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                        summary.totalsByCurrency.forEach { (cur, total) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cur, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                Text(CurrencyFormat.formatMinor(total, cur), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                            }
                        }

                        if (summary.priciestDishes.isNotEmpty()) {
                            Text("- - - - - - - - - - - - - - - - - - -", fontFamily = FontFamily.Monospace, color = Color(0xFFCBD5E1), maxLines = 1)
                            Text("PRICIEST DISHES", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                            summary.priciestDishes.forEach { item ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        item.dish.name.ifBlank { "other" },
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        CurrencyFormat.formatMinor(item.priceMinorUnits, item.currencyCode),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (summary.worthItDishes.isNotEmpty()) {
                            Text("- - - - - - - - - - - - - - - - - - -", fontFamily = FontFamily.Monospace, color = Color(0xFFCBD5E1), maxLines = 1)
                            Text("THE ONES WORTH IT (4★+ VALUE)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = Color(0xFF0F766E))
                            summary.worthItDishes.forEach { item ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "${item.dish.name.ifBlank { "other" }} ${if (item.dish.rating > 0) "${item.dish.rating}★" else "♥"}",
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        CurrencyFormat.formatMinor(item.priceMinorUnits, item.currencyCode),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF0F766E),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (summary.topPlaces.isNotEmpty()) {
                            Text("- - - - - - - - - - - - - - - - - - -", fontFamily = FontFamily.Monospace, color = Color(0xFFCBD5E1), maxLines = 1)
                            Text("YOUR PLACES", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                            summary.topPlaces.forEach { p ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "${p.placeName} (${p.visitCount}×)",
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        CurrencyFormat.formatMinor(p.totalMinor, p.currencyCode),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    Text("THANK YOU · COME AGAIN", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                }
            }
        }

        // Quick Receipt Scan / Split Bill for Recent Tables
        if (moments.isNotEmpty()) {
            item {
                val latest = moments.first()
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Latest table: ${latest.place?.name ?: latest.moment.mealType}", fontWeight = FontWeight.SemiBold)
                            Text("Scan a paper receipt or split the bill dish by dish.", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { scanningReceiptMomentId = latest.moment.id }) {
                                Icon(Icons.Default.DocumentScanner, contentDescription = "Scan receipt")
                            }
                            FilledTonalButton(onClick = { activeSplitMomentId = latest.moment.id }) {
                                Text("Split")
                            }
                        }
                    }
                }
            }
        }

        // Monthly Priced Saves Ledger
        if (summary.ledger.isNotEmpty()) {
            item { Text("Every priced save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(summary.ledger, key = { it.dish.id }) { item ->
                val f = vm.mediaVault.resolve(item.dish.thumbnailPath ?: item.dish.cutoutPath)
                Card(onClick = { activeSplitMomentId = item.moment.moment.id }, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (f != null && f.exists()) {
                            AsyncImage(model = f, contentDescription = item.dish.name, modifier = Modifier.size(46.dp))
                        } else {
                            Icon(Icons.Default.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.dish.name.ifBlank { item.dish.category.lowercase() }, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${item.moment.place?.name ?: item.moment.moment.mealType} · ${item.moment.moment.date}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            CurrencyFormat.formatMinor(item.priceMinorUnits, item.currencyCode),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    activeSplitMoment?.let { m ->
        ModalBottomSheet(onDismissRequest = { activeSplitMomentId = null }) {
            SplitBillSheet(
                moment = m,
                allCompanions = companions,
                vm = vm,
                onOpenReceiptScanner = {
                    activeSplitMomentId = null
                    scanningReceiptMomentId = m.moment.id
                },
                onDone = { msg ->
                    activeSplitMomentId = null
                    onShowMessage(msg)
                }
            )
        }
    }

    scanningMoment?.let { m ->
        Dialog(
            onDismissRequest = { scanningReceiptMomentId = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            ReceiptScannerDialog(
                moment = m,
                vm = vm,
                onDismiss = { scanningReceiptMomentId = null },
                onApplied = { msg ->
                    scanningReceiptMomentId = null
                    activeSplitMomentId = m.moment.id
                    onShowMessage(msg)
                }
            )
        }
    }
}
