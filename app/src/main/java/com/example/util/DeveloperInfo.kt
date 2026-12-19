package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Centralized developer profile & safe contact launchers for ChatWave.
 */
object DeveloperInfo {
    const val NAME = "Parthajit Bala"
    const val EMAIL = "parthajitbala1998@gmail.com"
    const val PHONE_DISPLAY = "+91 9474112549"
    const val PHONE_DIAL = "+919474112549"
    const val ROLE = "Founder & Lead Android Developer"

    fun dialDeveloper(context: Context): Boolean = safeStart(
        context,
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$PHONE_DIAL"))
    )

    fun smsDeveloper(context: Context, body: String = "Hi Parthajit, regarding ChatWave: "): Boolean = safeStart(
        context,
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$PHONE_DIAL")).apply {
            putExtra("sms_body", body)
        }
    )

    fun emailDeveloper(context: Context, subject: String = "ChatWave Support / Feedback"): Boolean = safeStart(
        context,
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL")).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, "Hello $NAME,\n\n")
        }
    )

    fun copyToClipboard(context: Context, label: String, value: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, value))
            Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {}
    }

    fun shareDeveloperCard(context: Context) {
        val text = buildString {
            appendLine("ChatWave — Developer Contact")
            appendLine("Developer: $NAME")
            appendLine("Email: $EMAIL")
            appendLine("Contact: $PHONE_DISPLAY")
        }
        SocialBridge.shareTextEverywhere(context, text, "Share Developer Contact")
    }

    private fun safeStart(context: Context, intent: Intent): Boolean {
        return try {
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            Toast.makeText(context, "No compatible app found on device", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
