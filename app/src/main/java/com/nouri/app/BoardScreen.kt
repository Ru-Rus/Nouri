package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val BoardCobalt: Color @Composable get() = MaterialTheme.colorScheme.primary
private val TabletopWarm: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
private val BoardViewLabels = listOf("Moment", "Month", "List", "Places", "Companions")

/**
 * PlateDiary's 5-View Swipeable Board:
 * 0 = Moment (spatial tabletop), 1 = Month (visual food calendar),
 * 2 = List (every dish + Nx repeat counter & Manage saves by month),
 * 3 = Places (usual, menu, every visit, Unplaced inbox),
 * 4 = Companions (round table + per-person page + Nouri Edge Taste Match).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    vm: NouriViewModel,
    initialPage: Int = 0,
    trackCalories: Boolean = false,
    onSnapTable: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val allMoments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val wishlistPlaces by vm.wishlistPlaces.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()
    val dishNames by vm.dishNames.collectAsStateWithLifecycle()

    var sourceFilter by rememberSaveable { mutableStateOf(DiarySourceFilter.ALL) }
    val filteredMoments = remember(allMoments, sourceFilter) {
        BoardAnalytics.filterMoments(allMoments, sourceFilter)
    }

    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, 4), pageCount = { 5 })
    val scope = rememberCoroutineScope()
    LaunchedEffect(initialPage) {
        val target = initialPage.coerceIn(0, 4)
        if (pagerState.currentPage != target) pagerState.scrollToPage(target)
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val consentStore = remember { AiConsentStore(context.getSharedPreferences("diary_prefs", android.content.Context.MODE_PRIVATE)) }
    var pendingAiConsent by remember { mutableStateOf<Pair<AiFeature, () -> Unit>?>(null) }

    fun requireAiConsent(feature: AiFeature, action: () -> Unit) {
        if (consentStore.hasConsent(feature)) action()
        else pendingAiConsent = feature to action
    }

    fun runReadTable(moment: MomentFull, targetDishId: Long? = null, fixHint: String? = null) {
        requireAiConsent(AiFeature.READ_TABLE) {
            scope.launch {
                val results = if (consentStore.backendMode() == AiBackendMode.BYOK_API) {
                    val provider = consentStore.byokProvider()
                    val key = SecureKeyVault.loadApiKey(context, provider)
                    if (!key.isNullOrBlank()) {
                        val payload = AiKitchenEngine.buildMinimalReadPayload(
                            moment = moment,
                            allMoments = allMoments,
                            mediaVault = vm.mediaVault,
                            trackCalories = trackCalories,
                            targetDishIds = targetDishId?.let { listOf(it) },
                            userFixHint = fixHint
                        )
                        ByokAiClient.callTextOrCutouts(
                            provider = provider,
                            apiKey = key,
                            prompt = AiKitchenEngine.buildReadTablePrompt(payload),
                            cutoutBase64Images = payload.cutoutBase64ByDishId.values.toList()
                        ).fold(
                            onSuccess = { raw ->
                                runCatching {
                                    AiKitchenEngine.parseReadTableJson(raw, payload.dishIds, trackCalories, provider.label)
                                }.getOrDefault(emptyList())
                                    .ifEmpty { AiKitchenEngine.readTableOnDevice(moment, allMoments, trackCalories, targetDishId, fixHint) }
                            },
                            onFailure = { AiKitchenEngine.readTableOnDevice(moment, allMoments, trackCalories, targetDishId, fixHint) }
                        )
                    } else AiKitchenEngine.readTableOnDevice(moment, allMoments, trackCalories, targetDishId, fixHint)
                } else {
                    AiKitchenEngine.readTableOnDevice(moment, allMoments, trackCalories, targetDishId, fixHint)
                }
                vm.applyReadTableResults(moment, results, trackCalories)
            }
        }
    }

    fun runHereAgain(summary: PlaceDirectorySummary) {
        requireAiConsent(AiFeature.HERE_AGAIN) {
            scope.launch {
                val localLine = AiKitchenEngine.distillHereAgainOnDevice(summary.place, summary.moments)
                val finalLine = if (consentStore.backendMode() == AiBackendMode.BYOK_API) {
                    val provider = consentStore.byokProvider()
                    val key = SecureKeyVault.loadApiKey(context, provider)
                    if (!key.isNullOrBlank()) {
                        ByokAiClient.callTextOrCutouts(
                            provider,
                            key,
                            AiKitchenEngine.buildHereAgainPrompt(summary.place, summary.moments)
                        ).getOrDefault(localLine).take(140)
                    } else localLine
                } else localLine
                vm.updatePlaceHereAgainSummary(summary.place.id, finalLine)
            }
        }
    }

    var selectedDishPair by remember { mutableStateOf<Pair<DishSaveFull, MomentFull>?>(null) }
    var editingPlaceForMoment by remember { mutableStateOf<MomentFull?>(null) }
    var editingCompanionsForMoment by remember { mutableStateOf<MomentFull?>(null) }
    var splitBillMomentId by remember { mutableStateOf<Long?>(null) }
    var scanReceiptMomentId by remember { mutableStateOf<Long?>(null) }
    var openPlaceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var openCompanionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showUnplacedInbox by rememberSaveable { mutableStateOf(false) }
    var showAddCompanionDialog by remember { mutableStateOf(false) }
    var showAddPlaceDialog by remember { mutableStateOf(false) }
    var selectedCalendarDate by remember { mutableStateOf<LocalDate?>(null) }

    val placesDirectory = remember(places, filteredMoments) {
        BoardAnalytics.buildPlacesDirectory(places, filteredMoments)
    }
    val companionsDirectory = remember(companions, filteredMoments, wishlistPlaces) {
        BoardAnalytics.buildCompanionsDirectory(companions, filteredMoments, wishlistPlaces)
    }
    val unplacedMoments = remember(filteredMoments) {
        filteredMoments.filter { it.moment.placeId == null && !it.moment.isHomeCooked }
    }

    // Drill-down sub-pages (Place Detail, Companion Detail, Unplaced Moments Inbox)
    val activePlaceSummary = openPlaceId?.let { id -> placesDirectory.firstOrNull { it.place.id == id } }
    val activeCompanionSummary = openCompanionId?.let { id -> companionsDirectory.firstOrNull { it.companion.id == id } }

    when {
        activePlaceSummary != null -> {
            PlaceDetailPage(
                summary = activePlaceSummary,
                mediaVault = vm.mediaVault,
                onBack = { openPlaceId = null },
                onTapDish = { dish, moment -> selectedDishPair = dish to moment },
                onDistillHereAgain = { runHereAgain(activePlaceSummary) }
            )
        }
        activeCompanionSummary != null -> {
            CompanionDetailPage(
                summary = activeCompanionSummary,
                mediaVault = vm.mediaVault,
                onBack = { openCompanionId = null },
                onTapDish = { dish, moment -> selectedDishPair = dish to moment }
            )
        }
        showUnplacedInbox -> {
            UnplacedMomentsInboxPage(
                moments = unplacedMoments,
                mediaVault = vm.mediaVault,
                onBack = { showUnplacedInbox = false },
                onAssignPlace = { editingPlaceForMoment = it }
            )
        }
        else -> {
            Column(Modifier.fillMaxSize()) {
                // Source filter strip (Nouri Edge: All / Eating out / Home-cooked) + Search shortcut
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DiarySourceFilter.entries.forEach { f ->
                            FilterChip(
                                selected = sourceFilter == f,
                                onClick = { sourceFilter = f },
                                label = { Text(f.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "Search diary", tint = BoardCobalt)
                    }
                }

                // 5-View Swipable Board Switcher
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BoardViewLabels.forEachIndexed { index, title ->
                        val active = pagerState.currentPage == index
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) BoardCobalt else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.clickable { scope.launch { pagerState.animateScrollToPage(index) } }
                        ) {
                            Text(
                                text = title,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // 5-Page HorizontalPager
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { page ->
                    when (page) {
                        0 -> MomentFeedPage(
                            moments = filteredMoments,
                            allMoments = allMoments,
                            mediaVault = vm.mediaVault,
                            highlightDate = selectedCalendarDate,
                            onClearDateFilter = { selectedCalendarDate = null },
                            onSnapTable = onSnapTable,
                            onTapDish = { dish, moment -> selectedDishPair = dish to moment },
                            onAssignPlace = { editingPlaceForMoment = it },
                            onEditCompanions = { editingCompanionsForMoment = it },
                            onOpenPlace = { openPlaceId = it },
                            onOpenSplitBill = { splitBillMomentId = it.moment.id },
                            onScanReceipt = { scanReceiptMomentId = it.moment.id },
                            onReadTable = { runReadTable(it) }
                        )
                        1 -> MonthCalendarPage(
                            moments = filteredMoments,
                            mediaVault = vm.mediaVault,
                            onSelectDay = { date ->
                                selectedCalendarDate = date
                                scope.launch { pagerState.animateScrollToPage(0) }
                            }
                        )
                        2 -> DishListPage(
                            moments = filteredMoments,
                            mediaVault = vm.mediaVault,
                            onTapDish = { dish, moment -> selectedDishPair = dish to moment }
                        )
                        3 -> PlacesDirectoryPage(
                            places = placesDirectory,
                            wishlistCount = wishlistPlaces.size,
                            unplacedCount = unplacedMoments.size,
                            mediaVault = vm.mediaVault,
                            onOpenPlace = { openPlaceId = it },
                            onOpenUnplaced = { showUnplacedInbox = true },
                            onAddPlace = { showAddPlaceDialog = true }
                        )
                        else -> CompanionsDirectoryPage(
                            companions = companionsDirectory,
                            onOpenCompanion = { openCompanionId = it },
                            onAddCompanion = { showAddCompanionDialog = true }
                        )
                    }
                }
            }
        }
    }

    pendingAiConsent?.let { (feature, action) ->
        AiConsentDialog(
            feature = feature,
            backendMode = consentStore.backendMode(),
            onDismiss = { pendingAiConsent = null },
            onAccept = {
                consentStore.setConsent(feature, true)
                pendingAiConsent = null
                action()
            }
        )
    }

    // Dish Save Detail Editor Sheet
    selectedDishPair?.let { (dishFull, moment) ->
        ModalBottomSheet(onDismissRequest = { selectedDishPair = null }) {
            DishSaveDetailSheet(
                dishFull = dishFull,
                moment = moment,
                mediaVault = vm.mediaVault,
                pastNames = dishNames,
                trackCalories = trackCalories,
                onSave = { updatedDish, rawTags ->
                    vm.updateDishSave(updatedDish, rawTags) { selectedDishPair = null }
                },
                onDelete = {
                    vm.deleteDishSave(dishFull.dish) { selectedDishPair = null }
                },
                onFixRead = { hint ->
                    runReadTable(moment, targetDishId = dishFull.dish.id, fixHint = hint)
                    selectedDishPair = null
                }
            )
        }
    }

    // Place Picker Sheet for any Moment
    editingPlaceForMoment?.let { moment ->
        ModalBottomSheet(onDismissRequest = { editingPlaceForMoment = null }) {
            var newName by remember { mutableStateOf("") }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Assign a place", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New restaurant, café, or stall") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (newName.isNotBlank()) {
                    Button(
                        onClick = {
                            vm.assignPlaceToMoment(moment.moment, null, newName.trim()) {
                                editingPlaceForMoment = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create & assign \"${newName.trim()}\"") }
                }
                places.forEach { place ->
                    OutlinedButton(
                        onClick = {
                            vm.assignPlaceToMoment(moment.moment, place.id) {
                                editingPlaceForMoment = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val suffix = if (place.status == PlaceStatus.WANT_TO_TRY) " · Wishlist" else if (place.city.isNotBlank()) " · ${place.city}" else ""
                        Text("${place.name}$suffix")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Companion Picker Sheet for a Moment
    editingCompanionsForMoment?.let { moment ->
        ModalBottomSheet(onDismissRequest = { editingCompanionsForMoment = null }) {
            var selectedIds by remember(moment.moment.id) {
                mutableStateOf(moment.companions.map { it.id }.toSet())
            }
            var quickNewName by remember { mutableStateOf("") }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Who was across the table?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = quickNewName,
                        onValueChange = { quickNewName = it },
                        label = { Text("Add someone new") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = quickNewName.isNotBlank(),
                        onClick = {
                            val name = quickNewName.trim()
                            val palette = listOf(0xFF1F4ED8, 0xFF0F766E, 0xFFD97706, 0xFFBE185D, 0xFF6D28D9)
                            val color = palette[(companions.size) % palette.size].toInt()
                            vm.saveCompanion(CompanionEntity(name = name, initials = BoardAnalytics.initialsFor(name), avatarColor = color)) { newId ->
                                selectedIds = selectedIds + newId
                            }
                            quickNewName = ""
                        }
                    ) { Text("Add") }
                }
                companions.forEach { person ->
                    val checked = person.id in selectedIds
                    FilterChip(
                        selected = checked,
                        onClick = { selectedIds = if (checked) selectedIds - person.id else selectedIds + person.id },
                        label = { Text("${person.initials} · ${person.name}") }
                    )
                }
                Button(
                    onClick = {
                        vm.updateMoment(moment.moment, selectedIds.toList()) {
                            editingCompanionsForMoment = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save companions (${selectedIds.size})") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAddCompanionDialog) {
        var name by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCompanionDialog = false },
            title = { Text("Add a companion") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Note (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val palette = listOf(0xFF1F4ED8, 0xFF0F766E, 0xFFD97706, 0xFFBE185D, 0xFF6D28D9)
                        val color = palette[companions.size % palette.size].toInt()
                        vm.saveCompanion(
                            CompanionEntity(
                                name = name.trim(),
                                initials = BoardAnalytics.initialsFor(name),
                                avatarColor = color,
                                notes = notes.trim()
                            )
                        ) { showAddCompanionDialog = false }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCompanionDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddPlaceDialog) {
        var name by remember { mutableStateOf("") }
        var city by remember { mutableStateOf("") }
        var isWishlist by remember { mutableStateOf(false) }
        var mustOrder by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPlaceDialog = false },
            title = { Text("Add a place") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Restaurant, café, or stall") }, singleLine = true)
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City (optional)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = isWishlist, onCheckedChange = { isWishlist = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Save as Want-to-Try wishlist spot")
                    }
                    if (isWishlist) {
                        OutlinedTextField(value = mustOrder, onValueChange = { mustOrder = it }, label = { Text("Must-order dish (optional)") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        vm.savePlace(
                            PlaceEntity(
                                name = name.trim(),
                                city = city.trim(),
                                status = if (isWishlist) PlaceStatus.WANT_TO_TRY else PlaceStatus.VISITED,
                                mustOrderDish = mustOrder.trim()
                            )
                        ) { showAddPlaceDialog = false }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddPlaceDialog = false }) { Text("Cancel") } }
        )
    }

    splitBillMomentId?.let { id ->
        val m = allMoments.firstOrNull { it.moment.id == id }
        if (m != null) {
            ModalBottomSheet(onDismissRequest = { splitBillMomentId = null }) {
                SplitBillSheet(
                    moment = m,
                    allCompanions = companions,
                    vm = vm,
                    onOpenReceiptScanner = {
                        splitBillMomentId = null
                        scanReceiptMomentId = m.moment.id
                    },
                    onDone = { splitBillMomentId = null }
                )
            }
        }
    }

    scanReceiptMomentId?.let { id ->
        val m = allMoments.firstOrNull { it.moment.id == id }
        if (m != null) {
            Dialog(
                onDismissRequest = { scanReceiptMomentId = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                ReceiptScannerDialog(
                    moment = m,
                    vm = vm,
                    onDismiss = { scanReceiptMomentId = null },
                    onApplied = {
                        scanReceiptMomentId = null
                        splitBillMomentId = m.moment.id
                    }
                )
            }
        }
    }
}

@Composable
private fun MomentFeedPage(
    moments: List<MomentFull>,
    allMoments: List<MomentFull>,
    mediaVault: MediaVault,
    highlightDate: LocalDate?,
    onClearDateFilter: () -> Unit,
    onSnapTable: () -> Unit,
    onTapDish: (DishSaveFull, MomentFull) -> Unit,
    onAssignPlace: (MomentFull) -> Unit,
    onEditCompanions: (MomentFull) -> Unit,
    onOpenPlace: (Long) -> Unit,
    onOpenSplitBill: (MomentFull) -> Unit,
    onScanReceipt: (MomentFull) -> Unit,
    onReadTable: (MomentFull) -> Unit
) {
    val displayed = remember(moments, highlightDate) {
        if (highlightDate == null) moments else moments.filter { it.moment.date == highlightDate.toString() }
    }

    if (displayed.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = BoardCobalt, modifier = Modifier.size(52.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                if (highlightDate != null) "No tables saved on $highlightDate" else "Snap the table. Keep the whole night.",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "One photo cuts every dish and drink into a die-cut save — names, stars, and notes can wait forever.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            if (highlightDate != null) {
                OutlinedButton(onClick = onClearDateFilter) { Text("Show all moments") }
                Spacer(Modifier.height(8.dp))
            }
            Button(onClick = onSnapTable, colors = ButtonDefaults.buttonColors(containerColor = BoardCobalt)) {
                Text("Snap your first table")
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (highlightDate != null) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Showing $highlightDate", fontWeight = FontWeight.SemiBold, color = BoardCobalt)
                    TextButton(onClick = onClearDateFilter) { Text("Show all") }
                }
            }
        }
        items(displayed, key = { it.moment.id }) { moment ->
            val priorAtPlace = remember(moment.moment.id, allMoments) {
                val pid = moment.moment.placeId ?: return@remember emptyList()
                allMoments.filter { it.moment.placeId == pid && it.moment.capturedAt < moment.moment.capturedAt }
            }
            val memory = remember(priorAtPlace) { MomentGrouping.buildReturnVisitMemory(priorAtPlace) }
            MomentTableCard(
                moment = moment,
                memory = memory,
                mediaVault = mediaVault,
                onTapDish = { onTapDish(it, moment) },
                onAssignPlace = { onAssignPlace(moment) },
                onEditCompanions = { onEditCompanions(moment) },
                onOpenPlace = onOpenPlace,
                onOpenSplitBill = { onOpenSplitBill(moment) },
                onScanReceipt = { onScanReceipt(moment) },
                onReadTable = { onReadTable(moment) }
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun MomentTableCard(
    moment: MomentFull,
    memory: MomentGrouping.ReturnVisitMemory?,
    mediaVault: MediaVault,
    onTapDish: (DishSaveFull) -> Unit,
    onAssignPlace: () -> Unit,
    onEditCompanions: () -> Unit,
    onOpenPlace: (Long) -> Unit,
    onOpenSplitBill: () -> Unit,
    onScanReceipt: () -> Unit,
    onReadTable: () -> Unit
) {
    val timeText = remember(moment.moment.capturedAt) {
        runCatching {
            Instant.ofEpochMilli(moment.moment.capturedAt)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE · h:mm a"))
        }.getOrDefault(moment.moment.date)
    }
    val foodCount = moment.dishes.count { it.dish.category == DishCategory.FOOD }
    val drinkCount = moment.dishes.count { it.dish.category == DishCategory.DRINK }
    val otherCount = moment.dishes.count { it.dish.category == DishCategory.OTHER }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header: Time + Stamp/Place + Companion Avatar Stack
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(timeText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val place = moment.place
                    if (place != null) {
                        Text(
                            text = "${moment.moment.mealType} at ${place.name}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { onOpenPlace(place.id) }
                        )
                    } else if (moment.moment.isHomeCooked) {
                        Text("${moment.moment.mealType} · Home kitchen", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(moment.moment.title.ifBlank { moment.moment.mealType }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            AssistChip(onClick = onAssignPlace, label = { Text("Add a place", style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    moment.stamp?.let { stamp ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(stamp.inkColor).copy(alpha = 0.14f)
                        ) {
                            Text(
                                "Stamp · ${stamp.name}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(stamp.inkColor),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Companions avatar chips
                Row(
                    modifier = Modifier.clickable(onClick = onEditCompanions),
                    horizontalArrangement = Arrangement.spacedBy((-6).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (moment.companions.isEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PersonAdd, contentDescription = "Add companions", modifier = Modifier.size(16.dp))
                            }
                        }
                    } else {
                        moment.companions.take(4).forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(c.avatarColor))
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(c.initials, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (moment.companions.isNotEmpty()) {
                Text(
                    "with ${moment.companions.joinToString(", ") { it.name }}",
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Spatial Tabletop Layout of Die-Cut Saves
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(TabletopWarm)
            ) {
                val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val count = moment.dishes.size.coerceAtLeast(1)

                moment.dishes.forEachIndexed { idx, dishFull ->
                    val d = dishFull.dish
                    val normX = if (d.tableX == 0.5f && count > 1) {
                        ((idx + 0.5f) / count).coerceIn(0.16f, 0.84f)
                    } else d.tableX.coerceIn(0.16f, 0.84f)
                    val normY = if (d.tableY == 0.5f && count > 1) {
                        if (idx % 2 == 0) 0.42f else 0.58f
                    } else d.tableY.coerceIn(0.24f, 0.76f)

                    val stickerDp = (92f * d.tableScale.coerceIn(0.75f, 1.25f)).dp
                    val file = mediaVault.resolve(d.thumbnailPath ?: d.cutoutPath)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (normX * widthPx - (stickerDp.toPx() / 2f)).roundToInt(),
                                    (normY * heightPx - (stickerDp.toPx() / 2f)).roundToInt()
                                )
                            }
                            .width(stickerDp + 12.dp)
                            .graphicsLayer { rotationZ = d.tableRotation }
                            .clickable { onTapDish(dishFull) }
                    ) {
                        if (file != null && file.exists()) {
                            AsyncImage(
                                model = file,
                                contentDescription = d.name.ifBlank { "Saved dish" },
                                modifier = Modifier.size(stickerDp)
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = BoardCobalt.copy(alpha = 0.12f),
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Restaurant, contentDescription = null, tint = BoardCobalt)
                                }
                            }
                        }
                        if (d.name.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.92f),
                                shadowElevation = 1.dp
                            ) {
                                Text(
                                    d.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF0F172A),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Dish chips + food/drink summary
            val summaryParts = buildList {
                if (foodCount > 0) add("$foodCount food")
                if (drinkCount > 0) add("$drinkCount drink")
                if (otherCount > 0) add("$otherCount other")
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    summaryParts.joinToString(" · ").ifEmpty { "${moment.dishes.size} saves" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = onReadTable,
                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("Read", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = onScanReceipt,
                        leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("Receipt", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = onOpenSplitBill,
                        leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("Split", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (moment.moment.note.isNotBlank()) {
                Text(
                    "\"${moment.moment.note}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic
                )
            }

            // "Last time here" memory banner
            memory?.let { mem ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BoardCobalt.copy(alpha = 0.07f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Last time here · Visit #${mem.visitNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = BoardCobalt
                        )
                        val line = mem.usualDish?.let { "Back for the $it, again." } ?: "Previously visited on ${mem.lastVisitDate}."
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCalendarPage(
    moments: List<MomentFull>,
    mediaVault: MediaVault,
    onSelectDay: (LocalDate) -> Unit
) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    val dayMap = remember(moments, month) { BoardAnalytics.buildMonthCalendar(moments, month) }
    val firstDay = month.atDay(1)
    val leadingBlanks = (firstDay.dayOfWeek.value % 7) // Sun = 0 .. Sat = 6
    val totalDays = month.lengthOfMonth()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                    "${dayMap.values.sumOf { it.saveCount }} saves across ${dayMap.size} days",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { month = month.plusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
            }
        }

        // Weekday headers
        Row(Modifier.fillMaxWidth()) {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach { d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val totalCells = leadingBlanks + totalDays
        val rows = (totalCells + 6) / 7
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until 7) {
                    val dayNum = row * 7 + col - leadingBlanks + 1
                    if (dayNum !in 1..totalDays) {
                        Spacer(Modifier.weight(1f).height(64.dp))
                    } else {
                        val date = month.atDay(dayNum)
                        val summary = dayMap[date]
                        val file = summary?.heroDish?.let { mediaVault.resolve(it.thumbnailPath ?: it.cutoutPath) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (summary != null) BoardCobalt.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clickable(enabled = summary != null) { onSelectDay(date) }
                        ) {
                            Box(Modifier.fillMaxSize().padding(3.dp)) {
                                Text(
                                    dayNum.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.TopStart)
                                )
                                if (file != null && file.exists()) {
                                    AsyncImage(
                                        model = file,
                                        contentDescription = summary.heroDish.name.ifBlank { "Day save" },
                                        modifier = Modifier.size(44.dp).align(Alignment.Center)
                                    )
                                } else if (summary != null) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(BoardCobalt)
                                            .align(Alignment.Center)
                                    )
                                }
                                if (summary != null && summary.saveCount > 1) {
                                    Text(
                                        "${summary.saveCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BoardCobalt,
                                        modifier = Modifier.align(Alignment.BottomEnd)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DishListPage(
    moments: List<MomentFull>,
    mediaVault: MediaVault,
    onTapDish: (DishSaveFull, MomentFull) -> Unit
) {
    var mode by rememberSaveable { mutableStateOf("Recent") }
    val items = remember(moments, mode) {
        BoardAnalytics.buildDishList(moments, sortByFrequency = mode == "Most eaten")
    }
    val byMonth = remember(items) { BoardAnalytics.groupDishesByMonth(items) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Recent", "Most eaten", "By month").forEach { option ->
                FilterChip(selected = mode == option, onClick = { mode = option }, label = { Text(option) })
            }
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No saved dishes yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (mode == "By month") {
                byMonth.forEach { (ym, monthItems) ->
                    item(key = "hdr_$ym") {
                        Text(
                            "$ym · ${monthItems.size} saves",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BoardCobalt,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(monthItems, key = { it.dishFull.dish.id }) { item ->
                        DishListRow(item, mediaVault) { onTapDish(item.dishFull, item.moment) }
                    }
                }
            } else {
                items(items, key = { it.dishFull.dish.id }) { item ->
                    DishListRow(item, mediaVault) { onTapDish(item.dishFull, item.moment) }
                }
            }
        }
    }
}

@Composable
private fun DishListRow(item: DishListItem, mediaVault: MediaVault, onClick: () -> Unit) {
    val d = item.dishFull.dish
    val file = mediaVault.resolve(d.thumbnailPath ?: d.cutoutPath)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (file != null && file.exists()) {
                AsyncImage(model = file, contentDescription = d.name, modifier = Modifier.size(56.dp))
            } else {
                Surface(shape = CircleShape, color = BoardCobalt.copy(alpha = 0.12f), modifier = Modifier.size(56.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Restaurant, null, tint = BoardCobalt) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(d.name.ifBlank { d.category.lowercase() }, fontWeight = FontWeight.SemiBold)
                val sub = listOfNotNull(
                    item.moment.place?.name,
                    d.cuisine.takeIf { it.isNotBlank() },
                    item.moment.moment.date
                ).joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (d.rating > 0) {
                    Text("★".repeat(d.rating), color = Color(0xFFD97706), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (item.repeatCount > 1) {
                Surface(shape = RoundedCornerShape(999.dp), color = BoardCobalt.copy(alpha = 0.12f)) {
                    Text(
                        "${item.repeatCount}×",
                        color = BoardCobalt,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlacesDirectoryPage(
    places: List<PlaceDirectorySummary>,
    wishlistCount: Int,
    unplacedCount: Int,
    mediaVault: MediaVault,
    onOpenPlace: (Long) -> Unit,
    onOpenUnplaced: () -> Unit,
    onAddPlace: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${places.size} places · $wishlistCount wishlist", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onAddPlace) { Text("+ Add place") }
            }
        }
        if (unplacedCount > 0) {
            item {
                Card(
                    onClick = onOpenUnplaced,
                    colors = CardDefaults.cardColors(containerColor = BoardCobalt.copy(alpha = 0.08f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Moments without a place ($unplacedCount)", fontWeight = FontWeight.Bold, color = BoardCobalt)
                            Text("Assign them in one list", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = BoardCobalt)
                    }
                }
            }
        }
        if (places.isEmpty()) {
            item {
                Text(
                    "Places appear automatically as you snap tables or add spots.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(places, key = { it.place.id }) { summary ->
            Card(onClick = { onOpenPlace(summary.place.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(summary.place.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val meta = listOfNotNull(
                                summary.place.city.takeIf { it.isNotBlank() },
                                "${summary.visitCount} ${if (summary.visitCount == 1) "visit" else "visits"}",
                                "${summary.totalSaves} saves"
                            ).joinToString(" · ")
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    summary.usualDish?.let {
                        Text("Your usual: $it", style = MaterialTheme.typography.bodySmall, color = BoardCobalt, fontWeight = FontWeight.Medium)
                    }
                    if (summary.menu.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(summary.menu.take(5), key = { it.name }) { dish ->
                                val file = mediaVault.resolve(dish.sampleDish.thumbnailPath ?: dish.sampleDish.cutoutPath)
                                if (file != null && file.exists()) {
                                    AsyncImage(model = file, contentDescription = dish.name, modifier = Modifier.size(48.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionsDirectoryPage(
    companions: List<CompanionDirectorySummary>,
    onOpenCompanion: (Long) -> Unit,
    onAddCompanion: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Around your table", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = onAddCompanion) { Text("+ Add companion") }
            }
        }

        // Round-table visual ring
        if (companions.isNotEmpty()) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(TabletopWarm),
                    contentAlignment = Alignment.Center
                ) {
                    val ringCompanions = companions.take(8)
                    val radiusPx = 56.dp
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFE2DDD0)),
                        modifier = Modifier.size(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("${companions.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = BoardCobalt)
                        }
                    }
                    ringCompanions.forEachIndexed { i, item ->
                        val angle = (2.0 * PI * i / ringCompanions.size) - PI / 2.0
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = (cos(angle) * radiusPx.value).dp,
                                    y = (sin(angle) * radiusPx.value).dp
                                )
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(item.companion.avatarColor))
                                .border(2.dp, Color.White, CircleShape)
                                .clickable { onOpenCompanion(item.companion.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(item.companion.initials, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        } else {
            item {
                Text("Add the people you eat with to see where it all started, your usual together, and Nouri's Taste Match.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        items(companions, key = { it.companion.id }) { item ->
            Card(onClick = { onOpenCompanion(item.companion.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color(item.companion.avatarColor)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.companion.initials, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.companion.name, fontWeight = FontWeight.Bold)
                        val line = buildList {
                            add("${item.sharedMomentCount} shared ${if (item.sharedMomentCount == 1) "table" else "tables"}")
                            item.usualTogether?.let { add("Usual: $it") }
                        }.joinToString(" · ")
                        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
    }
}

@Composable
private fun PlaceDetailPage(
    summary: PlaceDirectorySummary,
    mediaVault: MediaVault,
    onBack: () -> Unit,
    onTapDish: (DishSaveFull, MomentFull) -> Unit,
    onDistillHereAgain: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text(summary.place.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${summary.visitCount} visits · ${summary.totalSaves} saves", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onDistillHereAgain) {
                Text(if (summary.place.hereAgainSummary.isNullOrBlank()) "Here Again" else "Refresh")
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            summary.place.hereAgainSummary?.takeIf { it.isNotBlank() }?.let { line ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Here Again", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Text("“$line”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
                        }
                    }
                }
            }
            summary.memory?.let { mem ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = BoardCobalt.copy(alpha = 0.08f)), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Smart Ordering Memory", fontWeight = FontWeight.Bold, color = BoardCobalt)
                            mem.usualDish?.let { Text("Your usual: $it") }
                            if (mem.lovedDishes.isNotEmpty()) Text("Order again (4–5★): ${mem.lovedDishes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                            if (mem.skipDishes.isNotEmpty()) Text("Skip next time: ${mem.skipDishes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB91C1C))
                            mem.lastNote?.let { Text("Last note: \"$it\"", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic) }
                        }
                    }
                }
            }
            if (summary.menu.isNotEmpty()) {
                item { Text("Your menu here", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(summary.menu, key = { it.name }) { dish ->
                    val file = mediaVault.resolve(dish.sampleDish.thumbnailPath ?: dish.sampleDish.cutoutPath)
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (file != null && file.exists()) AsyncImage(model = file, contentDescription = dish.name, modifier = Modifier.size(48.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dish.name, fontWeight = FontWeight.SemiBold)
                                if (dish.bestRating > 0) Text("Best: ${"★".repeat(dish.bestRating)}", color = Color(0xFFD97706), style = MaterialTheme.typography.labelSmall)
                            }
                            Text("${dish.count}×", fontWeight = FontWeight.Bold, color = BoardCobalt)
                        }
                    }
                }
            }
            item { Text("Every visit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(summary.moments, key = { it.moment.id }) { visit ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${visit.moment.date} · ${visit.moment.mealType}", fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(visit.dishes, key = { it.dish.id }) { d ->
                                AssistChip(onClick = { onTapDish(d, visit) }, label = { Text(d.dish.name.ifBlank { "other" }) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionDetailPage(
    summary: CompanionDirectorySummary,
    mediaVault: MediaVault,
    onBack: () -> Unit,
    onTapDish: (DishSaveFull, MomentFull) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Column {
                Text(summary.companion.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${summary.sharedMomentCount} shared tables", style = MaterialTheme.typography.bodySmall)
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        summary.firstMealDate?.let {
                            val where = summary.firstPlaceName?.let { p -> " at $p" }.orEmpty()
                            Text("Where it all started: $it$where", style = MaterialTheme.typography.bodyMedium)
                        }
                        summary.usualTogether?.let { Text("Your usual together: $it", fontWeight = FontWeight.SemiBold, color = BoardCobalt) }
                        if (summary.favoriteSpots.isNotEmpty()) {
                            Text("Your spots: ${summary.favoriteSpots.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            // Nouri Edge: Companion Taste Match
            val tm = summary.tasteMatch
            if (tm.sharedCuisines.isNotEmpty() || tm.topJointDishes.isNotEmpty() || tm.suggestedWishlistSpots.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = BoardCobalt.copy(alpha = 0.08f)), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Companion Taste Match", fontWeight = FontWeight.Bold, color = BoardCobalt)
                            if (tm.sharedCuisines.isNotEmpty()) Text("Shared cuisines: ${tm.sharedCuisines.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                            if (tm.topJointDishes.isNotEmpty()) Text("Top joint dishes: ${tm.topJointDishes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                            if (tm.suggestedWishlistSpots.isNotEmpty()) {
                                Text("Next untried Wishlist spots: ${tm.suggestedWishlistSpots.joinToString(", ") { it.name }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            item { Text("Every shared table", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(summary.moments, key = { it.moment.id }) { m ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${m.moment.date} · ${m.place?.name ?: m.moment.mealType}", fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(m.dishes, key = { it.dish.id }) { d ->
                                val file = mediaVault.resolve(d.dish.thumbnailPath ?: d.dish.cutoutPath)
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onTapDish(d, m) }) {
                                    if (file != null && file.exists()) AsyncImage(model = file, contentDescription = d.dish.name, modifier = Modifier.size(52.dp))
                                    Text(d.dish.name.ifBlank { "other" }, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnplacedMomentsInboxPage(
    moments: List<MomentFull>,
    mediaVault: MediaVault,
    onBack: () -> Unit,
    onAssignPlace: (MomentFull) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text("Moments without a place (${moments.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (moments.isEmpty()) {
                item { Text("Every dining-out moment already has a place!", color = BoardCobalt) }
            }
            items(moments, key = { it.moment.id }) { m ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${m.moment.date} · ${m.moment.mealType}", fontWeight = FontWeight.SemiBold)
                            Text("${m.dishes.size} saves", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { onAssignPlace(m) }) { Text("Add place") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DishSaveDetailSheet(
    dishFull: DishSaveFull,
    moment: MomentFull,
    mediaVault: MediaVault,
    pastNames: List<String>,
    trackCalories: Boolean,
    onSave: (DishSaveEntity, List<String>) -> Unit,
    onDelete: () -> Unit,
    onFixRead: (String) -> Unit
) {
    val d = dishFull.dish
    var name by remember(d.id) { mutableStateOf(d.name) }
    var category by remember(d.id) { mutableStateOf(d.category) }
    var cuisine by remember(d.id) { mutableStateOf(d.cuisine) }
    var rating by remember(d.id) { mutableIntStateOf(d.rating) }
    var favorite by remember(d.id) { mutableStateOf(d.favorite) }
    var notes by remember(d.id) { mutableStateOf(d.notes) }
    var priceText by remember(d.id) { mutableStateOf(d.priceMinorUnits?.let { "%.2f".format(it / 100.0) } ?: "") }
    var currency by remember(d.id) { mutableStateOf(d.currencyCode ?: moment.moment.currencyCode) }
    var caloriesText by remember(d.id) { mutableStateOf(d.calories?.toString() ?: "") }
    var tagsText by remember(d.id) { mutableStateOf(dishFull.tags.joinToString(", ") { "#${it.name}" }) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showFixReadDialog by remember { mutableStateOf(false) }

    val file = mediaVault.resolve(d.cutoutPath ?: d.thumbnailPath)
    val nameSuggestions = remember(pastNames, name) {
        pastNames.filter { it.isNotBlank() && !it.equals(name.trim(), ignoreCase = true) && (name.isBlank() || it.contains(name.trim(), ignoreCase = true)) }.take(6)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Edit save", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = { favorite = !favorite }) {
                Icon(
                    if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (favorite) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (file != null && file.exists()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AsyncImage(model = file, contentDescription = name.ifBlank { "Dish cutout" }, modifier = Modifier.size(132.dp))
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Dish name (optional)") },
            placeholder = { Text("other") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // PlateDiary "Read the Table" AI idea chip (never overwrites user's typed name) + Fix a Read
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            d.aiSuggestedName?.takeIf { it.isNotBlank() && !it.equals(name.trim(), ignoreCase = true) }?.let { idea ->
                AssistChip(
                    onClick = { name = idea },
                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Use AI idea: $idea") }
                )
            }
            AssistChip(
                onClick = { showFixReadDialog = true },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Fix a Read") }
            )
            nameSuggestions.forEach { chip ->
                AssistChip(onClick = { name = chip }, label = { Text(chip) })
            }
        }

        if (showFixReadDialog) {
            var fixWords by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showFixReadDialog = false },
                title = { Text("Fix a Read") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Correct this dish with your own words and Nouri will re-read it with your words leading.")
                        OutlinedTextField(
                            value = fixWords,
                            onValueChange = { fixWords = it },
                            label = { Text("e.g., Chicken katsu curry") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = fixWords.isNotBlank(),
                        onClick = {
                            showFixReadDialog = false
                            onFixRead(fixWords.trim())
                        }
                    ) { Text("Re-read dish") }
                },
                dismissButton = { TextButton(onClick = { showFixReadDialog = false }) { Text("Cancel") } }
            )
        }

        // Category pills (Food / Drink / Other)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DishCategory.all.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat.lowercase().replaceFirstChar { it.uppercase() }) }
                )
            }
        }

        // 1-5 Star Rating
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Stars:", style = MaterialTheme.typography.labelLarge)
            for (star in 1..5) {
                IconButton(onClick = { rating = if (rating == star) 0 else star }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (star <= rating) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "$star stars",
                        tint = if (star <= rating) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedTextField(
            value = cuisine,
            onValueChange = { cuisine = it },
            label = { Text("Cuisine (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = tagsText,
            onValueChange = { tagsText = it },
            label = { Text("Tags (comma-separated, e.g. #cheesy, #sharing)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it },
                label = { Text("Price") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = currency,
                onValueChange = { currency = it.uppercase().take(4) },
                label = { Text("Currency") },
                placeholder = { Text("USD") },
                singleLine = true,
                modifier = Modifier.width(104.dp)
            )
        }

        if (trackCalories || caloriesText.isNotBlank()) {
            OutlinedTextField(
                value = caloriesText,
                onValueChange = { caloriesText = it.filter { ch -> ch.isDigit() }.take(5) },
                label = { Text("Rough calories ~kcal (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Note field stays cleanly above keyboard via imePadding()
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Note about this dish") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val parsedPrice = priceText.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }?.let { (it * 100.0).roundToInt().toLong() }
                val parsedTags = tagsText.split(',', ' ').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
                onSave(
                    d.copy(
                        name = name.trim(),
                        category = category,
                        cuisine = cuisine.trim(),
                        rating = rating,
                        favorite = favorite,
                        notes = notes.trim(),
                        priceMinorUnits = parsedPrice,
                        currencyCode = currency.trim().takeIf { it.isNotEmpty() },
                        calories = caloriesText.toIntOrNull()
                    ),
                    parsedTags
                )
            },
            colors = ButtonDefaults.buttonColors(containerColor = BoardCobalt),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save changes") }

        TextButton(onClick = { confirmDelete = true }) { Text("Delete save", color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(20.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this save?") },
            text = { Text("This removes the dish from your table.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/** Unified offline search across dishes, places, stamps, cities, companions, tags, and notes. */
@Composable
fun UnifiedDiarySearchScreen(
    vm: NouriViewModel,
    onClose: () -> Unit,
    onOpenDish: (DishSaveFull, MomentFull) -> Unit
) {
    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, moments, places, companions) {
        BoardAnalytics.searchDiary(query, moments, places, companions)
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search dishes, places, #tags, companions…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        if (query.isBlank()) {
            Text("Search offline across every dish, restaurant, city, stamp, companion, tag, and note.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (results.matchingPlaces.isNotEmpty()) {
                    item { Text("Places (${results.matchingPlaces.size})", fontWeight = FontWeight.Bold, color = BoardCobalt) }
                    items(results.matchingPlaces, key = { "p_${it.id}" }) { p ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(p.name, fontWeight = FontWeight.SemiBold)
                                if (p.city.isNotBlank()) Text(p.city, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (results.matchingCompanions.isNotEmpty()) {
                    item { Text("Companions (${results.matchingCompanions.size})", fontWeight = FontWeight.Bold, color = BoardCobalt) }
                    items(results.matchingCompanions, key = { "c_${it.id}" }) { c ->
                        Card(Modifier.fillMaxWidth()) { Text(c.name, Modifier.padding(12.dp), fontWeight = FontWeight.SemiBold) }
                    }
                }
                if (results.matchingDishes.isNotEmpty()) {
                    item { Text("Dishes (${results.matchingDishes.size})", fontWeight = FontWeight.Bold, color = BoardCobalt) }
                    items(results.matchingDishes, key = { "d_${it.dishFull.dish.id}" }) { item ->
                        DishListRow(item, vm.mediaVault) { onOpenDish(item.dishFull, item.moment) }
                    }
                }
                if (results.matchingPlaces.isEmpty() && results.matchingCompanions.isEmpty() && results.matchingDishes.isEmpty()) {
                    item { Text("No matches for \"$query\".", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}
