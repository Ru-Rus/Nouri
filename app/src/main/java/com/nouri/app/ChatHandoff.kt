package com.nouri.app
import androidx.core.content.edit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun mealShareIntent(context: Context, uri: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "image/jpeg"
    putExtra(Intent.EXTRA_STREAM, uri)
    putExtra(Intent.EXTRA_TEXT, mealChatPrompt)
    clipData = ClipData.newUri(context.contentResolver, "Meal photo", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@Composable
internal fun ChatHandoff(photoUri: String?, draftStoreName: String = "chat_draft", onResult: (Suggestions) -> Unit) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val scope = rememberCoroutineScope()
    val draft = remember { context.getSharedPreferences(draftStoreName, Context.MODE_PRIVATE) }
    var provider by rememberSaveable { mutableStateOf(draft.getString("provider", chatProviders.first()) ?: chatProviders.first()) }
    var providerMenu by remember { mutableStateOf(false) }
    var reply by rememberSaveable { mutableStateOf(draft.getString("reply", "") ?: "") }
    LaunchedEffect(reply, provider) {
        draft.edit { putString("reply", reply); putString("provider", provider) }
    }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var preparing by remember { mutableStateOf(false) }
    fun copyPrompt() {
        clipboard.setPrimaryClip(ClipData.newPlainText("Nouri meal prompt", mealChatPrompt))
        message = "Prompt copied. Paste it into your AI chat with the meal photo."
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("1. Choose your AI chat", style = MaterialTheme.typography.titleMedium)
        Box {
            OutlinedButton(onClick = { providerMenu = true }) { Text("AI chat: $provider") }
            DropdownMenu(providerMenu, { providerMenu = false }) {
                chatProviders.forEach { choice ->
                    DropdownMenuItem(text = { Text(choice) }, onClick = { provider = choice; providerMenu = false })
                }
            }
        }
        OutlinedButton(onClick = ::copyPrompt, modifier = Modifier.fillMaxWidth()) { Text("Copy meal-analysis prompt") }
        Text("2. Send the photo and prompt in your chat", style = MaterialTheme.typography.titleMedium)
        if (photoUri != null) Text("Meal photo selected. Sharing opens Android's chooser; you pick the app and send it there.")
        Button(enabled = photoUri != null && !preparing, onClick = {
            scope.launch {
                preparing = true
                try {
                    val sharedUri = prepareSharedPhoto(context, requireNotNull(photoUri).toUri())
                    copyPrompt()
                    context.startActivity(Intent.createChooser(mealShareIntent(context, sharedUri), "Share to your AI chat"))
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message = "Could not share this photo. Choose it again, or attach it directly in your AI chat and paste the copied prompt." }
                finally { preparing = false }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (preparing) "Preparing photo…" else "Share photo + prompt") }
        Text("Some apps accept the photo but ignore shared text. The prompt is also copied so you can paste it. If your chat isn't listed, open it below and attach the photo yourself. Review what you send in that app.")
        val chatUrl = when (provider) {
            "ChatGPT" -> "https://chatgpt.com/"
            "Gemini" -> "https://gemini.google.com/"
            "Claude" -> "https://claude.ai/"
            else -> null
        }
        if (chatUrl != null) OutlinedButton(onClick = {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, chatUrl.toUri())) }
            catch (_: Exception) { message = "No browser could be opened. Open your AI chat manually." }
        }, modifier = Modifier.fillMaxWidth()) { Text("Open $provider") }
        Text("3. Return here and paste the reply", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(reply, { value ->
            if (value.length <= MAX_CHAT_REPLY) { reply = value; message = null }
            else message = "Reply is too long. Copy only the JSON (maximum 50,000 characters)."
        }, Modifier.fillMaxWidth(), label = { Text("AI reply (JSON)") }, minLines = 5, maxLines = 12)
        OutlinedButton(onClick = {
            val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            when {
                pasted.isNullOrBlank() -> message = "Copy the AI's reply in its chat app first."
                pasted.length > MAX_CHAT_REPLY -> message = "Reply is too long. Copy only the JSON."
                else -> { reply = pasted; message = null }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Paste copied reply") }
        if (message != null) Text(message!!)
        Button(enabled = reply.isNotBlank(), onClick = {
            try { onResult(parseChatReply(reply, provider)); message = null }
            catch (error: IllegalArgumentException) { message = error.message }
        }, modifier = Modifier.fillMaxWidth()) { Text("Review pasted reply") }
        if (reply.isNotBlank()) TextButton(onClick = { reply = ""; message = null }) { Text("Clear pasted reply") }
        Text("Importing only opens a review. Nothing is logged until you tap Confirm & log. AI portions and nutrition remain rough estimates.", style = MaterialTheme.typography.bodySmall)
    }
}
