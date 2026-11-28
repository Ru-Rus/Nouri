package com.nouri.app
import androidx.core.content.edit

import android.os.Bundle
import android.app.DatePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(LanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (getSharedPreferences("diary_prefs", 0).getBoolean("hide_in_recents", false)) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        val openReply = intent.getBooleanExtra("open_reply", false)
        // MainActivity is exported: accept only known widget destinations from intent extras.
        val widgetTarget = intent.getStringExtra("widget_target")?.takeIf { it in ALLOWED_WIDGET_TARGETS }
        setContent { NouriApp(openReply = openReply, initialWidgetTarget = widgetTarget) }
    }

    private companion object {
        val ALLOWED_WIDGET_TARGETS = setOf("camera", "board", "collections", "wheel", "you")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NouriApp(vm: NouriViewModel = viewModel(), openReply: Boolean = false, initialWidgetTarget: String? = null) {
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("appearance", 0) }
    val diaryPrefs = remember { context.getSharedPreferences("diary_prefs", 0) }
    var appearance by remember { mutableStateOf(settings.getString("theme", "System") ?: "System") }
    val dark = appearance == "Dark" || (appearance == "System" && isSystemInDarkTheme())
    val state by vm.state.collectAsStateWithLifecycle()
    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val restoring by vm.restoring.collectAsStateWithLifecycle()
    val draftLoading by vm.draftLoading.collectAsStateWithLifecycle()
    val captureDraft by vm.captureDraft.collectAsStateWithLifecycle()
    val draftError by vm.draftError.collectAsStateWithLifecycle()
    var recovery by rememberSaveable { mutableStateOf(false) }

    // Keep all 5 Glance Home Screen widgets synced whenever tables or collections change
    LaunchedEffect(moments, collections) {
        WidgetStore.syncAndRefreshAll(context, moments, collections)
    }

    var activeDestId by rememberSaveable {
        mutableStateOf(
            when (initialWidgetTarget) {
                "collections" -> NouriDestination.COLLECTIONS.id
                "wheel" -> NouriDestination.WHEEL.id
                "you" -> NouriDestination.YOU.id
                else -> NouriDestination.BOARD.id
            }
        )
    }
    val activeDest = NouriDestination.byId(activeDestId) ?: NouriDestination.BOARD
    var boardInitialPage by rememberSaveable { mutableIntStateOf(0) }
    var customSlots by remember {
        mutableStateOf(ShellPreferences.decodeCustomTabs(diaryPrefs.getString("custom_tabs", null)))
    }
    var railOrder by remember {
        mutableStateOf(ShellPreferences.decodeRailOrder(diaryPrefs.getString("rail_order", null)))
    }
    var visitedIds by remember {
        mutableStateOf(diaryPrefs.getStringSet("visited_tools", emptySet())?.toSet() ?: emptySet())
    }
    var customizingSlotIndex by remember { mutableStateOf<Int?>(null) }

    fun navigateTo(dest: NouriDestination) {
        if (dest.id !in visitedIds) {
            val next = visitedIds + dest.id
            visitedIds = next
            diaryPrefs.edit { putStringSet("visited_tools", next) }
        }
        when (dest) {
            NouriDestination.PLACES -> {
                boardInitialPage = 3
                activeDestId = NouriDestination.BOARD.id
            }
            NouriDestination.COMPANIONS -> {
                boardInitialPage = 4
                activeDestId = NouriDestination.BOARD.id
            }
            NouriDestination.BOARD -> {
                boardInitialPage = 0
                activeDestId = NouriDestination.BOARD.id
            }
            else -> activeDestId = dest.id
        }
    }

    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val date = LocalDate.parse(dateText)
    var adding by rememberSaveable { mutableStateOf(false) }
    var snappingTable by rememberSaveable { mutableStateOf(initialWidgetTarget == "camera") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var captureMode by rememberSaveable { mutableStateOf<String?>(if (openReply) "photo" else null) }
    var requestedMode by rememberSaveable { mutableStateOf<String?>(null) }
    var discardOnly by rememberSaveable { mutableStateOf(false) }
    var sharedHandled by rememberSaveable { mutableStateOf(false) }
    var preserveSharedReply by rememberSaveable { mutableStateOf(false) }
    fun requestCapture(mode: String) {
        if (draftLoading || restoring) return
        if (captureDraft != null || draftError != null) requestedMode = mode
        else { vm.beginDraft(date, mode); captureMode = mode; preserveSharedReply = false }
    }
    LaunchedEffect(draftLoading) {
        if (!draftLoading && openReply && !sharedHandled) {
            sharedHandled = true
            preserveSharedReply = true
            captureMode = null
            requestCapture("photo")
        }
    }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var copyingMeal by remember { mutableStateOf<List<Entry>?>(null) }
    BackHandler(enabled = searching && activeDest == NouriDestination.NUTRITION && !adding && editing == null && captureMode == null) { searching = false }
    BackHandler(enabled = activeDest != NouriDestination.BOARD && !adding && editing == null && captureMode == null && !snappingTable) {
        navigateTo(NouriDestination.BOARD)
    }
    val snackbars = remember { SnackbarHostState() }
    var pendingUndo by remember { mutableStateOf<DeletedEntryUndo?>(null) }
    LaunchedEffect(pendingUndo) {
        val ticket = pendingUndo ?: return@LaunchedEffect
        snackbars.currentSnackbarData?.dismiss()
        if (snackbars.showSnackbar("Journal entry deleted", actionLabel = "Undo", withDismissAction = true,
                duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
            vm.undoDeletion(ticket) { dateText = ticket.entry.date }
        }
        pendingUndo = null
    }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) { notice?.let { snackbars.showSnackbar(it); notice = null } }
    val unplacedCount = remember(moments) { moments.count { it.moment.placeId == null && !it.moment.isHomeCooked } }
    val hasUnseenRailTools = remember(railOrder, visitedIds) { railOrder.any { it.id !in visitedIds } }
    var lookConfig by remember {
        mutableStateOf(
            LookConfig(
                paletteId = diaryPrefs.getString("look_palette", "cobalt") ?: "cobalt",
                typeThemeId = diaryPrefs.getString("look_type", "cobalt_default") ?: "cobalt_default",
                diaryWordmark = LookCatalog.sanitizeWordmark(diaryPrefs.getString("diary_name", "Nouri") ?: "Nouri"),
                appIconId = diaryPrefs.getString("look_icon", "cobalt") ?: "cobalt"
            )
        )
    }
    val activePalette = remember(lookConfig.paletteId) { LookCatalog.paletteById(lookConfig.paletteId) }
    val activeTypeTheme = remember(lookConfig.typeThemeId) { LookCatalog.typeThemeById(lookConfig.typeThemeId) }
    val effectiveDark = dark || LookCatalog.isDarkPalette(activePalette)
    val activeColorScheme = remember(activePalette, dark) { LookCatalog.toColorScheme(activePalette, forceDark = dark) }

    SideEffect {
        (context as? android.app.Activity)?.window?.let { window ->
            val barArgb = android.graphics.Color.argb(
                255,
                (activeColorScheme.background.red * 255).roundToInt(),
                (activeColorScheme.background.green * 255).roundToInt(),
                (activeColorScheme.background.blue * 255).roundToInt()
            )
            @Suppress("DEPRECATION")
            window.statusBarColor = barArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = barArgb
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !effectiveDark
                isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }

    MaterialTheme(
        colorScheme = activeColorScheme,
        typography = LookCatalog.toTypography(activeTypeTheme)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                state.loading || draftLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.failure != null -> Page {
                    Title("Your journal is unavailable")
                    Text(state.failure!!)
                    Button(onClick = vm::retry) { Text("Retry") }
                }
                state.profile == null -> if (recovery) Page {
                    Title("Restore your journal")
                    BackupPanel(vm, canExport = false)
                    TextButton(onClick = { recovery = false }) { Text("Back to setup") }
                } else ProfileForm(null, restore = { recovery = true }, writeError = error,
                    persist = { profile, done -> vm.error.value = null; vm.saveProfileConfirmed(profile, done) })
                else -> Scaffold(
                    snackbarHost = { SnackbarHost(snackbars) },
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        Column {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    titleContentColor = MaterialTheme.colorScheme.primary,
                                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                title = {
                                    Text(
                                        text = lookConfig.diaryWordmark,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                actions = {
                                    IconButton(onClick = { navigateTo(NouriDestination.SEARCH) }) {
                                        Icon(Icons.Default.Search, contentDescription = "Search")
                                    }
                                    IconButton(onClick = { navigateTo(NouriDestination.RAIL) }) {
                                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "Kitchen rail")
                                    }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        }
                    },
                    bottomBar = {
                        PlateDiaryBottomBar(
                            active = activeDest,
                            customSlots = customSlots,
                            hasUnseenRailTools = hasUnseenRailTools,
                            onSelect = ::navigateTo,
                            onLongPressSlot = { customizingSlotIndex = it },
                            onSnapTable = { snappingTable = true }
                        )
                    },
                    floatingActionButton = {
                        if (activeDest == NouriDestination.NUTRITION && state.profile!!.trackCalories) {
                            ExtendedFloatingActionButton(
                                onClick = { adding = true },
                                icon = { Icon(Icons.Default.Add, null) },
                                text = { Text("Log food") }
                            )
                        }
                    }
                ) { padding ->
                    Column(Modifier.padding(padding).fillMaxSize()) {
                        when (activeDest) {
                            NouriDestination.BOARD -> BoardScreen(
                                vm = vm,
                                initialPage = boardInitialPage,
                                trackCalories = state.profile!!.trackCalories,
                                onSnapTable = { snappingTable = true },
                                onOpenSearch = { navigateTo(NouriDestination.SEARCH) }
                            )
                            NouriDestination.STAMPS -> StampsBookScreen(
                                vm = vm,
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.MAP -> FoodMapScreen(
                                vm = vm,
                                onSnapTable = { snappingTable = true },
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.PRICES -> PricesScreen(
                                vm = vm,
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.COLLECTIONS -> CollectionsScreen(
                                vm = vm,
                                onOpenPlay = { navigateTo(NouriDestination.PLAY) },
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.WHEEL -> CravingWheelScreen(
                                vm = vm,
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.PLAY -> PlayModeScreen(vm = vm)
                            NouriDestination.STUDIO -> ShareStudioScreen(
                                vm = vm,
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.SERVED -> ServedScreen(vm = vm)
                            NouriDestination.LOOK -> LookStudioScreen(
                                config = lookConfig,
                                onUpdateConfig = { updated ->
                                    lookConfig = updated
                                    diaryPrefs.edit {
                                        putString("look_palette", updated.paletteId)
                                        putString("look_type", updated.typeThemeId)
                                        putString("diary_name", updated.diaryWordmark)
                                        putString("look_icon", updated.appIconId)
                                    }
                                    notice = "Look updated"
                                }
                            )
                            NouriDestination.ASK -> AskDiaryScreen(
                                vm = vm,
                                trackCalories = state.profile!!.trackCalories,
                                onOpenBoard = { navigateTo(NouriDestination.BOARD) },
                                onOpenPlaces = { navigateTo(NouriDestination.PLACES) },
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.WIDGETS -> WidgetsScreen(
                                vm = vm,
                                onShowMessage = { notice = it }
                            )
                            NouriDestination.YOU -> YouScreen(
                                vm = vm,
                                profileName = state.profile!!.name,
                                onOpenPlay = { navigateTo(NouriDestination.PLAY) },
                                onOpenWheel = { navigateTo(NouriDestination.WHEEL) },
                                onOpenCollections = { navigateTo(NouriDestination.COLLECTIONS) },
                                onOpenProfile = { navigateTo(NouriDestination.PROFILE) }
                            )
                            NouriDestination.RAIL -> KitchenOrderRailScreen(
                                ticketOrder = railOrder,
                                visitedIds = visitedIds,
                                momentsCount = moments.size,
                                placesCount = places.count { it.status == PlaceStatus.VISITED },
                                unplacedCount = unplacedCount,
                                companionsCount = companions.size,
                                onOpenDestination = ::navigateTo,
                                onOpenUnplaced = { navigateTo(NouriDestination.PLACES) },
                                onMoveTicket = { fromIdx, delta ->
                                    val updated = ShellPreferences.moveTicket(railOrder, fromIdx, delta)
                                    railOrder = updated
                                    diaryPrefs.edit { putString("rail_order", ShellPreferences.encodeDestinations(updated)) }
                                },
                                onCustomizeTabsHint = { customizingSlotIndex = 1 }
                            )
                            NouriDestination.SEARCH -> UnifiedDiarySearchScreen(
                                vm = vm,
                                onClose = { navigateTo(NouriDestination.BOARD) },
                                onOpenDish = { _, _ -> navigateTo(NouriDestination.BOARD) }
                            )
                            NouriDestination.NUTRITION -> CaloriesPlateScreen(
                                state = state,
                                selectedDate = date,
                                onSelectDate = { dateText = it.toString() },
                                moments = moments,
                                mediaVault = vm.mediaVault,
                                onToggleTrackCalories = { enabled ->
                                    val updated = state.profile!!.copy(trackCalories = enabled)
                                    vm.saveProfile(updated)
                                    notice = if (enabled) "Calories, on a Plate turned on" else "Calories turned off — calm journal restored"
                                },
                                onSnapTable = { snappingTable = true },
                                onOpenTrends = { navigateTo(NouriDestination.TRENDS) },
                                onOpenHealth = { navigateTo(NouriDestination.HEALTH) },
                                fullNutritionContent = {
                                    if (searching) Column {
                                        TextButton(onClick = { searching = false }) { Text("Back to journal") }
                                        JournalSearchScreen(state.entries) { editing = it }
                                    } else Today(state, date, { dateText = it.toString() }, { editing = it }, draft = captureDraft,
                                        resume = { captureMode = captureDraft?.mode }, discard = { discardOnly = true }, draftError = draftError,
                                        search = { searching = true },
                                        copyMeal = { vm.error.value = null; copyingMeal = it },
                                        moments = moments,
                                        mediaVault = vm.mediaVault,
                                        onSnapTable = { snappingTable = true })
                                }
                            )
                            NouriDestination.TRENDS -> Trends(state) { dateText = it.toString(); navigateTo(NouriDestination.NUTRITION) }
                            NouriDestination.HEALTH -> HealthScreen()
                            NouriDestination.PROFILE -> ProfileScreen(state.profile!!, vm, appearance) {
                                appearance = it
                                settings.edit { putString("theme", it) }
                            }
                            else -> BoardScreen(
                                vm = vm,
                                initialPage = boardInitialPage,
                                trackCalories = state.profile!!.trackCalories,
                                onSnapTable = { snappingTable = true },
                                onOpenSearch = { navigateTo(NouriDestination.SEARCH) }
                            )
                        }
                    }
                }
            }
            customizingSlotIndex?.let { slotIdx ->
                ModalBottomSheet(onDismissRequest = { customizingSlotIndex = null }) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Pick tab #${slotIdx + 2}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Board stays pinned on the left. Choose what goes in this slot.", style = MaterialTheme.typography.bodySmall)
                        NouriDestination.entries.filter { it.customizableTabCandidate }.forEach { candidate ->
                            val isCurrent = customSlots.getOrNull(slotIdx) == candidate
                            OutlinedButton(
                                onClick = {
                                    val updated = ShellPreferences.replaceSlot(customSlots, slotIdx, candidate)
                                    customSlots = updated
                                    diaryPrefs.edit { putString("custom_tabs", ShellPreferences.encodeDestinations(updated)) }
                                    customizingSlotIndex = null
                                    notice = "Tab updated to ${candidate.label}"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(candidate.icon, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text("${if (isCurrent) "✓ " else ""}${candidate.label} · ${candidate.subtitle}")
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
            if (error != null) AlertDialog(
                onDismissRequest = { vm.error.value = null },
                title = { Text(if (error!!.startsWith("Your journal was deleted")) "Cleanup incomplete" else "Change wasn't saved") },
                text = { Text(error!!) },
                confirmButton = { TextButton(onClick = {
                    val cleanup = error?.startsWith("Your journal was deleted") == true
                    vm.error.value = null
                    if (cleanup) vm.erase()
                }) { Text(if (error!!.startsWith("Your journal was deleted")) "Retry cleanup" else "Dismiss") } }
            )
            if (restoring) Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
                Surface { Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("Restoring your journal…")
                } }
            }
            if (adding) ModalBottomSheet(onDismissRequest = { adding = false }) {
                FoodPicker(state.foods, date, addFood = { food, done -> vm.error.value = null; vm.addFoodConfirmed(food, done) }, entries = state.entries,
                    logBatch = { entries, token, done -> vm.error.value = null; vm.copyMeal(entries, token) { done(); adding = false } },
                    updateFood = { food, done -> vm.error.value = null; vm.updateFoodConfirmed(food, done) },
                    deleteFood = { food, done -> vm.error.value = null; vm.deleteFoodConfirmed(food, done) },
                    writeError = error, onCapture = { mode -> adding = false; requestCapture(mode) },
                    onSnapTable = { adding = false; snappingTable = true }) { entry, token, done ->
                    vm.error.value = null
                    vm.logEntry(entry, token) { done(); adding = false }
                }
            }
            if (snappingTable) {
                Dialog(
                    onDismissRequest = { snappingTable = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
                ) {
                    TableCameraScreen(
                        vm = vm,
                        onClose = { snappingTable = false },
                        onSwitchToBarcode = { requestCapture("barcode") },
                        onSwitchToLibrary = { adding = true }
                    )
                }
            }
            captureMode?.let { mode ->
                Dialog(onDismissRequest = { captureMode = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        CaptureScreen(vm) { captureMode = null }
                    }
                }
            }
            if (requestedMode != null || discardOnly) AlertDialog(
                onDismissRequest = { requestedMode = null; discardOnly = false; preserveSharedReply = false },
                title = { Text(if (discardOnly) "Discard saved draft?" else "You have an unfinished draft") },
                text = { Text(captureDraft?.let { "${it.date} · ${it.meal}. Resume it, or discard its review and private photos before starting again." }
                    ?: "The stored draft could not be read. Discard it to start a new draft; logged meals stay unchanged.") },
                confirmButton = { TextButton(onClick = {
                    val mode = requestedMode
                    vm.discardDraft(preserveReply = preserveSharedReply && mode != null) {
                        if (mode != null) { vm.beginDraft(date, mode); captureMode = mode }
                        requestedMode = null; discardOnly = false; preserveSharedReply = false
                    }
                }) { Text(if (discardOnly) "Discard draft" else "Discard & start new") } },
                dismissButton = { if (!discardOnly && captureDraft != null) TextButton(onClick = {
                    captureMode = captureDraft?.mode; requestedMode = null; preserveSharedReply = false
                }) { Text("Resume draft") } else TextButton(onClick = { requestedMode = null; discardOnly = false; preserveSharedReply = false }) { Text("Cancel") } }
            )
            editing?.let { entry ->
                ModalBottomSheet(onDismissRequest = { editing = null }) {
                    EntryEditor(entry,
                        save = { vm.error.value = null; vm.saveEntryConfirmed(it) { editing = null } },
                        delete = { vm.error.value = null; vm.deleteEntryWithUndo(entry) { ticket -> editing = null; pendingUndo = ticket } },
                        saveFood = { current, done -> vm.error.value = null; vm.saveToLibrary(current) { added ->
                            done()
                            notice = if (added) "Saved to your food library" else "This food is already in your library"
                        } },
                        repeat = { current, target -> vm.error.value = null; vm.repeatEntry(current, target) {
                            dateText = target.toString()
                            editing = null
                            notice = "Copied to ${target.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}"
                        } },
                        writeError = error
                    )
                }
            }
            copyingMeal?.let { entries -> CopyMealDialog(entries, error, dismiss = { copyingMeal = null }) { copies, target, token, done ->
                vm.error.value = null
                vm.copyMeal(copies, token) { dateText = target.toString(); done(); notice = "Copied ${copies.size} foods to $target" }
            } }
        }
    }
}

@Composable private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
@Composable private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable private fun Title(text: String) { Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
@Composable private fun Field(label: String, value: String, numeric: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}
@Composable private fun Choices(label: String, value: String, options: List<String>, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: $value") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { change(option); open = false }) }
        }
    }
}

@Composable private fun Today(state: AppState, date: LocalDate, changeDate: (LocalDate) -> Unit, edit: (Entry) -> Unit,
    draft: CaptureDraft? = null, resume: () -> Unit = {}, discard: () -> Unit = {}, draftError: String? = null,
    copyMeal: (List<Entry>) -> Unit = {}, search: () -> Unit = {},
    moments: List<MomentFull> = emptyList(), mediaVault: MediaVault? = null, onSnapTable: () -> Unit = {}) {
    val p = state.profile!!
    val entries = state.entries.filter { it.date == date.toString() }
    val dayMoments = moments.filter { it.moment.date == date.toString() }
    val context = LocalContext.current
    var calendar by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { calendar?.dismiss() } }
    Page {
        if (draft != null || draftError != null) Panel {
            Text("Unfinished food draft", style = MaterialTheme.typography.titleMedium)
            draft?.let { Text("${it.date} · ${it.meal} · Last edited ${java.time.Instant.ofEpochMilli(it.updatedAt).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm"))}") }
            draftError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (draft != null) Button(onClick = resume) { Text("Resume draft") }
            TextButton(onClick = discard) { Text("Discard saved draft") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { changeDate(date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
            Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")), Modifier.weight(1f))
            IconButton(onClick = { changeDate(date.plusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
        }
        OutlinedButton(onClick = {
            calendar?.dismiss()
            calendar = DatePickerDialog(context, { _, year, month, day -> changeDate(LocalDate.of(year, month + 1, day)) },
                date.year, date.monthValue - 1, date.dayOfMonth).apply { show() }
        }) { Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text("Jump to date") }
        if (date != LocalDate.now()) TextButton(onClick = { changeDate(LocalDate.now()) }) { Text("Back to today") }
        TextButton(onClick = search) { Text("Search journal") }
        if (dayMoments.isNotEmpty() && mediaVault != null) {
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Saved tables · ${dayMoments.sumOf { it.dishes.size }} saves", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onSnapTable) { Text("Snap more") }
                }
                dayMoments.forEach { m ->
                    val placeTitle = m.place?.name ?: if (m.moment.isHomeCooked) "Home kitchen" else m.moment.mealType
                    Text("$placeTitle · ${m.dishes.size} ${if (m.dishes.size == 1) "save" else "saves"}", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(m.dishes, key = { it.dish.id }) { save ->
                            val file = mediaVault.resolve(save.dish.thumbnailPath ?: save.dish.cutoutPath)
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(86.dp)) {
                                if (file != null && file.exists()) {
                                    AsyncImage(
                                        model = file,
                                        contentDescription = save.dish.name.ifBlank { "Saved dish" },
                                        modifier = Modifier.size(78.dp)
                                    )
                                }
                                Text(save.dish.name.ifBlank { save.dish.category.lowercase() }, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        Panel {
            Text("Welcome, ${p.name}")
            if (p.trackCalories && p.calories > 0) CalorieRing(entries.calories(), p.calories)
            else { Title("${entries.calories()} kcal eaten"); Text("${entries.size} foods logged in Nouri. Enable targets in Profile to compare with a goal.") }
            Text("Recorded foods only; missing meals are not counted.")
        }
        MacroEnergyShare(entries)
        Title("Your meals")
        if (entries.isEmpty()) Text("Nothing logged yet. Tap Log food when you're ready.")
        listOf("Breakfast", "Lunch", "Dinner", "Snack").forEach { meal ->
            val group = entries.filter { it.meal == meal }
            if (group.isNotEmpty()) {
                Text("$meal · ${group.calories()} kcal", fontWeight = FontWeight.Bold)
                TextButton(onClick = { copyMeal(group) }) { Text("Repeat $meal / select foods") }
                group.forEach { entry ->
                    Card(onClick = { edit(entry) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(entry.name, fontWeight = FontWeight.SemiBold)
                            if (entry.source != "User supplied") Text(entry.source, style = MaterialTheme.typography.labelSmall)
                            Text("${entry.servings} × ${entry.serving}")
                            Text("${(entry.calories * entry.servings).roundToInt()} kcal")
                            Text("Tap to edit", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        MacroBreakdown(entries, p, showShare = false)
        SliceChart("Calories by meal", entries.mealSlices(), "Share of calories from foods recorded for $date.")
        DailyHealthPanel(date)
        Spacer(Modifier.height(90.dp))
    }
}

@Composable internal fun ProfileForm(existing: Profile?, restore: (() -> Unit)? = null,
    writeError: String? = null, persist: ((Profile, () -> Unit) -> Unit)? = null, save: (Profile) -> Unit = {}) {
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(writeError) { if (writeError != null) saving = false }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var age by rememberSaveable { mutableStateOf(existing?.age?.toString() ?: "") }
    var height by rememberSaveable { mutableStateOf(existing?.heightCm?.toString() ?: "") }
    var weight by rememberSaveable { mutableStateOf(existing?.weightKg?.toString() ?: "") }
    var activity by rememberSaveable { mutableStateOf(existing?.activity ?: "Moderate") }
    var goal by rememberSaveable { mutableStateOf(existing?.goal ?: "Build awareness") }
    var preferences by rememberSaveable { mutableStateOf(existing?.preferences ?: "") }
    var track by rememberSaveable { mutableStateOf(existing?.trackCalories ?: false) }
    var calories by rememberSaveable { mutableStateOf(existing?.calories?.toString() ?: "2000") }
    var protein by rememberSaveable { mutableStateOf(existing?.protein?.toString() ?: "100") }
    var carbs by rememberSaveable { mutableStateOf(existing?.carbs?.toString() ?: "230") }
    var fat by rememberSaveable { mutableStateOf(existing?.fat?.toString() ?: "67") }
    val valid = name.isNotBlank() && validNumber(age, 18.0, 120.0) && age.toIntOrNull() != null &&
        validNumber(height, 50.0, 260.0) && validNumber(weight, 20.0, 500.0) &&
        (!track || (calories.toIntOrNull() in 1..10000 && protein.toIntOrNull() in 0..1000 && carbs.toIntOrNull() in 0..2000 && fat.toIntOrNull() in 0..1000))
    Page {
        Title(if (existing == null) "Welcome to Nouri" else "Your profile & goals")
        restore?.let { OutlinedButton(onClick = it) { Text("Restore an existing journal") } }
        Text("A little awareness, a kinder routine. Your journal stays on this device. You can optionally share a meal photo to your AI chat and paste its estimate back here.")
        Field("Name", name) { name = it }
        Field("Age (18–120)", age, true) { age = it }
        Field("Height (cm, 50–260)", height, true) { height = it }
        Field("Weight (kg, 20–500)", weight, true) { weight = it }
        HealthMeasurementImport { kg, cm ->
            if (kg != null) weight = kg.toString()
            if (cm != null) height = cm.toString()
        }
        Choices("Activity", activity, listOf("Sedentary", "Light", "Moderate", "Active")) { activity = it }
        CalorieCalculator(age.toIntOrNull(), height.toDoubleOrNull(), weight.toDoubleOrNull(), activity) {
            calories = it.toString(); track = true
        }
        Choices("Goal", goal, listOf("Build awareness", "Maintain routine", "Support wellbeing")) { goal = it }
        Field("Dietary preferences (optional)", preferences) { preferences = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(track, { track = it }); Spacer(Modifier.width(12.dp)); Text("Show calories and macro targets")
        }
        if (track) {
            Text("Choose your own targets. Defaults are placeholders, not personalized advice.")
            Field("Calorie target (1–10000 kcal)", calories, true) { calories = it }
            Field("Protein target (0–1000 g)", protein, true) { protein = it }
            Field("Carbohydrate target (0–2000 g)", carbs, true) { carbs = it }
            Field("Fat target (0–1000 g)", fat, true) { fat = it }
        }
        Text("Nouri is for general awareness, not medical advice. This version is designed for adults. Consult a qualified professional for nutrition guidance.")
        if (!valid) Text("Enter a name and valid measurements within the ranges shown.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = valid && !saving, onClick = {
            val profile = Profile(name = name.trim(), age = age.toInt(), heightCm = height.toDouble(), weightKg = weight.toDouble(),
                activity = activity, goal = goal, preferences = preferences.trim(), trackCalories = track,
                calories = if (track) calories.toInt() else existing?.calories ?: 2000,
                protein = if (track) protein.toInt() else existing?.protein ?: 100,
                carbs = if (track) carbs.toInt() else existing?.carbs ?: 230,
                fat = if (track) fat.toInt() else existing?.fat ?: 67)
            saving = true
            if (persist != null) persist(profile) { saving = false } else { save(profile); saving = false }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Saving…" else if (existing == null) "Start my journal" else "Save profile") }
    }
}

@Composable private fun ProfileScreen(profile: Profile, vm: NouriViewModel, appearance: String, changeAppearance: (String) -> Unit) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    if (edit) Column {
        TextButton(onClick = { edit = false }) { Text("Back") }
        val error by vm.error.collectAsStateWithLifecycle()
        ProfileForm(profile, writeError = error, persist = { changed, done ->
            vm.error.value = null; vm.saveProfileConfirmed(changed) { done(); edit = false }
        })
    } else Page {
        Title(profile.name)
        Text(profile.goal)
        val context = LocalContext.current
        val diaryPrefs = remember { context.getSharedPreferences("diary_prefs", 0) }
        var hideInRecents by remember { mutableStateOf(diaryPrefs.getBoolean("hide_in_recents", false)) }
        Choices("Appearance", appearance, listOf("System", "Light", "Dark"), changeAppearance)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("Hide diary in recent apps & screenshots", fontWeight = FontWeight.SemiBold)
                Text(
                    "Sets Android FLAG_SECURE so health and meal screens are blanked in the task switcher.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = hideInRecents,
                onCheckedChange = { enabled ->
                    hideInRecents = enabled
                    diaryPrefs.edit { putBoolean("hide_in_recents", enabled) }
                    (context as? android.app.Activity)?.window?.let { win ->
                        if (enabled) win.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                        else win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            )
        }
        LanguagePickerCard()
        Text("BMI: ${"%.1f".format(profile.weightKg / ((profile.heightCm / 100) * (profile.heightCm / 100)))} · using saved profile measurements")
        Panel { Text("Your personal journal"); Text("Meals and profile are stored locally. Photo sharing opens Android's chooser so you can send it to your chosen AI chat, then paste the reply here. No AI API key, backend or local AI model is needed. Barcode lookup sends the code to Open Food Facts. No ads or analytics. Deleting local data does not delete photos or conversations you sent to another app.") }
        Button(onClick = { edit = true }) { Text("Edit profile, preferences & targets") }
        BackupPanel(vm)
        var storageNotice by remember { mutableStateOf<String?>(null) }
        OutlinedButton(onClick = {
            vm.pruneUnusedMedia { removed ->
                storageNotice = if (removed == 0) "Media vault is already clean and bitmap cache cleared."
                else "Removed $removed unused media ${if (removed == 1) "file" else "files"} and cleared bitmap cache."
            }
        }) { Text("Optimize media vault & clear bitmap cache") }
        storageNotice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = { help = !help }) { Text(if (help) "Hide help & app information" else "Help & app information") }
        if (help) Panel {
            Text("Nouri ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            Text("Manual logging, favorites, library search and meal reuse work offline. Product lookup needs internet. AI estimates use your separate chat account and are reviewed before logging.")
            Text("Back up before changing phones or restoring a journal. JSON backups include profile, library, favorites, nutrition references and meals. CSV is for analysis. Photos, drafts, appearance and Health Connect records are excluded.")
            Text("Drafts stay in private storage until logged, discarded, restored over or deleted with local data. Health Connect stays read-only and separate from Nouri totals. Sources remain attached to confirmed foods.")
            Text("Open Food Facts data is community supplied under ODbL. Check package labels. No ads, analytics, AI API key or local model.")
        }
        Text("Manual foods use values you provide. AI photo estimates and Open Food Facts barcode results need your review; source labels are saved with each entry.")
        OutlinedButton(onClick = { confirm = true }) { Text("Delete all local data") }
        Text("Nouri supports awareness and habits. It does not provide medical advice.")
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete your journal?") },
        text = { Text("This permanently removes your profile, custom foods and logged meals from this device.") },
        confirmButton = { TextButton(onClick = { vm.erase(); confirm = false }) { Text("Delete all data") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable private fun FoodPicker(foods: List<Food>, date: LocalDate, addFood: (Food, () -> Unit) -> Unit,
    entries: List<Entry>, updateFood: (Food, () -> Unit) -> Unit, deleteFood: (Food, () -> Unit) -> Unit, writeError: String?,
    logBatch: (List<Entry>, String, () -> Unit) -> Unit,
    onCapture: (String) -> Unit, onSnapTable: () -> Unit = {}, log: (Entry, String, () -> Unit) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var batch by rememberSaveable { mutableStateOf(false) }
    var resultLimit by rememberSaveable { mutableIntStateOf(50) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Food?>(null) }
    var servings by rememberSaveable { mutableStateOf("1") }
    var meal by rememberSaveable { mutableStateOf("Snack") }
    var filter by rememberSaveable { mutableStateOf("All foods") }
    LaunchedEffect(query, filter) { resultLimit = 50 }
    var editingFood by remember { mutableStateOf<Food?>(null) }
    var deletingFood by remember { mutableStateOf<Food?>(null) }
    val submissionId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    var saving by remember { mutableStateOf(false) }
    var quantityUnit by rememberSaveable { mutableStateOf("servings") }
    LaunchedEffect(writeError) { if (writeError != null) saving = false }
    Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).imePadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("Log something nourishing")
        Text("For ${date.format(DateTimeFormatter.ofPattern("MMM d"))}")
        Button(onClick = onSnapTable, modifier = Modifier.fillMaxWidth()) { Text("Snap the table · Die-cut saves") }
        OutlinedButton(onClick = { onCapture("photo") }, modifier = Modifier.fillMaxWidth()) { Text("Take or choose a meal photo · AI") }
        OutlinedButton(onClick = { onCapture("barcode") }, modifier = Modifier.fillMaxWidth()) { Text("Scan a product barcode") }
        if (foods.isNotEmpty()) OutlinedButton(onClick = { batch = true }) { Text("Log several library foods") }
        if (creating || editingFood != null) {
            key(editingFood?.id) { FoodForm(existing = editingFood, writeError = writeError) { changed, done ->
                val finished = { done(); creating = false; editingFood = null; quantityUnit = "servings"; servings = "1"; selected = null }
                if (editingFood == null) addFood(changed, finished) else updateFood(changed, finished)
            } }
            TextButton(onClick = { creating = false; editingFood = null }) { Text("Back to search") }
        } else {
            Field("Search your foods", query) { query = it }
            OutlinedButton(onClick = { creating = true }) { Text("Create a custom food") }
            Choices("Show", filter, listOf("All foods", "Favorites", "Recent")) { filter = it; selected = null }
            val recent = entries.sortedByDescending { it.id }.map { entry ->
                val f = entry.libraryFood()
                foods.firstOrNull { it.copy(id = 0, favorite = false) == f } ?: f
            }.distinctBy { it.copy(id = 0, favorite = false) }.take(20)
            val results = (when (filter) { "Favorites" -> foods.filter { it.favorite }; "Recent" -> recent; else -> foods })
                .filter { it.name.contains(query.trim(), ignoreCase = true) || it.source.contains(query.trim(), ignoreCase = true) }
            if (results.isEmpty()) Text(if (foods.isEmpty()) "Your food library is empty. Create a food using a package label to get started." else "No matching foods. Try another name or create one.")
            results.take(resultLimit).forEach { food ->
                OutlinedButton(onClick = { selected = food; quantityUnit = "servings"; servings = "1" }, modifier = Modifier.fillMaxWidth()) {
                    Text("${if (selected == food) "✓ " else ""}${if (food.favorite) "★ " else ""}${food.name} · ${food.serving}")
                }
            }
            if (results.size > resultLimit) TextButton(onClick = { resultLimit += 50 }) { Text("Show next 50 foods") }
            selected?.let { food ->
                Text("${food.name} · ${food.calories} kcal per ${food.serving}")
                Text("Source: ${food.source}", style = MaterialTheme.typography.bodySmall)
                if (food.id != 0L) {
                    TextButton(onClick = { val changed = food.copy(favorite = !food.favorite); updateFood(changed) { selected = changed } }) { Text(if (food.favorite) "Remove favorite" else "Add to favorites") }
                    TextButton(onClick = { editingFood = food }) { Text("Edit library food") }
                    TextButton(onClick = { deletingFood = food }) { Text("Delete library food") }
                }
                if (food.basisQuantity != null && food.basisUnit != null) {
                    Text("Nutrition reference: ${food.basisQuantity} ${food.basisUnit} per described serving")
                    Choices("Enter amount as", quantityUnit, listOf("servings", food.basisUnit)) { unit ->
                        convertedPortionAmount(servings, quantityUnit, unit, food.basisQuantity, food.basisUnit)?.let {
                            servings = it; quantityUnit = unit
                        }
                    }
                }
                Field("Amount ($quantityUnit)", servings, true) { servings = it }
                Text("Unit switches preserve your amount. Correct an invalid amount before switching units.", style = MaterialTheme.typography.bodySmall)
                Choices("Meal", meal, listOf("Breakfast", "Lunch", "Dinner", "Snack")) { meal = it }
                val factor = portionFactor(servings, quantityUnit, food.basisQuantity, food.basisUnit)
                factor?.let { Text("${it} servings · ${(food.calories * it).roundToInt()} kcal") }
                Button(enabled = !saving && factor != null, onClick = {
                    saving = true
                    log(food.entry(date, factor!!, meal), submissionId) { saving = false }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Saving…" else "Add to journal") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (batch) LibraryBatchDialog(foods, date, writeError, { batch = false }, logBatch)
    deletingFood?.let { food -> AlertDialog(onDismissRequest = { deletingFood = null }, title = { Text("Delete library food?") },
        text = { Text("Remove ${food.name} from your library? Previously logged meals keep their original nutrition and source.") },
        confirmButton = { TextButton(onClick = { deleteFood(food) { selected = null; deletingFood = null } }) { Text("Delete from library") } },
        dismissButton = { TextButton(onClick = { deletingFood = null }) { Text("Keep food") } }) }
}

@Composable private fun FoodForm(existing: Food? = null, writeError: String? = null, save: (Food, () -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var serving by rememberSaveable { mutableStateOf(existing?.serving ?: "") }
    var calories by rememberSaveable { mutableStateOf(existing?.calories?.toString() ?: "") }
    var protein by rememberSaveable { mutableStateOf(existing?.protein?.toString() ?: "") }
    var carbs by rememberSaveable { mutableStateOf(existing?.carbs?.toString() ?: "") }
    var fat by rememberSaveable { mutableStateOf(existing?.fat?.toString() ?: "") }
    var source by rememberSaveable { mutableStateOf(existing?.source ?: "") }
    var basisUnit by rememberSaveable { mutableStateOf(existing?.basisUnit ?: "Described serving only") }
    var basisQuantity by rememberSaveable { mutableStateOf(existing?.basisQuantity?.toString() ?: "") }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(writeError) { if (writeError != null) saving = false }
    Field("Food name", name) { name = it }
    Field("Serving (e.g. 100 g or 1 cup)", serving) { serving = it }
    Choices("Known reference unit", basisUnit, listOf("Described serving only", "g", "ml")) { basisUnit = it }
    if (basisUnit != "Described serving only") {
        Field("$basisUnit in the described serving", basisQuantity, true) { basisQuantity = it }
        Text("Use a known label/measured amount. This enables direct $basisUnit entry; no weight/volume conversion is assumed.")
    }
    Field("Calories per serving (0–10000)", calories, true) { calories = it }
    Field("Protein per serving (g, 0–1000)", protein, true) { protein = it }
    Field("Carbs per serving (g, 0–2000)", carbs, true) { carbs = it }
    Field("Fat per serving (g, 0–1000)", fat, true) { fat = it }
    nutritionReviewNote(calories, protein, carbs, fat)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    Field("Source (e.g. package label / brand)", source) { source = it }
    val valid = name.isNotBlank() && serving.isNotBlank() && source.isNotBlank() && calories.toIntOrNull() in 0..10000 &&
        validNumber(protein, 0.0, 1000.0) && validNumber(carbs, 0.0, 2000.0) && validNumber(fat, 0.0, 1000.0) &&
        (basisUnit == "Described serving only" || validNumber(basisQuantity, .000001, 1000000.0))
    Text("Enter all nutrition values per serving, including zero when appropriate.")
    Button(enabled = valid && !saving, onClick = {
        saving = true
        save(Food(id = existing?.id ?: 0, name = name.trim(), serving = serving.trim(), calories = calories.toInt(), protein = protein.toDouble(), carbs = carbs.toDouble(), fat = fat.toDouble(), source = source.trim(), favorite = existing?.favorite ?: false,
            basisQuantity = if (basisUnit == "Described serving only") null else basisQuantity.toDouble(), basisUnit = basisUnit.takeIf { it != "Described serving only" })) { saving = false }
    }) { Text(if (saving) "Saving…" else "Save food") }
}

@Composable internal fun EntryEditor(entry: Entry, save: (Entry) -> Unit, delete: () -> Unit,
    saveFood: (Entry, () -> Unit) -> Unit, repeat: (Entry, LocalDate) -> Unit,
    writeError: String? = null) {
    var servings by rememberSaveable(entry.id) { mutableStateOf(entry.servings.toString()) }
    var meal by rememberSaveable(entry.id) { mutableStateOf(entry.meal) }
    var target by rememberSaveable(entry.id) { mutableStateOf(LocalDate.now().toString()) }
    var savingFood by remember { mutableStateOf(false) }
    var savedFood by rememberSaveable(entry.id) { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var calendar by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { calendar?.dismiss() } }
    LaunchedEffect(writeError) { if (writeError != null) { savingFood = false; copying = false; saving = false } }
    val valid = validNumber(servings, .000001, 10000.0)
    val targetDate = runCatching { LocalDate.parse(target) }.getOrNull()
    fun current() = entry.copy(servings = servings.toDouble(), meal = meal)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title(entry.name)
        Text("Logged on ${LocalDate.parse(entry.date).format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}")
        Text("One serving: ${entry.serving}")
        Text("Source: ${entry.source}", style = MaterialTheme.typography.bodySmall)
        if (entry.basisQuantity != null) Text("Reference: ${entry.basisQuantity} ${entry.basisUnit} per serving")
        Field("Servings (0.000001–10000)", servings, true) { servings = it }
        Choices("Meal", meal, listOf("Breakfast", "Lunch", "Dinner", "Snack")) { meal = it }
        Button(enabled = valid && !saving, onClick = { saving = true; save(entry.copy(servings = servings.toDouble(), meal = meal)) }) { Text(if (saving) "Saving…" else "Save changes") }
        HorizontalDivider()
        Text("Use this food again", style = MaterialTheme.typography.titleMedium)
        Text("Save its original serving and nutrition to your food library, so you can find it in Log food without asking AI again.")
        OutlinedButton(enabled = valid && !savingFood && !savedFood, onClick = {
            savingFood = true
            saveFood(current()) { savingFood = false; savedFood = true }
        }) { Text(if (savedFood) "Saved in your library" else if (savingFood) "Saving…" else "Save to food library") }
        Text("Choose the copy's date", style = MaterialTheme.typography.titleMedium)
        Text(targetDate?.let { "Copy to: ${it.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy"))}" } ?: "Choose a destination date")
        OutlinedButton(enabled = !copying, onClick = {
            val initial = targetDate ?: LocalDate.now()
            calendar?.dismiss()
            calendar = DatePickerDialog(context, { _, year, month, day ->
                target = LocalDate.of(year, month + 1, day).toString()
            }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply { show() }
        }, modifier = Modifier.fillMaxWidth()) { Text("Choose another date") }
        Field("Copy to date (YYYY-MM-DD)", target) { target = it }
        TextButton(onClick = { target = LocalDate.now().toString() }) { Text("Use today") }
        if (targetDate == null) Text("Enter a valid date, for example 2026-10-17.", color = MaterialTheme.colorScheme.error)
        Text("Copies the servings and meal type shown above. Your original entry stays on its original date.")
        OutlinedButton(enabled = valid && targetDate != null && !copying, onClick = { copying = true; repeat(current(), targetDate!!) }) { Text(if (copying) "Copying…" else "Copy food to selected date") }
        HorizontalDivider()
        OutlinedButton(enabled = !saving, onClick = { confirmDelete = true }) { Text("Delete entry") }
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this food?") }, text = { Text("Remove ${entry.name} from ${entry.date}? Your food library stays unchanged.") },
        confirmButton = { TextButton(enabled = !saving, onClick = { confirmDelete = false; saving = true; delete() }) { Text("Delete food") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep food") } })
}
