package com.nouri.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import java.util.Locale

data class AppLanguage(
    val tag: String,
    val nativeName: String,
    val englishName: String
)

/**
 * PlateDiary 2.3 parity: 14 supported languages (plus System Default).
 */
object LanguageCatalog {
    const val SYSTEM_TAG = ""

    val supportedLanguages: List<AppLanguage> = listOf(
        AppLanguage("en", "English", "English"),
        AppLanguage("id", "Bahasa Indonesia", "Indonesian"),
        AppLanguage("ms", "Bahasa Melayu", "Malay"),
        AppLanguage("th", "ไทย", "Thai"),
        AppLanguage("vi", "Tiếng Việt", "Vietnamese"),
        AppLanguage("ja", "日本語", "Japanese"),
        AppLanguage("ko", "한국어", "Korean"),
        AppLanguage("zh-TW", "繁體中文 (台灣)", "Traditional Chinese (Taiwan)"),
        AppLanguage("zh-HK", "繁體中文 (香港)", "Traditional Chinese (Hong Kong)"),
        AppLanguage("es", "Español", "Spanish"),
        AppLanguage("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
        AppLanguage("fr", "Français", "French"),
        AppLanguage("it", "Italiano", "Italian"),
        AppLanguage("de", "Deutsch", "German")
    )

    fun normalizeTag(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return SYSTEM_TAG
        // Map Android legacy Indonesian code "in" -> BCP 47 "id"
        val normalized = if (clean.equals("in", ignoreCase = true)) "id" else clean
        return supportedLanguages.firstOrNull { it.tag.equals(normalized, ignoreCase = true) }?.tag
            ?: supportedLanguages.firstOrNull {
                normalized.lowercase().startsWith(it.tag.lowercase().substringBefore("-"))
            }?.tag
            ?: SYSTEM_TAG
    }

    fun displayLabel(tag: String): String {
        val norm = normalizeTag(tag)
        if (norm.isEmpty()) return "System default"
        return supportedLanguages.firstOrNull { it.tag == norm }?.nativeName ?: "System default"
    }
}

/**
 * Per-app language manager using Android 13+ `LocaleManager` natively
 * and `Context.createConfigurationContext` fallback on Android 8–12 (API 26–32).
 */
object LanguageManager {
    private const val PREFS = "diary_prefs"
    private const val KEY_TAG = "app_language_tag"

    fun currentTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = runCatching {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales
            }.getOrNull()
            if (locales != null && !locales.isEmpty) {
                return LanguageCatalog.normalizeTag(locales[0].toLanguageTag())
            }
        }
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, "")
        return LanguageCatalog.normalizeTag(saved)
    }

    fun applyLanguage(context: Context, tag: String) {
        val normalized = LanguageCatalog.normalizeTag(tag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_TAG, normalized)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = context.getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = if (normalized.isEmpty()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(normalized)
            }
        } else {
            val locale = if (normalized.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(normalized)
            Locale.setDefault(locale)
            (context as? Activity)?.recreate()
        }
    }

    fun wrapContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val saved = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, "").orEmpty()
        val normalized = LanguageCatalog.normalizeTag(saved)
        if (normalized.isEmpty()) return base
        val locale = Locale.forLanguageTag(normalized)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}

@Composable
fun LanguagePickerCard(onLanguageChanged: (String) -> Unit = {}) {
    val context = LocalContext.current
    var activeTag by remember { mutableStateOf(LanguageManager.currentTag(context)) }
    var menuOpen by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Language · 14 languages", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Text(
                "Follows your device language by default, or pick a per-app language anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box {
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(LanguageCatalog.displayLabel(activeTag))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("${if (activeTag.isEmpty()) "✓ " else ""}System default") },
                        onClick = {
                            menuOpen = false
                            activeTag = LanguageCatalog.SYSTEM_TAG
                            LanguageManager.applyLanguage(context, LanguageCatalog.SYSTEM_TAG)
                            onLanguageChanged("System default")
                        }
                    )
                    LanguageCatalog.supportedLanguages.forEach { lang ->
                        val selected = lang.tag == activeTag
                        DropdownMenuItem(
                            text = { Text("${if (selected) "✓ " else ""}${lang.nativeName} · ${lang.englishName}") },
                            onClick = {
                                menuOpen = false
                                activeTag = lang.tag
                                LanguageManager.applyLanguage(context, lang.tag)
                                onLanguageChanged(lang.nativeName)
                            }
                        )
                    }
                }
            }
        }
    }
}
