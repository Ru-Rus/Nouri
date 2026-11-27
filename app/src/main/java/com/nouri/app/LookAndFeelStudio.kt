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
import androidx.compose.ui.text.font.FontStyle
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
 * PlateDiary Look & Feel Studio catalog (100% unlocked in Nouri):
 * - 14 mix-and-match Palettes
 * - 20 Type Themes
 * - 20 Curated Looks
 * - Custom 12-character Diary Wordmark
 * - 6 Alternate App Icons (+ Match My Room)
 */
object LookCatalog {

    val palettes: List<DiaryPalette> = listOf(
        DiaryPalette("cobalt", "Cobalt", "Default crisp diary", 0xFF1F4ED8, 0xFF3B82F6, 0xFFFAF8F3, 0xFFFFFFFF, 0xFFEEF2FF, 0xFF8EB4FF),
        DiaryPalette("cafe", "Café", "Oat, espresso & cream", 0xFF5C3A21, 0xFFA16207, 0xFFF6EFE6, 0xFFFFFCF7, 0xFFEDE0D4, 0xFFDDB892),
        DiaryPalette("night_market", "Night Market", "Ink, hot pink & lime", 0xFFDB2777, 0xFF84CC16, 0xFF18181B, 0xFF27272A, 0xFF3F1D38, 0xFFF472B6),
        DiaryPalette("bakery", "Bakery", "Butter, blush & crust", 0xFFBE185D, 0xFFB45309, 0xFFFFFBEB, 0xFFFFFFFF, 0xFFFCE7F3, 0xFFF9A8D4),
        DiaryPalette("sushi", "Sushi Counter", "Rice white, nori & salmon", 0xFFEA580C, 0xFF1E293B, 0xFFFAFAF9, 0xFFFFFFFF, 0xFFFFEDD5, 0xFFFDBA74),
        DiaryPalette("trattoria", "Trattoria", "Tomato, olive & linen", 0xFFB91C1C, 0xFF4D7C0F, 0xFFFBF7EE, 0xFFFFFFFF, 0xFFFEE2E2, 0xFFFCA5A5),
        DiaryPalette("matcha", "Matcha", "Ceremonial green & cream", 0xFF15803D, 0xFF4D7C0F, 0xFFF2F7F0, 0xFFFFFFFF, 0xFFDCFCE7, 0xFF86EFAC),
        DiaryPalette("paper", "Paper", "Minimalist editorial ink", 0xFF0F172A, 0xFF475569, 0xFFF8FAFC, 0xFFFFFFFF, 0xFFE2E8F0, 0xFFCBD5E1),
        DiaryPalette("midnight", "Midnight", "Late-night indigo", 0xFF4F46E5, 0xFF38BDF8, 0xFF0F172A, 0xFF1E293B, 0xFF312E81, 0xFFA5B4FC),
        DiaryPalette("terracotta", "Terracotta", "Clay, fig & warm sand", 0xFFC2410C, 0xFF9A3412, 0xFFFDF6EC, 0xFFFFFFFF, 0xFFFFEDD5, 0xFFFDBA74),
        DiaryPalette("bistro", "Bistro", "Burgundy & champagne", 0xFF881337, 0xFF9F1239, 0xFFFDF2F4, 0xFFFFFFFF, 0xFFFFE4E6, 0xFFFDA4AF),
        DiaryPalette("citrus", "Citrus", "Tangerine & lemon zest", 0xFFD97706, 0xFFEAB308, 0xFFFFFDF0, 0xFFFFFFFF, 0xFFFEF3C7, 0xFFFCD34D),
        DiaryPalette("lavender", "Lavender", "Plum & soft mist", 0xFF7C3AED, 0xFFA855F7, 0xFFF5F3FF, 0xFFFFFFFF, 0xFFEDE9FE, 0xFFC4B5FD),
        DiaryPalette("nouri_teal", "Nouri Teal", "Original Nouri heritage", 0xFF297D6B, 0xFF0F766E, 0xFFF7F8F5, 0xFFFFFFFF, 0xFFE6F4F0, 0xFF8DD5BE)
    )

    val typeThemes: List<DiaryTypeTheme> = listOf(
        DiaryTypeTheme("cobalt_default", "Rounded + Hand", "SANS", "SANS", italicNotes = true, heavyHeadings = true),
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
        DiaryTypeTheme("night_neon", "Night Neon", "SANS", "MONO", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("matcha_calm", "Matcha Calm", "SERIF", "SANS", italicNotes = false, heavyHeadings = false),
        DiaryTypeTheme("classic_book", "Cookbook", "SERIF", "SERIF", italicNotes = true, heavyHeadings = true),
        DiaryTypeTheme("postcard", "Postcard", "CURSIVE", "MONO", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("diner_bold", "Diner Bold", "SANS", "SANS", italicNotes = false, heavyHeadings = true),
        DiaryTypeTheme("scrapbook", "Scrapbook", "CURSIVE", "CURSIVE", italicNotes = true, heavyHeadings = false),
        DiaryTypeTheme("compact_clean", "Compact Ledger", "MONO", "SANS", italicNotes = false, heavyHeadings = false)
    )

    val curatedLooks: List<CuratedLook> = listOf(
        CuratedLook("look_cobalt", "Cobalt Classic", "cobalt", "cobalt_default", "Signature cobalt & warm paper"),
        CuratedLook("look_cafe", "Morning Café", "cafe", "cafe_script", "Oat milk, espresso & pastry notes"),
        CuratedLook("look_night", "Night Market", "night_market", "night_neon", "Street stalls & neon late nights"),
        CuratedLook("look_bakery", "Sunday Bakery", "bakery", "bakery_soft", "Butter, blush & flaky croissants"),
        CuratedLook("look_sushi", "Sushi Counter", "sushi", "tokyo_minimal", "Clean rice white & salmon"),
        CuratedLook("look_trattoria", "Trattoria", "trattoria", "trattoria_italic", "Long Italian dinners & red wine"),
        CuratedLook("look_matcha", "Matcha House", "matcha", "matcha_calm", "Quiet Kyoto tea room"),
        CuratedLook("look_paper", "Food Critic", "paper", "newspaper", "Crisp editorial newsprint"),
        CuratedLook("look_midnight", "Midnight Ramen", "midnight", "street_zine", "After-hours broth & city glow"),
        CuratedLook("look_terracotta", "Tapas Bar", "terracotta", "classic_book", "Warm clay & shared small plates"),
        CuratedLook("look_bistro", "Paris Bistro", "bistro", "bistro_classic", "Burgundy linen & candlelight"),
        CuratedLook("look_citrus", "Brunch Club", "citrus", "diner_bold", "Sunny mimosas & pancake stacks"),
        CuratedLook("look_lavender", "Dessert Diary", "lavender", "hand_journal", "Sweet notes & dreamy palettes"),
        CuratedLook("look_nouri", "Nouri Original", "nouri_teal", "modern_clean", "Classic calm Nouri teal"),
        CuratedLook("look_receipt", "Kitchen Pass", "paper", "receipt_mono", "Monospace thermal order slips"),
        CuratedLook("look_postcard", "Food Trip", "cobalt", "postcard", "Stamps, postmarks & travel tales"),
        CuratedLook("look_scrapbook", "Date Night", "bakery", "scrapbook", "Handwritten memories & cutouts"),
        CuratedLook("look_typewriter", "Field Notes", "cafe", "typewriter", "Typewriter tasting notes"),
        CuratedLook("look_ledger", "Smart Diner", "nouri_teal", "compact_clean", "Crisp bills, macros & stamps"),
        CuratedLook("look_editorial", "Supper Club", "bistro", "editorial_serif", "Magazine-grade dining spreads")
    )

    val appIcons: List<AppIconOption> = listOf(
        AppIconOption("cobalt", "Cobalt", 0xFF1F4ED8, 0xFFFFFFFF),
        AppIconOption("cafe", "Café", 0xFF5C3A21, 0xFFF6EFE6),
        AppIconOption("matcha", "Matcha", 0xFF15803D, 0xFFF2F7F0),
        AppIconOption("bakery", "Bakery", 0xFFBE185D, 0xFFFFFBEB),
        AppIconOption("night", "Night", 0xFF18181B, 0xFFEC4899),
        AppIconOption("match_room", "Match Room", 0xFF0F172A, 0xFF93C5FD)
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

    fun toColorScheme(palette: DiaryPalette, forceDark: Boolean): ColorScheme {
        val isDarkPalette = palette.id == "night_market" || palette.id == "midnight"
        return if (forceDark || isDarkPalette) {
            darkColorScheme(
                primary = Color(palette.darkPrimaryHex),
                secondary = Color(palette.accentHex),
                background = if (isDarkPalette) Color(palette.backgroundHex) else Color(0xFF12151C),
                surface = if (isDarkPalette) Color(palette.surfaceHex) else Color(0xFF191D27),
                secondaryContainer = if (isDarkPalette) Color(palette.containerHex) else Color(0xFF23293A)
            )
        } else {
            lightColorScheme(
                primary = Color(palette.primaryHex),
                secondary = Color(palette.accentHex),
                background = Color(palette.backgroundHex),
                surface = Color(palette.surfaceHex),
                secondaryContainer = Color(palette.containerHex)
            )
        }
    }

    fun toTypography(theme: DiaryTypeTheme): Typography {
        val h = fontFamilyFor(theme.headingFamily)
        val b = fontFamilyFor(theme.bodyFamily)
        val hw = if (theme.heavyHeadings) FontWeight.Bold else FontWeight.Medium
        return Typography(
            headlineSmall = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 24.sp, lineHeight = 30.sp),
            titleLarge = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 20.sp, lineHeight = 26.sp),
            titleMedium = TextStyle(fontFamily = h, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
            bodyLarge = TextStyle(fontFamily = b, fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = TextStyle(fontFamily = b, fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(
                fontFamily = b,
                fontStyle = if (theme.italicNotes) FontStyle.Italic else FontStyle.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp
            ),
            labelLarge = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
            labelMedium = TextStyle(fontFamily = b, fontWeight = FontWeight.Medium, fontSize = 12.sp),
            labelSmall = TextStyle(fontFamily = b, fontSize = 11.sp)
        )
    }
}

/**
 * PlateDiary Look & Feel Studio (100% unlocked in Nouri):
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
                "20 Looks, 14 palettes, 20 type themes & custom diary name — every style unlocked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Custom 12-char diary wordmark
        Card(Modifier.fillMaxWidth()) {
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
                val selected = config.paletteId == look.paletteId && config.typeThemeId == look.typeThemeId
                Card(
                    onClick = { onUpdateConfig(config.copy(paletteId = look.paletteId, typeThemeId = look.typeThemeId)) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(pal.backgroundHex)),
                    border = BorderStroke(if (selected) 2.5.dp else 1.dp, Color(pal.primaryHex)),
                    modifier = Modifier.width(146.dp)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(pal.primaryHex)))
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(pal.accentHex)))
                            if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color(pal.primaryHex), modifier = Modifier.size(16.dp))
                        }
                        Text(look.name, fontWeight = FontWeight.Bold, color = Color(pal.primaryHex), style = MaterialTheme.typography.labelLarge)
                        Text(look.tagline, style = MaterialTheme.typography.labelSmall, color = Color(pal.primaryHex).copy(alpha = 0.8f), maxLines = 2)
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
