package com.example.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.MainActivity
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashGuard {
    private const val PREFS_NAME = "chatwave_crash_guard"
    private const val KEY_LAST_CRASH = "last_crash_report"
    private const val KEY_LAST_CRASH_MS = "last_crash_ms"
    private const val KEY_CRASH_COUNT = "crash_count"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordCrash(appContext, thread.name, throwable)

                val sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastMs = sp.getLong(KEY_LAST_CRASH_MS, 0L)
                val currentCount = if (now - lastMs < 60_000L) sp.getInt(KEY_CRASH_COUNT, 0) + 1 else 1

                sp.edit()
                    .putLong(KEY_LAST_CRASH_MS, now)
                    .putInt(KEY_CRASH_COUNT, currentCount)
                    .commit()

                // Intercept initial crashes gracefully: restart into safe recovery screen instead of abrupt exit
                if (currentCount <= 2) {
                    val restartIntent = Intent(appContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        putExtra("is_crash_recovery", true)
                        putExtra("crash_reason", throwable.localizedMessage ?: throwable.javaClass.simpleName)
                    }
                    appContext.startActivity(restartIntent)
                    android.os.Process.killProcess(android.os.Process.myPid())
                    System.exit(10)
                    return@setDefaultUncaughtExceptionHandler
                }
            } catch (_: Throwable) {}
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    fun recordCrash(context: Context, threadName: String, throwable: Throwable) {
        try {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val report = buildString {
                appendLine("Time: $ts")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
                appendLine("Thread: $threadName")
                appendLine("Error: ${throwable.javaClass.simpleName}: ${throwable.message}")
                appendLine(sw.toString().take(3000))
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_CRASH, report)
                .commit()
            Log.e("CrashGuard", "Recorded crash report", throwable)
        } catch (_: Throwable) {}
    }

    fun getLastCrashReport(context: Context): String? {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LAST_CRASH, null)
                ?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun clearLastCrashReport(context: Context) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .putInt(KEY_CRASH_COUNT, 0)
                .apply()
        } catch (_: Throwable) {}
    }
}
