package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage

private val PantryWoodLight = Color(0xFFD6B588)
private val PantryWoodDark = Color(0xFFB38B59)
private val JarLidColors = listOf(
    0xFF1F4ED8.toInt(),
    0xFF0F766E.toInt(),
    0xFFD97706.toInt(),
    0xFFBE185D.toInt(),
    0xFF6D28D9.toInt(),
    0xFF334155.toInt()
)

private data class ResolvedJar(
    val collection: CollectionEntity,
    val items: List<DishListItem>
)

/**
 * PlateDiary 2.2 Collections in Pantry Jars + Smart Collections:
 * - Three glass jars to a wooden shelf; each jar grows taller & fuller with mini cutouts as saves grow
 * - Manual jars (curated albums) & Smart Collections (type a sentence like "5 stars with Ana under $15")
 * - Browsable by Dish Grid or by Table (up to 200 saves per page)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(
    vm: NouriViewModel,
    onOpenPlay: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()
    val rawCollections by vm.collections.collectAsStateWithLifecycle()

    val allDishes = remember(moments) { BoardAnalytics.buildDishList(moments) }
    val dishById = remember(allDishes) { allDishes.associateBy { it.dishFull.dish.id } }
    val knownCompanions = remember(companions) { companions.map { it.name } }
    val knownPlaces = remember(places) { places.flatMap { listOf(it.name, it.city) }.filter { it.isNotBlank() } }

    val resolvedJars = remember(rawCollections, moments, dishById, knownCompanions, knownPlaces) {
        rawCollections.map { cwt ->
            val col = cwt.collection
            val items = if (col.type == CollectionType.SMART) {
                val rule = SmartCollectionEngine.parsePrompt(
                    prompt = col.smartPrompt,
                    knownCompanions = knownCompanions,
                    knownPlacesAndCities = knownPlaces
                )
                SmartCollectionEngine.evaluate(rule, moments).take(200)
            } else {
                cwt.dishes.mapNotNull { dishById[it.id] }.take(200)
            }
            ResolvedJar(col, items)
        }
    }

    var openJarId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creatingJar by remember { mutableStateOf(false) }

    val activeJar = openJarId?.let { id -> resolvedJars.firstOrNull { it.collection.id == id } }

    if (activeJar != null) {
        JarDetailPage(
            jar = activeJar,
            allDishes = allDishes,
            mediaVault = vm.mediaVault,
            onBack = { openJarId = null },
            onToggleDishInManualJar = { dishId, inJar ->
                vm.toggleCollectionItem(activeJar.collection.id, dishId, add = !inJar)
            },
            onDeleteJar = {
                vm.deleteCollection(activeJar.collection) {
                    openJarId = null
                    onShowMessage("Deleted ${activeJar.collection.name}")
                }
            },
            onOpenPlay = onOpenPlay
        )
    } else {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Pantry Jars", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Three jars to a shelf — each jar grows taller as your saves pile in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = { creatingJar = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New jar")
                    }
                }
            }

            if (resolvedJars.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Start your pantry", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Make a manual jar for a trip or date nights — or type a sentence like \"ramen with Ana this year\" or \"5 stars under $15\" and watch it fill itself offline.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = { creatingJar = true }) { Text("Create first jar") }
                        }
                    }
                }
            } else {
                // 3 glass jars per wooden pantry shelf!
                val shelves = resolvedJars.chunked(3)
                items(shelves.size) { shelfIdx ->
                    val rowJars = shelves[shelfIdx]
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            rowJars.forEach { jar ->
                                PantryJarCard(
                                    jar = jar,
                                    mediaVault = vm.mediaVault,
                                    modifier = Modifier.weight(1f),
                                    onClick = { openJarId = jar.collection.id }
                                )
                            }
                            repeat(3 - rowJars.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        // Wooden shelf plank
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Brush.verticalGradient(listOf(PantryWoodLight, PantryWoodDark)))
                        )
                    }
                }
            }
        }
    }

    if (creatingJar) {
        ModalBottomSheet(onDismissRequest = { creatingJar = false }) {
            CreateJarSheet(
                moments = moments,
                knownCompanions = knownCompanions,
                knownPlaces = knownPlaces,
                onSave = { entity ->
                    vm.saveCollection(entity) {
                        creatingJar = false
                        onShowMessage("Added ${entity.name} to your pantry")
                    }
                }
            )
        }
    }
}

@Composable
private fun PantryJarCard(
    jar: ResolvedJar,
    mediaVault: MediaVault,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val count = jar.items.size
    // Jar grows physically taller from 104dp up to 164dp as saves accumulate!
    val bodyHeight = (104 + (count.coerceAtMost(20) * 3)).dp
    val lidColor = Color(jar.collection.jarColor)
    val isSmart = jar.collection.type == CollectionType.SMART

    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Metal jar lid
        Box(
            Modifier
                .fillMaxWidth(0.68f)
                .height(14.dp)
                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                .background(lidColor)
        )
        // Glass jar body filled with mini dish cutouts
        Surface(
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            color = Color(0xF0FFFFFF),
            border = BorderStroke(1.5.dp, lidColor.copy(alpha = 0.4f)),
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(bodyHeight)
        ) {
            Box(Modifier.fillMaxSize().padding(6.dp)) {
                // Mini cutout fill at bottom of jar
                val samples = jar.items.take(6)
                if (samples.isNotEmpty()) {
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        samples.take(3).forEach { item ->
                            val f = mediaVault.resolve(item.dishFull.dish.thumbnailPath ?: item.dishFull.dish.cutoutPath)
                            if (f != null && f.exists()) {
                                AsyncImage(model = f, contentDescription = null, modifier = Modifier.size(30.dp))
                            } else {
                                Box(Modifier.size(16.dp).clip(CircleShape).background(lidColor.copy(alpha = 0.25f)))
                            }
                        }
                    }
                }
                // Jar paper label
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFFFFCF5),
                    border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.92f)
                ) {
                    Column(
                        Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            jar.collection.name,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            "${count}${if (isSmart) " · Auto" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = lidColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JarDetailPage(
    jar: ResolvedJar,
    allDishes: List<DishListItem>,
    mediaVault: MediaVault,
    onBack: () -> Unit,
    onToggleDishInManualJar: (Long, Boolean) -> Unit,
    onDeleteJar: () -> Unit,
    onOpenPlay: () -> Unit
) {
    var browseByTable by rememberSaveable { mutableStateOf(false) }
    var editingMembership by remember { mutableStateOf(false) }
    val inJarIds = remember(jar.items) { jar.items.map { it.dishFull.dish.id }.toSet() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Column {
                    Text(jar.collection.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val subtitle = if (jar.collection.type == CollectionType.SMART) {
                        "Smart · \"${jar.collection.smartPrompt}\" (${jar.items.size})"
                    } else "${jar.items.size} saves"
                    Text(subtitle, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row {
                IconButton(onClick = onOpenPlay) { Icon(Icons.Default.SportsEsports, contentDescription = "Play with jar") }
                IconButton(onClick = onDeleteJar) { Icon(Icons.Default.Delete, contentDescription = "Delete jar") }
            }
        }

        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = !browseByTable, onClick = { browseByTable = false }, label = { Text("By save") })
            FilterChip(selected = browseByTable, onClick = { browseByTable = true }, label = { Text("By table") })
            if (jar.collection.type == CollectionType.MANUAL) {
                FilterChip(selected = editingMembership, onClick = { editingMembership = !editingMembership }, label = { Text(if (editingMembership) "Done picking" else "+ Add saves") })
            }
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (editingMembership && jar.collection.type == CollectionType.MANUAL) {
                items(allDishes.take(200), key = { "pick_${it.dishFull.dish.id}" }) { item ->
                    val d = item.dishFull.dish
                    val included = d.id in inJarIds
                    Card(onClick = { onToggleDishInManualJar(d.id, included) }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = included, onCheckedChange = { onToggleDishInManualJar(d.id, included) })
                            Column(Modifier.weight(1f)) {
                                Text(d.name.ifBlank { d.category.lowercase() }, fontWeight = FontWeight.SemiBold)
                                Text("${item.moment.place?.name ?: item.moment.moment.mealType} · ${item.moment.moment.date}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            } else if (jar.items.isEmpty()) {
                item {
                    Text(
                        if (jar.collection.type == CollectionType.SMART) "No saves match \"${jar.collection.smartPrompt}\" yet — new matching saves will join automatically."
                        else "This jar is empty. Tap \"+ Add saves\" to fill it.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (browseByTable) {
                val byMoment = jar.items.groupBy { it.moment.moment.id }.values.toList()
                items(byMoment, key = { it.first().moment.moment.id }) { group ->
                    val m = group.first().moment
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${m.place?.name ?: m.moment.mealType} · ${m.moment.date}", fontWeight = FontWeight.Bold)
                            Text(group.joinToString(" · ") { it.dishFull.dish.name.ifBlank { "other" } }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else {
                items(jar.items, key = { it.dishFull.dish.id }) { item ->
                    val d = item.dishFull.dish
                    val f = mediaVault.resolve(d.thumbnailPath ?: d.cutoutPath)
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (f != null && f.exists()) AsyncImage(model = f, contentDescription = d.name, modifier = Modifier.size(48.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.name.ifBlank { d.category.lowercase() }, fontWeight = FontWeight.SemiBold)
                                Text("${item.moment.place?.name ?: item.moment.moment.mealType} · ${item.moment.moment.date}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (d.rating > 0) Text("${d.rating}★", color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateJarSheet(
    moments: List<MomentFull>,
    knownCompanions: List<String>,
    knownPlaces: List<String>,
    onSave: (CollectionEntity) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val consentStore = remember { AiConsentStore(context.getSharedPreferences("diary_prefs", android.content.Context.MODE_PRIVATE)) }
    var name by remember { mutableStateOf("") }
    var isSmart by remember { mutableStateOf(true) }
    var smartPrompt by remember { mutableStateOf("") }
    var useAiFallback by remember { mutableStateOf(false) }
    var showFallbackConsent by remember { mutableStateOf(false) }
    var lidColor by remember { mutableIntStateOf(JarLidColors.first()) }

    val baseRule = remember(smartPrompt, isSmart) {
        if (!isSmart || smartPrompt.isBlank()) SmartCollectionRule()
        else SmartCollectionEngine.parsePrompt(smartPrompt, knownCompanions = knownCompanions, knownPlacesAndCities = knownPlaces)
    }
    val effectiveRule = remember(baseRule, useAiFallback, moments) {
        if (!useAiFallback) baseRule
        else {
            val tags = moments.flatMap { m -> m.dishes.flatMap { d -> d.tags.map { it.name } } }.distinct()
            val cuisines = moments.flatMap { m -> m.dishes.map { it.dish.cuisine } }.filter { it.isNotBlank() }.distinct()
            AiKitchenEngine.refineSmartRuleOnDevice(baseRule, tags, cuisines)
        }
    }
    val previewCount = remember(effectiveRule, moments, isSmart, smartPrompt) {
        if (!isSmart || smartPrompt.isBlank()) 0
        else SmartCollectionEngine.evaluate(effectiveRule, moments).size
    }

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New Pantry Jar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = isSmart, onClick = { isSmart = true }, label = { Text("Smart sentence") })
            FilterChip(selected = !isSmart, onClick = { isSmart = false }, label = { Text("Manual album") })
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Jar name (e.g. Date nights, Ramen)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (isSmart) {
            OutlinedTextField(
                value = smartPrompt,
                onValueChange = { smartPrompt = it; useAiFallback = false },
                label = { Text("Type a sentence (parsed offline)") },
                placeholder = { Text("e.g. 5 stars with Ana under \$15") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Matches $previewCount saves right now · supports stars, companions, places, months, \"under \$15\", \"high protein\", \"home cooked\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (baseRule.keywords.isNotEmpty() && !useAiFallback) {
                OutlinedButton(
                    onClick = {
                        if (consentStore.hasConsent(AiFeature.SMART_COLLECTION)) useAiFallback = true
                        else showFallbackConsent = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Interpret leftover words with AI Kitchen (${baseRule.keywords.joinToString(", ")})")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JarLidColors.forEach { c ->
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(if (lidColor == c) 3.dp else 1.dp, Color.White, CircleShape)
                        .clickable { lidColor = c }
                )
            }
        }
        Button(
            enabled = name.isNotBlank() && (!isSmart || smartPrompt.isNotBlank()),
            onClick = {
                val refinedPrompt = if (useAiFallback) {
                    buildList {
                        add(smartPrompt.trim())
                        if (effectiveRule.minRating != null && baseRule.minRating == null) add("${effectiveRule.minRating} stars")
                        if (effectiveRule.favoritesOnly && !baseRule.favoritesOnly) add("favorite")
                        if (effectiveRule.homeCookedFilter == true && baseRule.homeCookedFilter == null) add("home cooked")
                        if (effectiveRule.category == DishCategory.DRINK && baseRule.category == null) add("drinks")
                    }.joinToString(" ")
                } else smartPrompt.trim()
                onSave(
                    CollectionEntity(
                        name = name.trim(),
                        type = if (isSmart) CollectionType.SMART else CollectionType.MANUAL,
                        smartPrompt = if (isSmart) refinedPrompt else "",
                        autoJoin = isSmart,
                        jarColor = lidColor
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Put jar on shelf") }
        Spacer(Modifier.height(24.dp))
    }

    if (showFallbackConsent) {
        AiConsentDialog(
            feature = AiFeature.SMART_COLLECTION,
            backendMode = consentStore.backendMode(),
            onDismiss = { showFallbackConsent = false },
            onAccept = {
                consentStore.setConsent(AiFeature.SMART_COLLECTION, true)
                showFallbackConsent = false
                useAiFallback = true
            }
        )
    }
}
