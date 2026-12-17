package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast

object SocialBridge {

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun openWhatsApp(context: Context, phoneRaw: String, message: String) {
        val cleanPhone = phoneRaw.replace(Regex("[^\\d+]"), "").removePrefix("+")
        try {
            if (cleanPhone.isNotBlank()) {
                val encodedText = Uri.encode(message)
                val url = if (message.isNotBlank()) {
                    "https://api.whatsapp.com/send?phone=$cleanPhone&text=$encodedText"
                } else {
                    "https://api.whatsapp.com/send?phone=$cleanPhone"
                }
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } else {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    when {
                        isPackageInstalled(context, "com.whatsapp") -> setPackage("com.whatsapp")
                        isPackageInstalled(context, "com.whatsapp.w4b") -> setPackage("com.whatsapp.w4b")
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Send via WhatsApp").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        } catch (_: Exception) {
            Toast.makeText(context, "WhatsApp is not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    fun openInstagram(context: Context, handleRaw: String, message: String) {
        val handle = handleRaw.trim().removePrefix("@")
        if (message.isNotBlank()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("ChatWave Message", message))
            Toast.makeText(context, "Message copied! Paste it in Instagram DM.", Toast.LENGTH_LONG).show()
        }
        try {
            if (handle.isNotBlank()) {
                val igUri = if (isPackageInstalled(context, "com.instagram.android")) {
                    Uri.parse("https://ig.me/m/$handle")
                } else {
                    Uri.parse("https://instagram.com/$handle")
                }
                val intent = Intent(Intent.ACTION_VIEW, igUri).apply {
                    if (isPackageInstalled(context, "com.instagram.android")) {
                        setPackage("com.instagram.android")
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } else {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    if (isPackageInstalled(context, "com.instagram.android")) {
                        setPackage("com.instagram.android")
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Send via Instagram").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        } catch (_: Exception) {
            try {
                val fallback = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(if (handle.isNotBlank()) "https://instagram.com/$handle" else "https://instagram.com")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(fallback)
            } catch (_: Exception) {
                Toast.makeText(context, "Could not open Instagram.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openSms(context: Context, phoneRaw: String, message: String) {
        val cleanPhone = phoneRaw.trim()
        try {
            val uri = Uri.parse("smsto:${Uri.encode(cleanPhone)}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                if (message.isNotBlank()) {
                    putExtra("sms_body", message)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No SMS / Messaging app found.", Toast.LENGTH_SHORT).show()
        }
    }

    fun openDialer(context: Context, phoneRaw: String) {
        val cleanPhone = phoneRaw.trim()
        if (cleanPhone.isBlank()) {
            Toast.makeText(context, "No phone number provided.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(cleanPhone)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Dialer unavailable.", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareTextEverywhere(context: Context, text: String, title: String = "Share message via") {
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            Toast.makeText(context, "No compatible sharing app found.", Toast.LENGTH_SHORT).show()
        }
    }
}
