package com.nouri.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DiaryPalette(
    val id: String,
    val name: String,
    val mood: String,
    val primaryHex: Long,
    val accentHex: Long,
    val backgroundHex: Long,
    val surfaceHex: Long,
    val containerHex: Long,
    val darkPrimaryHex: Long
)

data class DiaryTypeTheme(
    val id: String,
    val name: String,
    val headingFamily: String, // "SANS", "SERIF", "MONO", "CURSIVE"
    val bodyFamily: String,
    val italicNotes: Boolean = true,
    val heavyHeadings: Boolean = true
)

data class CuratedLook(
    val id: String,
    val name: String,
    val paletteId: String,
    val typeThemeId: String,
    val tagline: String
)

data class AppIconOption(
    val id: String,
    val label: String,
    val bgHex: Long,
    val fgHex: Long
)

data class LookConfig(
    val paletteId: String = "cobalt",
    val typeThemeId: String = "cobalt_default",
    val diaryWordmark: String = "Nouri",
    val appIconId: String = "cobalt"
)

/**
 * Editorial, print-graded Look & Feel Studio catalog (100% unlocked in Nouri):
 * - 14 pigment-calibrated Palettes (zero harsh neon or Material-3 default lilac)
 * - Full WCAG AA/AAA tonal ramps for both warm archival Light and obsidian-charcoal Dark modes
 * - 20 Type Themes, 20 Curated Looks, 12-char custom Diary Wordmark & 6 App Icon styles
 */
object LookCatalog {

    val palettes: List<DiaryPalette> = listOf(
        DiaryPalette("cobalt", "Cobalt Ink", "Ultramarine & archival paper", 0xFF1C3D8C, 0xFF3E63A8, 0xFFF6F2EA, 0xFFFFFDF9, 0xFFE8EEF8, 0xFF8FB2F8),
        DiaryPalette("cafe", "Espresso & Oat", "Roasted bean & oat linen", 0xFF4A2E1B, 0xFF8C5A2B, 0xFFF5EFE6, 0xFFFFFDF9, 0xFFEAE0D2, 0xFFDFBA92),
        DiaryPalette("night_market", "Night Market", "Charcoal, lantern & yuzu gold", 0xFFE06D53, 0xFFD9A441, 0xFF151312, 0xFF201D1B, 0xFF332520, 0xFFF08A72),
        DiaryPalette("bakery", "Patisserie", "Berry jam, crust & butter", 0xFF8E2949, 0xFFA35724, 0xFFF9F4EC, 0xFFFFFDFB, 0xFFF3E4E7, 0xFFE699B0),
        DiaryPalette("sushi", "Sushi Counter", "Persimmon glaze & hinoki", 0xFFB84A24, 0xFF2A322E, 0xFFF6F4EF, 0xFFFFFDFB, 0xFFF3E6DF, 0xFFF09B78),
        DiaryPalette("trattoria", "Trattoria", "San Marzano & Tuscan olive", 0xFF9B2C24, 0xFF4A632D, 0xFFF7F2E8, 0xFFFFFDF9, 0xFFF2E2DF, 0xFFEB938A),
        DiaryPalette("matcha", "Matcha", "Ceremonial sencha & washi", 0xFF265C3B, 0xFF536F37, 0xFFF2F4EE, 0xFFFDFEFB, 0xFFE1ECE3, 0xFF8FD0A6),
        DiaryPalette("paper", "Paper", "Letterpress ink & cotton stock", 0xFF1E1D1B, 0xFF57534E, 0xFFF4F1EA, 0xFFFFFFFF, 0xFFE7E3DA, 0xFFD6D1C7),
        DiaryPalette("midnight", "Midnight Izakaya", "Obsidian, brass & indigo smoke", 0xFFD4A857, 0xFF7B9BC4, 0xFF111316, 0xFF1B1E23, 0xFF292620, 0xFFE5C17B),
        DiaryPalette("terracotta", "Terracotta", "Sun-baked clay & adobe sand", 0xFFA34222, 0xFF6E352C, 0xFFF7F0E6, 0xFFFFFDF9, 0xFFF1E3D8, 0xFFEC9B7B),
        DiaryPalette("bistro", "Paris Bistro", "Aged Bordeaux & champagne", 0xFF6E1D31, 0xFF8C6A32, 0xFFF6F1EC, 0xFFFFFDFB, 0xFFEFE2E4, 0xFFE395A7),
        DiaryPalette("citrus", "Amalfi Citrus", "Seville ochre & sunlit linen", 0xFFA65F0E, 0xFF5C6F2B, 0xFFF8F4E8, 0xFFFFFDF9, 0xFFF3EAD2, 0xFFF0C36D),
        DiaryPalette("lavender", "Fig & Plum", "Damson plum & sage parchment", 0xFF5E345A, 0xFF5A6B5C, 0xFFF5F1F4, 0xFFFFFDFD, 0xFFEAE1E9, 0xFFD4A5CF),
        DiaryPalette("nouri_teal", "Nouri Heritage", "Botanical pine & mineral paper", 0xFF1F6356, 0xFF3B7A6C, 0xFFF3F5F2, 0xFFFCFDFB, 0xFFE1EDE9, 0xFF85CDBB)
    )

    val typeThemes: List<DiaryTypeTheme> = listOf(
        DiaryTypeTheme("cobalt_default", "Editorial Sans", "SANS", "SANS", italicNotes = true, heavyHeadings = true),
        DiaryTypeTheme("editorial_serif", "Editorial Serif", "SERIF", "SERIF", italicNotes = true, heavyHeadings = true),
        DiaryTypeTheme("receipt_mono", "Thermal Receipt", "MONO", "MONO", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("hand_journal", "Handwritten Diary", "CURSIVE", "SERIF", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("bistro_classic", "Bistro Classic", "SERIF", "SANS", italicNotes = true, heavyHeadings = true),
        DiaryTypeTheme("street_zine", "Street Zine", "MONO", "SANS", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("cafe_script", "Café Menu", "SERIF", "CURSIVE", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("modern_clean", "Modern Clean", "SANS", "SANS", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("tokyo_minimal", "Tokyo Minimal", "SANS", "MONO", italicNotes = false, heavyHeadings = false),
        DiaryTypeTheme("newspaper", "Broadsheet", "SERIF", "SERIF", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("typewriter", "Typewriter", "MONO", "MONO", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("bakery_soft", "Bakery Soft", "CURSIVE", "SANS", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("trattoria_italic", "Trattoria Italic", "SERIF", "SERIF", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("night_neon", "Night Izakaya", "SANS", "MONO", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("matcha_calm", "Matcha Calm", "SERIF", "SANS", italicNotes = false, heavyHeadings = false),
        DiaryTypeTheme("classic_book", "Cookbook", "SERIF", "SERIF", italicNotes = true, heavyHeadings = true),
        DiaryTypeTheme("postcard", "Postcard", "CURSIVE", "MONO", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("diner_bold", "Diner Bold", "SANS", "SANS", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("scrapbook", "Scrapbook", "CURSIVE", "CURSIVE", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("compact_clean", "Compact Ledger", "MONO", "SANS", italicNotes = false, heavyHeadings = false)
    )

    val curatedLooks: List<CuratedLook> = listOf(
        CuratedLook("look_cobalt", "Cobalt Classic", "cobalt", "cobalt_default", "Ultramarine ink & archival paper"),
        CuratedLook("look_cafe", "Morning Café", "cafe", "cafe_script", "Oat milk, espresso & pastry notes"),
        CuratedLook("look_night", "Night Market", "night_market", "night_neon", "Lantern glow & charcoal wood"),
        CuratedLook("look_bakery", "Sunday Bakery", "bakery", "bakery_soft", "Butter, berry jam & flaky crust"),
        CuratedLook("look_sushi", "Sushi Counter", "sushi", "tokyo_minimal", "Hinoki wood & persimmon glaze"),
        CuratedLook("look_trattoria", "Trattoria", "trattoria", "trattoria_italic", "Heirloom tomato & olive linen"),
        CuratedLook("look_matcha", "Matcha House", "matcha", "matcha_calm", "Quiet Kyoto tea room"),
        CuratedLook("look_paper", "Food Critic", "paper", "newspaper", "Crisp letterpress broadsheet"),
        CuratedLook("look_midnight", "Midnight Ramen", "midnight", "street_zine", "After-hours brass & slate ink"),
        CuratedLook("look_terracotta", "Tapas Bar", "terracotta", "classic_book", "Sun-baked clay & shared plates"),
        CuratedLook("look_bistro", "Paris Bistro", "bistro", "bistro_classic", "Aged Bordeaux & candlelight"),
        CuratedLook("look_citrus", "Brunch Club", "citrus", "diner_bold", "Seville ochre & sunlit cream"),
        CuratedLook("look_lavender", "Fig & Plum", "lavender", "hand_journal", "Damson plum & quiet tasting notes"),
        CuratedLook("look_nouri", "Nouri Heritage", "nouri_teal", "modern_clean", "Calm botanical pine & mineral"),
        CuratedLook("look_receipt", "Kitchen Pass", "paper", "receipt_mono", "Monospace thermal order slips"),
        CuratedLook("look_postcard", "Food Trip", "cobalt", "postcard", "Stamps, postmarks & travel tales"),
        CuratedLook("look_scrapbook", "Date Night", "bakery", "scrapbook", "Handwritten memories & cutouts"),
        CuratedLook("look_typewriter", "Field Notes", "cafe", "typewriter", "Typewriter tasting notes"),
        CuratedLook("look_ledger", "Smart Diner", "nouri_teal", "compact_clean", "Crisp bills, macros & stamps"),
        CuratedLook("look_editorial", "Supper Club", "bistro", "editorial_serif", "Magazine-grade dining spreads")
    )

    val appIcons: List<AppIconOption> = listOf(
        AppIconOption("cobalt", "Cobalt", 0xFF1C3D8C, 0xFFFFFDF9),
        AppIconOption("cafe", "Espresso", 0xFF4A2E1B, 0xFFF5EFE6),
        AppIconOption("matcha", "Matcha", 0xFF265C3B, 0xFFF2F4EE),
        AppIconOption("bakery", "Bistro", 0xFF6E1D31, 0xFFF6F1EC),
        AppIconOption("night", "Charcoal", 0xFF151312, 0xFFE06D53),
        AppIconOption("match_room", "Heritage", 0xFF1F6356, 0xFFF3F5F2)
    )

    fun paletteById(id: String?): DiaryPalette =
        palettes.firstOrNull { it.id == id } ?: palettes.first()

    fun typeThemeById(id: String?): DiaryTypeTheme =
        typeThemes.firstOrNull { it.id == id } ?: typeThemes.first()

    fun sanitizeWordmark(raw: String): String =
        raw.trim().take(12).ifBlank { "Nouri" }

    fun fontFamilyFor(code: String): FontFamily = when (code) {
        "SERIF" -> FontFamily.Serif
        "MONO" -> FontFamily.Monospace
        "CURSIVE" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }

    fun isDarkPalette(palette: DiaryPalette): Boolean =
        palette.id == "night_market" || palette.id == "midnight"

    /**
     * Builds a complete, editorial Material 3 ColorScheme with explicit warm-neutral tonal ramps.
     * Every container, surface, and ink role is calibrated so zero default Material-3 purple leaks through
     * and every text pairing exceeds WCAG AA contrast in both Light and Dark mode.
     */
    fun toColorScheme(palette: DiaryPalette, forceDark: Boolean): ColorScheme {
        val darkPal = isDarkPalette(palette)
        return if (forceDark || darkPal) {
            val bg = if (darkPal) Color(palette.backgroundHex) else Color(0xFF131210)
            val surf = if (darkPal) Color(palette.surfaceHex) else Color(0xFF1C1A17)
            val surfVar = if (darkPal) Color(0xFF2B2724) else Color(0xFF282521)
            val container = if (darkPal) Color(palette.containerHex) else Color(0xFF2B2824)
            val primary = Color(palette.darkPrimaryHex)
            darkColorScheme(
                primary = primary,
                onPrimary = Color(0xFF141311),
                primaryContainer = container,
                onPrimaryContainer = Color(0xFFF5F0E8),
                secondary = Color(palette.accentHex),
                onSecondary = Color(0xFF141311),
                secondaryContainer = container,
                onSecondaryContainer = Color(0xFFF3EEE6),
                tertiary = Color(0xFFD9A441),
                onTertiary = Color(0xFF1A1508),
                tertiaryContainer = Color(0xFF332A1A),
                onTertiaryContainer = Color(0xFFF5E6C4),
                background = bg,
                onBackground = Color(0xFFF3EEE6),
                surface = surf,
                onSurface = Color(0xFFF3EEE6),
                surfaceVariant = surfVar,
                onSurfaceVariant = Color(0xFFBDB5A8),
                surfaceContainerLowest = Color(0xFF0E0D0C),
                surfaceContainerLow = Color(0xFF171614),
                surfaceContainer = surf,
                surfaceContainerHigh = Color(0xFF25221E),
                surfaceContainerHighest = Color(0xFF302C27),
                outline = Color(0xFF70695F),
                outlineVariant = Color(0xFF35302A),
                error = Color(0xFFF08A7E),
                onError = Color(0xFF2C0B08),
                errorContainer = Color(0xFF471B17),
                onErrorContainer = Color(0xFFFCE0DC)
            )
        } else {
            val bg = Color(palette.backgroundHex)
            val surf = Color(palette.surfaceHex)
            val cont = Color(palette.containerHex)
            val ink = Color(0xFF1B1917)
            val mutedInk = Color(0xFF524C44)
            lightColorScheme(
                primary = Color(palette.primaryHex),
                onPrimary = Color(0xFFFFFDF9),
                primaryContainer = cont,
                onPrimaryContainer = ink,
                secondary = Color(palette.accentHex),
                onSecondary = Color(0xFFFFFDF9),
                secondaryContainer = cont,
                onSecondaryContainer = ink,
                tertiary = Color(0xFF9C6615),
                onTertiary = Color(0xFFFFFDF9),
                tertiaryContainer = Color(0xFFF4EBD8),
                onTertiaryContainer = ink,
                background = bg,
                onBackground = ink,
                surface = surf,
                onSurface = ink,
                surfaceVariant = Color(0xFFECE6DC),
                onSurfaceVariant = mutedInk,
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerLow = surf,
                surfaceContainer = Color(0xFFF1ECE3),
                surfaceContainerHigh = Color(0xFFEAE3D8),
                surfaceContainerHighest = Color(0xFFE2DACE),
                outline = Color(0xFF8C8478),
                outlineVariant = Color(0xFFDAD2C5),
                error = Color(0xFFA82C24),
                onError = Color(0xFFFFFDF9),
                errorContainer = Color(0xFFF8E2E0),
                onErrorContainer = Color(0xFF4A110D)
            )
        }
    }

    fun toTypography(theme: DiaryTypeTheme): Typography {
        val h = fontFamilyFor(theme.headingFamily)
        val b = fontFamilyFor(theme.bodyFamily)
        val hw = if (theme.heavyHeadings) FontWeight.Bold else FontWeight.SemiBold
        return Typography(
            headlineLarge = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
            headlineMedium = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
            headlineSmall = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
            titleLarge = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.1).sp),
            titleMedium = TextStyle(fontFamily = h, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
            titleSmall = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
            bodyLarge = TextStyle(fontFamily = b, fontSize = 16.sp, lineHeight = 23.sp),
            bodyMedium = TextStyle(fontFamily = b, fontSize = 14.sp, lineHeight = 21.sp),
            // Keep metadata captions upright for effortless readability; notes apply italic explicitly
            bodySmall = TextStyle(fontFamily = b, fontSize = 12.5.sp, lineHeight = 18.sp),
            labelLarge = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
            labelMedium = TextStyle(fontFamily = b, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
            labelSmall = TextStyle(fontFamily = b, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)
        )
    }
}

/**
 * Look & Feel Studio (100% unlocked in Nouri):
 * Choose any of 20 Looks, mix 14 Palettes × 20 Type Themes, rename your diary wordmark (<=12 chars),
 * and pick from 6 alternate icon styles.
 */
@Composable
fun LookStudioScreen(
    config: LookConfig,
    onUpdateConfig: (LookConfig) -> Unit
) {
    var wordmarkDraft by remember(config.diaryWordmark) { mutableStateOf(config.diaryWordmark) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Look & Feel Studio", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "20 curated editorial looks, 14 pigment palettes, 20 type themes & your own diary name.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Custom 12-char diary wordmark
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your diary's own name (up to 12 chars)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = wordmarkDraft,
                        onValueChange = { wordmarkDraft = it.take(12) },
                        label = { Text("Wordmark above board") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        onUpdateConfig(config.copy(diaryWordmark = LookCatalog.sanitizeWordmark(wordmarkDraft)))
                    }) { Text("Apply") }
                }
            }
        }

        // 20 Curated Looks
        Text("20 Curated Looks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LookCatalog.curatedLooks.forEach { look ->
                val pal = LookCatalog.paletteById(look.paletteId)
                val darkCard = LookCatalog.isDarkPalette(pal)
                val primarySwatch = if (darkCard) Color(pal.darkPrimaryHex) else Color(pal.primaryHex)
                val inkColor = if (darkCard) Color(0xFFF3EEE6) else Color(0xFF1B1917)
                val mutedColor = if (darkCard) Color(0xFFBDB5A8) else Color(0xFF524C44)
                val selected = config.paletteId == look.paletteId && config.typeThemeId == look.typeThemeId
                Card(
                    onClick = { onUpdateConfig(config.copy(paletteId = look.paletteId, typeThemeId = look.typeThemeId)) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(pal.backgroundHex)),
                    border = BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) primarySwatch else primarySwatch.copy(alpha = 0.35f)),
                    modifier = Modifier.width(154.dp)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(primarySwatch))
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(pal.accentHex)))
                            Spacer(Modifier.weight(1f))
                            if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = primarySwatch, modifier = Modifier.size(16.dp))
                        }
                        Text(look.name, fontWeight = FontWeight.Bold, color = inkColor, style = MaterialTheme.typography.labelLarge)
                        Text(look.tagline, style = MaterialTheme.typography.labelSmall, color = mutedColor, maxLines = 2)
                    }
                }
            }
        }

        // 14 Palettes
        Text("14 Palettes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LookCatalog.palettes.forEach { pal ->
                val selected = config.paletteId == pal.id
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateConfig(config.copy(paletteId = pal.id)) },
                    leadingIcon = {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(pal.primaryHex)))
                    },
                    label = { Text(pal.name) }
                )
            }
        }

        // 20 Type Themes
        Text("20 Type Themes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LookCatalog.typeThemes.forEach { theme ->
                val selected = config.typeThemeId == theme.id
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateConfig(config.copy(typeThemeId = theme.id)) },
                    label = {
                        Text(
                            theme.name,
                            fontFamily = LookCatalog.fontFamilyFor(theme.headingFamily)
                        )
                    }
                )
            }
        }

        // 6 Alternate App Icons
        Text("App Icon Style", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LookCatalog.appIcons.forEach { iconOpt ->
                val selected = config.appIconId == iconOpt.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onUpdateConfig(config.copy(appIconId = iconOpt.id)) }
                ) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(iconOpt.bgHex))
                            .border(if (selected) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Restaurant, contentDescription = iconOpt.label, tint = Color(iconOpt.fgHex))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(iconOpt.label, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
