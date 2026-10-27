package com.nouri.app
import androidx.core.content.edit

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/** Shared text is staged locally and always goes through the existing review flow. */
class ReceiveReplyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reply = if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain")
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        if (reply.isNullOrBlank() || reply.length > MAX_CHAT_REPLY) {
            AlertDialog.Builder(this).setTitle("Cannot import this reply")
                .setMessage("Share plain text containing the AI reply, up to 50,000 characters.")
                .setPositiveButton("Close") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
            return
        }
        AlertDialog.Builder(this).setTitle("Review shared AI reply?")
            .setMessage("This replaces any saved AI reply draft and opens Nouri for review. Choose the correct AI provider and check every food before logging. Nothing is logged automatically.")
            .setPositiveButton("Open for review") { _, _ ->
                getSharedPreferences("chat_draft", MODE_PRIVATE).edit { putString("reply", reply) }
                startActivity(Intent(this, MainActivity::class.java).putExtra("open_reply", true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                finish()
            }.setNegativeButton("Cancel") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }
}
