package com.nouri.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/**
 * Reusable one-time per-feature privacy consent dialog.
 * Every AI feature is OFF by default and discloses its exact minimal payload before running.
 */
@Composable
fun AiConsentDialog(
    feature: AiFeature,
    backendMode: AiBackendMode,
    onDismiss: () -> Unit,
    onAccept: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.VerifiedUser, contentDescription = null) },
        title = { Text("Enable ${feature.title}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(feature.shortSummary, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Minimal payload promise", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(feature.payloadDisclosure, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    "Active backend: ${backendMode.label}. You can turn this off or switch backends anytime in AI Kitchen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onAccept) { Text("Allow ${feature.title}") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep offline") }
        }
    )
}

/**
 * Phase 8: Ask Diary + Privacy-First AI Kitchen (3-way backend: On-Device, BYOK Keystore API, Zero-API Chat Handoff).
 */
@Composable
fun AskDiaryScreen(
    vm: NouriViewModel,
    trackCalories: Boolean,
    onOpenBoard: () -> Unit = {},
    onOpenPlaces: () -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diaryPrefs = remember { context.getSharedPreferences("diary_prefs", Context.MODE_PRIVATE) }
    val consentStore = remember { AiConsentStore(diaryPrefs) }

    val moments by vm.moments.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val companions by vm.companions.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0=Ask Diary, 1=Read & Here Again, 2=AI Kitchen & Privacy
    var backendMode by remember { mutableStateOf(consentStore.backendMode()) }
    var byokProvider by remember { mutableStateOf(consentStore.byokProvider()) }
    var consentRevision by remember { mutableIntStateOf(0) }
    var pendingConsent by remember { mutableStateOf<Pair<AiFeature, () -> Unit>?>(null) }

    fun requireConsent(feature: AiFeature, action: () -> Unit) {
        if (consentStore.hasConsent(feature)) action()
        else pendingConsent = feature to action
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp)) },
                label = { Text("Ask Diary") }
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = { Icon(Icons.Default.RestaurantMenu, null, Modifier.size(16.dp)) },
                label = { Text("Read & Here Again") }
            )
            FilterChip(
                selected = activeTab == 2,
                onClick = { activeTab = 2 },
                leadingIcon = { Icon(Icons.Default.Shield, null, Modifier.size(16.dp)) },
                label = { Text("AI Kitchen & Privacy") }
            )
        }

        when (activeTab) {
            0 -> AskDiaryChatTab(
                moments = moments,
                places = places,
                companions = companions,
                backendMode = backendMode,
                byokProvider = byokProvider,
                onRequireConsent = { action -> requireConsent(AiFeature.ASK_DIARY, action) },
                onTapCard = { card ->
                    when (card.type) {
                        AskResultCardType.PLACE -> onOpenPlaces()
                        AskResultCardType.DISH, AskResultCardType.MOMENT -> onOpenBoard()
                    }
                },
                onShowMessage = onShowMessage
            )
            1 -> ReadAndHereAgainTab(
                vm = vm,
                moments = moments,
                places = places,
                trackCalories = trackCalories,
                backendMode = backendMode,
                byokProvider = byokProvider,
                onRequireReadConsent = { action -> requireConsent(AiFeature.READ_TABLE, action) },
                onRequireHereAgainConsent = { action -> requireConsent(AiFeature.HERE_AGAIN, action) },
                onShowMessage = onShowMessage
            )
            else -> AiKitchenSettingsTab(
                consentStore = consentStore,
                consentRevision = consentRevision,
                backendMode = backendMode,
                byokProvider = byokProvider,
                onBackendChange = { next ->
                    backendMode = next
                    consentStore.setBackendMode(next)
                    onShowMessage("AI Kitchen mode: ${next.label}")
                },
                onProviderChange = { next ->
                    byokProvider = next
                    consentStore.setByokProvider(next)
                },
                onToggleFeature = { feature, enabled ->
                    consentStore.setConsent(feature, enabled)
                    consentRevision++
                },
                onRevokeAll = {
                    consentStore.revokeAll()
                    consentRevision++
                    onShowMessage("All AI consents revoked. Everything runs offline.")
                },
                onShowMessage = onShowMessage
            )
        }
    }

    pendingConsent?.let { (feature, action) ->
        AiConsentDialog(
            feature = feature,
            backendMode = backendMode,
            onDismiss = { pendingConsent = null },
            onAccept = {
                consentStore.setConsent(feature, true)
                consentRevision++
                pendingConsent = null
                scope.launch { action() }
            }
        )
    }
}

@Composable
private fun AskDiaryChatTab(
    moments: List<MomentFull>,
    places: List<PlaceEntity>,
    companions: List<CompanionEntity>,
    backendMode: AiBackendMode,
    byokProvider: ByokProvider,
    onRequireConsent: (() -> Unit) -> Unit,
    onTapCard: (AskResultCard) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prompts = remember(moments, places, companions) {
        AiKitchenEngine.suggestedAskPrompts(moments, places, companions)
    }

    var question by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<List<AskDiaryResult>>(emptyList()) }
    var handoffPrompt by remember { mutableStateOf<String?>(null) }

    fun submitQuestion(qText: String) {
        val clean = qText.trim()
        if (clean.isBlank()) return
        onRequireConsent {
            scope.launch {
                busy = true
                try {
                    val localResult = AiKitchenEngine.askDiaryOnDevice(clean, moments, places, companions)
                    val finalResult = when (backendMode) {
                        AiBackendMode.ON_DEVICE -> localResult
                        AiBackendMode.BYOK_API -> {
                            val key = SecureKeyVault.loadApiKey(context, byokProvider)
                            if (key.isNullOrBlank()) {
                                onShowMessage("No ${byokProvider.label} key saved — answered on-device instead.")
                                localResult
                            } else {
                                val filtered = AiKitchenEngine.preFilterMomentsForQuestion(clean, moments)
                                val prompt = AiKitchenEngine.buildAskDiaryPrompt(clean, filtered)
                                val resp = ByokAiClient.callTextOrCutouts(byokProvider, key, prompt)
                                resp.fold(
                                    onSuccess = { text ->
                                        localResult.copy(answerText = text, sourceLabel = byokProvider.label)
                                    },
                                    onFailure = {
                                        onShowMessage("BYOK unreachable — answered locally instead.")
                                        localResult
                                    }
                                )
                            }
                        }
                        AiBackendMode.CHAT_HANDOFF -> {
                            val filtered = AiKitchenEngine.preFilterMomentsForQuestion(clean, moments)
                            handoffPrompt = AiKitchenEngine.buildAskDiaryPrompt(clean, filtered)
                            localResult.copy(sourceLabel = "On-device preview + Chat Handoff ready")
                        }
                    }
                    history = listOf(finalResult) + history
                    question = ""
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // Input bar
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("Ask your diary (dishes, weekdays, spend, people)…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilledIconButton(
                enabled = question.isNotBlank() && !busy,
                onClick = { submitQuestion(question) }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask")
            }
        }

        // Local suggested prompt chips
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            prompts.forEach { suggestion ->
                AssistChip(
                    onClick = { submitQuestion(suggestion) },
                    label = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }

        // Optional Zero-API Chat Handoff banner
        handoffPrompt?.let { promptText ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Zero-API Chat Handoff prompt ready", fontWeight = FontWeight.Bold)
                    Text(
                        "Only pre-filtered matching rows are included (no photos or GPS).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Nouri Ask Diary prompt", promptText))
                            onShowMessage("Minimal prompt copied! Paste into ChatGPT, Gemini, or Claude.")
                        }) { Text("Copy prompt") }
                        OutlinedButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://chatgpt.com/".toUri())) }
                        }) { Text("Open AI chat") }
                        TextButton(onClick = { handoffPrompt = null }) { Text("Hide") }
                    }
                }
            }
        }

        // Conversation feed
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Ask Diary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Knows weekdays, meal times, companions, ratings, and multi-currency prices. Pre-filters locally first so your full diary stays private.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "Mode: ${backendMode.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            items(history) { entry ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("“${entry.question}”", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(entry.answerText, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${entry.sourceLabel} · ${entry.matchedRowCount} matched ${if (entry.matchedRowCount == 1) "table" else "tables"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (entry.cards.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                entry.cards.forEach { card ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth().clickable { onTapCard(card) }
                                    ) {
                                        Row(
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(card.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(card.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (card.badge.isNotBlank()) {
                                                Text(card.badge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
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
private fun ReadAndHereAgainTab(
    vm: NouriViewModel,
    moments: List<MomentFull>,
    places: List<PlaceEntity>,
    trackCalories: Boolean,
    backendMode: AiBackendMode,
    byokProvider: ByokProvider,
    onRequireReadConsent: (() -> Unit) -> Unit,
    onRequireHereAgainConsent: (() -> Unit) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var readingMomentId by remember { mutableStateOf<Long?>(null) }
    var fixingTarget by remember { mutableStateOf<Pair<MomentFull, DishSaveFull>?>(null) }
    var chatHandoffReadMoment by remember { mutableStateOf<MomentFull?>(null) }
    var chatHandoffPaste by remember { mutableStateOf("") }

    fun runReadForMoment(moment: MomentFull, targetDishId: Long? = null, fixHint: String? = null) {
        onRequireReadConsent {
            if (backendMode == AiBackendMode.CHAT_HANDOFF && fixHint == null) {
                chatHandoffReadMoment = moment
                chatHandoffPaste = ""
                return@onRequireReadConsent
            }
            scope.launch {
                readingMomentId = moment.moment.id
                try {
                    val results = when (backendMode) {
                        AiBackendMode.BYOK_API -> {
                            val key = SecureKeyVault.loadApiKey(context, byokProvider)
                            if (key.isNullOrBlank()) {
                                onShowMessage("No ${byokProvider.label} key saved — ran On-Device Read instead.")
                                AiKitchenEngine.readTableOnDevice(moment, moments, trackCalories, targetDishId, fixHint)
                            } else {
                                val payload = AiKitchenEngine.buildMinimalReadPayload(
                                    moment = moment,
                                    allMoments = moments,
                                    mediaVault = vm.mediaVault,
                                    trackCalories = trackCalories,
                                    targetDishIds = targetDishId?.let { listOf(it) },
                                    userFixHint = fixHint
                                )
                                val prompt = AiKitchenEngine.buildReadTablePrompt(payload)
                                val resp = ByokAiClient.callTextOrCutouts(
                                    provider = byokProvider,
                                    apiKey = key,
                                    prompt = prompt,
                                    cutoutBase64Images = payload.cutoutBase64ByDishId.values.toList()
                                )
                                resp.fold(
                                    onSuccess = { raw ->
                                        val parsed = runCatching {
                                            AiKitchenEngine.parseReadTableJson(raw, payload.dishIds, trackCalories, byokProvider.label)
                                        }.getOrDefault(emptyList())
                                        parsed.ifEmpty { AiKitchenEngine.readTableOnDevice(moment, moments, trackCalories, targetDishId, fixHint) }
                                    },
                                    onFailure = {
                                        onShowMessage("BYOK call failed — fell back to On-Device Read.")
                                        AiKitchenEngine.readTableOnDevice(moment, moments, trackCalories, targetDishId, fixHint)
                                    }
                                )
                            }
                        }
                        else -> AiKitchenEngine.readTableOnDevice(moment, moments, trackCalories, targetDishId, fixHint)
                    }
                    vm.applyReadTableResults(moment, results, trackCalories) {
                        onShowMessage("Read ${results.size} ${if (results.size == 1) "dish" else "dishes"} (your typed names stayed untouched)")
                    }
                } finally {
                    readingMomentId = null
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Read the Table", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Async naming, cuisine, 3 tags, and optional ~kcal. Never overwrites a name you typed — suggestions appear as tappable chips.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (moments.isEmpty()) {
            item { Text("Snap a table first to try Read the Table.", style = MaterialTheme.typography.bodyMedium) }
        }
        items(moments.take(10), key = { "read_${it.moment.id}" }) { m ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.place?.name ?: m.moment.mealType, fontWeight = FontWeight.Bold)
                            Text("${m.moment.date} · ${m.dishes.size} saves", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            enabled = readingMomentId != m.moment.id,
                            onClick = { runReadForMoment(m) }
                        ) {
                            Text(if (readingMomentId == m.moment.id) "Reading…" else "Read table")
                        }
                    }
                    m.dishes.forEach { df ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(df.dish.name.ifBlank { "Unnamed save" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                val hint = buildList {
                                    df.dish.aiSuggestedName?.let { add("AI idea: $it") }
                                    if (df.dish.cuisine.isNotBlank()) add(df.dish.cuisine)
                                    if (trackCalories && df.dish.calories != null) add("~${df.dish.calories} kcal")
                                }.joinToString(" · ")
                                if (hint.isNotBlank()) {
                                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            TextButton(onClick = { fixingTarget = m to df }) { Text("Fix a Read") }
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Text("Here Again (Place Notes Summary)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "One-line reminder distilled from your own past notes at each spot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val visitedPlaces = places.filter { it.status == PlaceStatus.VISITED }
        items(visitedPlaces.take(10), key = { "here_${it.id}" }) { place ->
            val placeMoments = remember(place.id, moments) { moments.filter { it.moment.placeId == place.id } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(place.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = {
                            onRequireHereAgainConsent {
                                scope.launch {
                                    val localLine = AiKitchenEngine.distillHereAgainOnDevice(place, placeMoments)
                                    val finalLine = if (backendMode == AiBackendMode.BYOK_API) {
                                        val key = SecureKeyVault.loadApiKey(context, byokProvider)
                                        if (!key.isNullOrBlank()) {
                                            ByokAiClient.callTextOrCutouts(
                                                byokProvider,
                                                key,
                                                AiKitchenEngine.buildHereAgainPrompt(place, placeMoments)
                                            ).getOrDefault(localLine).take(140)
                                        } else localLine
                                    } else localLine
                                    vm.updatePlaceHereAgainSummary(place.id, finalLine) {
                                        onShowMessage("Saved Here Again summary for ${place.name}")
                                    }
                                }
                            }
                        }) { Text(if (place.hereAgainSummary.isNullOrBlank()) "Distill" else "Refresh") }
                    }
                    place.hereAgainSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                        Text("“$summary”", style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
                    }
                }
            }
        }
    }

    fixingTarget?.let { (moment, dishFull) ->
        var userWords by remember(dishFull.dish.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { fixingTarget = null },
            title = { Text("Fix a Read") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tell Nouri what this dish actually is — your words lead the re-read.")
                    OutlinedTextField(
                        value = userWords,
                        onValueChange = { userWords = it },
                        label = { Text("e.g., Chicken katsu curry") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = userWords.isNotBlank(),
                    onClick = {
                        val hint = userWords.trim()
                        fixingTarget = null
                        runReadForMoment(moment, targetDishId = dishFull.dish.id, fixHint = hint)
                    }
                ) { Text("Re-read dish") }
            },
            dismissButton = { TextButton(onClick = { fixingTarget = null }) { Text("Cancel") } }
        )
    }

    chatHandoffReadMoment?.let { moment ->
        val payload = remember(moment.moment.id) {
            AiKitchenEngine.buildMinimalReadPayload(moment, moments, vm.mediaVault, trackCalories)
        }
        val prompt = remember(payload) { AiKitchenEngine.buildReadTablePrompt(payload) }
        AlertDialog(
            onDismissRequest = { chatHandoffReadMoment = null },
            title = { Text("Zero-API Read the Table Handoff") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Copy this minimal prompt into ChatGPT, Gemini, or Claude with your dish cutouts, then paste the JSON reply below (\$0 API cost).", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Nouri Read the Table prompt", prompt))
                        onShowMessage("Read the Table prompt copied")
                    }, modifier = Modifier.fillMaxWidth()) { Text("Copy minimal Read prompt") }
                    OutlinedTextField(
                        value = chatHandoffPaste,
                        onValueChange = { chatHandoffPaste = it },
                        label = { Text("Paste JSON reply") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = chatHandoffPaste.isNotBlank(),
                    onClick = {
                        val parsed = runCatching {
                            AiKitchenEngine.parseReadTableJson(chatHandoffPaste, payload.dishIds, trackCalories, "Chat Handoff")
                        }.getOrDefault(emptyList())
                        if (parsed.isEmpty()) {
                            onShowMessage("Couldn't find dishes JSON in that reply.")
                        } else {
                            vm.applyReadTableResults(moment, parsed, trackCalories) {
                                onShowMessage("Applied ${parsed.size} dish reads from Chat Handoff")
                                chatHandoffReadMoment = null
                            }
                        }
                    }
                ) { Text("Apply JSON") }
            },
            dismissButton = { TextButton(onClick = { chatHandoffReadMoment = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AiKitchenSettingsTab(
    consentStore: AiConsentStore,
    consentRevision: Int,
    backendMode: AiBackendMode,
    byokProvider: ByokProvider,
    onBackendChange: (AiBackendMode) -> Unit,
    onProviderChange: (ByokProvider) -> Unit,
    onToggleFeature: (AiFeature, Boolean) -> Unit,
    onRevokeAll: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var apiKeyInput by remember(byokProvider) { mutableStateOf("") }
    var hasStoredKey by remember(byokProvider) { mutableStateOf(SecureKeyVault.hasApiKey(context, byokProvider)) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("3-Way AI Backend (Nouri's Edge)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        AiBackendMode.entries.forEach { mode ->
            val selected = mode == backendMode
            Card(
                onClick = { onBackendChange(mode) },
                border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = selected, onClick = { onBackendChange(mode) })
                    Column(Modifier.weight(1f)) {
                        Text(mode.label, fontWeight = FontWeight.Bold)
                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (backendMode == AiBackendMode.BYOK_API) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("BYOK Direct API (Android Keystore AES-256-GCM)", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ByokProvider.entries.forEach { p ->
                            FilterChip(
                                selected = p == byokProvider,
                                onClick = { onProviderChange(p) },
                                label = { Text(p.label) }
                            )
                        }
                    }
                    Text(
                        if (hasStoredKey) "Encrypted ${byokProvider.label} key stored in Android Keystore."
                        else "No ${byokProvider.label} key stored yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasStoredKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Paste ${byokProvider.label} API key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = apiKeyInput.isNotBlank(),
                            onClick = {
                                val ok = SecureKeyVault.saveApiKey(context, byokProvider, apiKeyInput)
                                hasStoredKey = SecureKeyVault.hasApiKey(context, byokProvider)
                                apiKeyInput = ""
                                onShowMessage(if (ok) "Encrypted key saved in Keystore" else "Could not encrypt key on this device")
                            }
                        ) { Text("Encrypt & save") }
                        if (hasStoredKey) {
                            OutlinedButton(onClick = {
                                SecureKeyVault.saveApiKey(context, byokProvider, "")
                                hasStoredKey = false
                                onShowMessage("${byokProvider.label} key removed")
                            }) { Text("Remove key") }
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text("Per-Feature Privacy Consent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Every AI feature starts OFF by default. No full table photo, face, or GPS location is ever sent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // Use consentRevision so Compose recomposes switches cleanly after revokeAll
        key(consentRevision) {
            AiFeature.entries.forEach { feature ->
                val granted = consentStore.hasConsent(feature)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(feature.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Switch(checked = granted, onCheckedChange = { onToggleFeature(feature, it) })
                        }
                        Text(feature.payloadDisclosure, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        OutlinedButton(onClick = onRevokeAll, modifier = Modifier.fillMaxWidth()) {
            Text("Revoke all AI consents")
        }
        Spacer(Modifier.height(24.dp))
    }
}
