package com.nouri.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/**
 * PlateDiary "Served" Full-Screen Tap-Through Month & Year Story Viewer:
 * 6 curated story pages (Cover, Dish of the Period, Regular & New Places,
 * Across the Table, Table Personality, and Letter from the Month/Year)
 * plus optional consent-gated AI Letter cached offline once generated.
 */
@Composable
fun ServedScreen(vm: NouriViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diaryPrefs = remember { context.getSharedPreferences("diary_prefs", Context.MODE_PRIVATE) }
    val consentStore = remember { AiConsentStore(diaryPrefs) }
    val moments by vm.moments.collectAsStateWithLifecycle()

    var yearMode by rememberSaveable { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var year by rememberSaveable { mutableIntStateOf(LocalDate.now().year) }
    var slideIndex by rememberSaveable { mutableIntStateOf(0) }

    val story = remember(moments, yearMode, month, year) {
        if (yearMode) ServedEngine.buildYearStory(moments, year)
        else ServedEngine.buildMonthStory(moments, month)
    }
    val periodKey = remember(yearMode, month, year) { if (yearMode) "Y_$year" else "M_$month" }
    var cachedAiLetter by remember(periodKey) { mutableStateOf(consentStore.cachedServedLetter(periodKey)) }
    var writingAiLetter by remember { mutableStateOf(false) }
    var showLetterConsent by remember { mutableStateOf(false) }

    fun generateAiLetter() {
        scope.launch {
            writingAiLetter = true
            try {
                val localLetter = AiKitchenEngine.composeServedAiLetterOnDevice(story)
                val finalLetter = if (consentStore.backendMode() == AiBackendMode.BYOK_API) {
                    val provider = consentStore.byokProvider()
                    val key = SecureKeyVault.loadApiKey(context, provider)
                    if (!key.isNullOrBlank()) {
                        ByokAiClient.callTextOrCutouts(provider, key, AiKitchenEngine.buildServedLetterPrompt(story))
                            .getOrDefault(localLetter)
                    } else localLetter
                } else localLetter
                consentStore.saveServedLetter(periodKey, finalLetter)
                cachedAiLetter = finalLetter
            } finally {
                writingAiLetter = false
            }
        }
    }

    val slideCount = 6
    val slideColors = listOf(
        Color(0xFF1C3D8C), // Ultramarine Ink
        Color(0xFF1F5A4E), // Botanical Pine
        Color(0xFF6B3F22), // Roasted Espresso
        Color(0xFF6E1D31), // Aged Bordeaux
        Color(0xFF34456E), // Midnight Slate
        Color(0xFF1C1A17)  // Obsidian Charcoal
    )
    val bg = slideColors[slideIndex.coerceIn(0, slideCount - 1)]

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Month / Year period picker
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !yearMode, onClick = { yearMode = false; slideIndex = 0 }, label = { Text("Month") })
                FilterChip(selected = yearMode, onClick = { yearMode = true; slideIndex = 0 }, label = { Text("Year") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (yearMode) year -= 1 else month = month.minusMonths(1)
                    slideIndex = 0
                }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous") }
                Text(story.periodLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                IconButton(onClick = {
                    if (yearMode) year += 1 else month = month.plusMonths(1)
                    slideIndex = 0
                }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next") }
            }
        }

        // Story Card Viewport
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = bg,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top segmented progress bar
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until slideCount) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (i <= slideIndex) Color.White else Color.White.copy(alpha = 0.28f))
                        )
                    }
                }

                // Story Slide Body
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    when (slideIndex) {
                        0 -> {
                            Text("SERVED", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Your ${story.periodLabel},\nserved.",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(18.dp))
                            Text(
                                "${story.totalSaves} saves · ${story.totalTables} tables · ${story.uniqueCities.coerceAtLeast(story.uniquePlaces)} spots",
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        1 -> {
                            Text(
                                if (yearMode) "DISH OF THE YEAR" else "DISH OF THE MONTH",
                                color = Color.White.copy(alpha = 0.75f),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(Modifier.height(14.dp))
                            story.heroDish?.let { hd ->
                                val f = vm.mediaVault.resolve(hd.cutoutPath ?: hd.thumbnailPath)
                                if (f != null && f.exists()) {
                                    AsyncImage(model = f, contentDescription = hd.name, modifier = Modifier.size(156.dp))
                                    Spacer(Modifier.height(12.dp))
                                }
                            }
                            Text(
                                story.dishOfPeriod?.first ?: "Waiting for your first dish",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            story.dishOfPeriod?.let { (_, count) ->
                                Text("Eaten ${count}×", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        2 -> {
                            Text("YOUR REGULAR & NEW PLACES", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                story.regularPlace?.first ?: "No regular spot yet",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            story.regularPlace?.let { (_, visits) ->
                                Text("$visits visits", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium)
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "${story.newPlacesCount} brand-new ${if (story.newPlacesCount == 1) "place" else "places"} discovered",
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        3 -> {
                            Text("ACROSS THE TABLE", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                story.topCompanion?.first ?: "Solo dining era",
                                color = Color.White,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            story.topCompanion?.let { (_, count) ->
                                Text("Shared $count tables together", color = Color.White.copy(alpha = 0.85f))
                            }
                            story.biggestNight?.let { bn ->
                                Spacer(Modifier.height(18.dp))
                                Text(
                                    "Biggest night: ${bn.dishes.size} saves at ${bn.place?.name ?: bn.moment.mealType} (${bn.moment.date})",
                                    color = Color.White.copy(alpha = 0.9f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        4 -> {
                            Text("YOUR TABLE PERSONALITY", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                story.personalityTitle,
                                color = Color.White,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                story.personalityBlurb,
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            Text("A LETTER FROM ${story.periodLabel.uppercase()}", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(16.dp))
                            Text(
                                cachedAiLetter ?: story.letter,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontStyle = FontStyle.Italic,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(
                                enabled = !writingAiLetter,
                                onClick = {
                                    if (consentStore.hasConsent(AiFeature.SERVED_LETTER)) generateAiLetter()
                                    else showLetterConsent = true
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Text(
                                    when {
                                        writingAiLetter -> "Writing letter…"
                                        cachedAiLetter != null -> "Rewrite AI letter (cached offline)"
                                        else -> "Write AI Kitchen letter"
                                    }
                                )
                            }
                        }
                    }
                }

                // Story navigation buttons
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(
                        enabled = slideIndex > 0,
                        onClick = { slideIndex-- },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) { Text("Previous") }
                    Text("${slideIndex + 1} / $slideCount", color = Color.White.copy(alpha = 0.75f), modifier = Modifier.align(Alignment.CenterVertically))
                    TextButton(
                        onClick = { slideIndex = if (slideIndex < slideCount - 1) slideIndex + 1 else 0 },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) { Text(if (slideIndex < slideCount - 1) "Next page" else "Replay") }
                }
            }
        }
    }

    if (showLetterConsent) {
        AiConsentDialog(
            feature = AiFeature.SERVED_LETTER,
            backendMode = consentStore.backendMode(),
            onDismiss = { showLetterConsent = false },
            onAccept = {
                consentStore.setConsent(AiFeature.SERVED_LETTER, true)
                showLetterConsent = false
                generateAiLetter()
            }
        )
    }
}
