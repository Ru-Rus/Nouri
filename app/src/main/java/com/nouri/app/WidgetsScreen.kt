package com.nouri.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private data class WidgetCatalogItem(
    val title: String,
    val subtitle: String,
    val sizeHint: String,
    val icon: ImageVector,
    val receiverClass: Class<*>
)

private val NouriWidgetCatalog = listOf(
    WidgetCatalogItem(
        title = "Quick Snap",
        subtitle = "One tap on your Home Screen opens Nouri's offline table camera immediately.",
        sizeHint = "Small (2×2) or Medium (4×2)",
        icon = Icons.Default.PhotoCamera,
        receiverClass = QuickSnapWidgetReceiver::class.java
    ),
    WidgetCatalogItem(
        title = "Table Window",
        subtitle = "Displays your latest table spread — or pin any Pantry Jar Collection below.",
        sizeHint = "Medium (4×2)",
        icon = Icons.Default.TableRestaurant,
        receiverClass = TableWindowWidgetReceiver::class.java
    ),
    WidgetCatalogItem(
        title = "Memory Lane",
        subtitle = "Surfaces past dish saves and prioritizes 1-year & 6-month anniversaries.",
        sizeHint = "Medium (4×2)",
        icon = Icons.Default.History,
        receiverClass = MemoryLaneWidgetReceiver::class.java
    ),
    WidgetCatalogItem(
        title = "Craving Shuffle",
        subtitle = "Deals a favorite food or drink right on your Home Screen with a live Shuffle button.",
        sizeHint = "Medium (4×2)",
        icon = Icons.Default.Casino,
        receiverClass = CravingShuffleWidgetReceiver::class.java
    ),
    WidgetCatalogItem(
        title = "Save Wall",
        subtitle = "A decorative cutout wall of your newest dish saves on warm paper canvas.",
        sizeHint = "Medium / Large (4×3)",
        icon = Icons.Default.GridView,
        receiverClass = SaveWallWidgetReceiver::class.java
    )
)

/**
 * Phase 9: Dedicated in-app Home Screen Widgets hub with one-tap Pin Widget (`requestPinAppWidget`)
 * and Pantry Jar selector for Table Window — 100% unlocked.
 */
@Composable
fun WidgetsScreen(
    vm: NouriViewModel,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val moments by vm.moments.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()

    var selectedJarId by remember { mutableStateOf(WidgetStore.selectedTableWindowJarId(context)) }
    val pinSupported = remember {
        runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }.getOrDefault(false)
    }

    LaunchedEffect(moments, collections, selectedJarId) {
        WidgetStore.syncAndRefreshAll(context, moments, collections)
    }

    fun requestPin(item: WidgetCatalogItem) {
        val mgr = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, item.receiverClass)
        val ok = runCatching {
            if (mgr.isRequestPinAppWidgetSupported) {
                mgr.requestPinAppWidget(provider, null, null)
            } else false
        }.getOrDefault(false)
        if (ok) {
            onShowMessage("Adding ${item.title} to your Home Screen…")
        } else {
            onShowMessage("Long-press your Home Screen → Widgets → Nouri → ${item.title}.")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Home Screen Widgets", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text(
            "All 5 widgets are 100% unlocked — pin them straight to your Android Home Screen with one tap.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Table Window Pantry Jar Picker
        if (collections.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Table Window source", fontWeight = FontWeight.Bold)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedJarId == null,
                            onClick = {
                                selectedJarId = null
                                WidgetStore.setTableWindowJarId(context, null)
                                scope.launch { WidgetStore.syncAndRefreshAll(context, moments, collections) }
                                onShowMessage("Table Window set to Latest Moment")
                            },
                            label = { Text("Latest Moment") }
                        )
                        collections.forEach { col ->
                            FilterChip(
                                selected = selectedJarId == col.collection.id,
                                onClick = {
                                    selectedJarId = col.collection.id
                                    WidgetStore.setTableWindowJarId(context, col.collection.id)
                                    scope.launch { WidgetStore.syncAndRefreshAll(context, moments, collections) }
                                    onShowMessage("Table Window set to ${col.collection.name}")
                                },
                                label = { Text("Jar · ${col.collection.name}") }
                            )
                        }
                    }
                }
            }
        }

        // All 5 Widget Cards
        NouriWidgetCatalog.forEach { item ->
            Card(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(item.sizeHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { requestPin(item) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (pinSupported) "Add to Home Screen" else "How to add widget")
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    WidgetStore.syncAndRefreshAll(context, moments, collections)
                    onShowMessage("Refreshed all 5 Home Screen widgets")
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Refresh widgets now")
        }
        Spacer(Modifier.height(24.dp))
    }
}
