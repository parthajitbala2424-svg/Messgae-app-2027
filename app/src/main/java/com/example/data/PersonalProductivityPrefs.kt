package com.example.data

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.service.ReminderNotificationWorker
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PersonalNoteItem(
    val id: String,
    val text: String,
    val done: Boolean = false
)

data class SmartReminderItem(
    val id: String,
    val title: String,
    val triggerAtMs: Long
)

data class ActivityStreakState(
    val currentStreak: Int,
    val bestStreak: Int,
    val todayCount: Int
)

data class HabitItem(
    val id: String,
    val name: String,
    val lastCompletedDay: String = "",
    val streak: Int = 0
)

data class ExpenseEntry(
    val id: String,
    val label: String,
    val amount: Double,
    val isIncome: Boolean,
    val category: String = "General",
    val timestampMs: Long = System.currentTimeMillis()
)

object PersonalProductivityPrefs {
    private const val PREFS_NAME = "chatwave_productivity_prefs"
    private const val KEY_NOTES = "notes_json"
    private const val KEY_REMINDERS = "reminders_json"
    private const val KEY_HABITS = "habits_json"
    private const val KEY_EXPENSES = "expenses_json"
    private const val KEY_FOCUS_SESSIONS = "focus_sessions_count"
    private const val KEY_STREAK_DAY = "streak_last_day"
    private const val KEY_STREAK_COUNT = "streak_current"
    private const val KEY_STREAK_BEST = "streak_best"
    private const val KEY_TODAY_COUNT = "today_activity_count"
    private const val KEY_SOS_CONTACT = "sos_contact"
    private const val KEY_SOS_MESSAGE = "sos_message"

    private fun sp(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ─── Personal Notes & Checklist ─────────────────────────────────────────
    fun loadNotes(context: Context): List<PersonalNoteItem> {
        val raw = sp(context).getString(KEY_NOTES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                PersonalNoteItem(o.optString("id"), o.optString("text"), o.optBoolean("done", false))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveNotes(context: Context, notes: List<PersonalNoteItem>) {
        val arr = JSONArray()
        notes.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("text", it.text)
                put("done", it.done)
            })
        }
        sp(context).edit().putString(KEY_NOTES, arr.toString()).apply()
    }

    // ─── Smart Reminders (WorkManager) ──────────────────────────────────────
    fun loadReminders(context: Context): List<SmartReminderItem> {
        val raw = sp(context).getString(KEY_REMINDERS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                SmartReminderItem(o.optString("id"), o.optString("title"), o.optLong("triggerAtMs"))
            }.sortedBy { it.triggerAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addAndScheduleReminder(context: Context, title: String, delayMinutes: Int): SmartReminderItem {
        val safeMin = delayMinutes.coerceIn(1, 10_080)
        val item = SmartReminderItem(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { "ChatWave Reminder" },
            triggerAtMs = System.currentTimeMillis() + safeMin * 60_000L
        )
        val updated = (listOf(item) + loadReminders(context)).take(30)
        saveReminders(context, updated)
        try {
            val req = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
                .addTag("reminder_${item.id}")
                .setInitialDelay(safeMin.toLong(), TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        ReminderNotificationWorker.KEY_TITLE to "ChatWave Reminder",
                        ReminderNotificationWorker.KEY_NOTE to item.title,
                        ReminderNotificationWorker.KEY_NOTIF_ID to item.id.hashCode(),
                        ReminderNotificationWorker.KEY_REMINDER_ID to item.id
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(req)
        } catch (_: Throwable) {}
        return item
    }

    fun removeReminder(context: Context, id: String) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag("reminder_$id")
        } catch (_: Throwable) {}
        saveReminders(context, loadReminders(context).filterNot { it.id == id })
    }

    fun markReminderDelivered(context: Context, id: String) {
        saveReminders(context, loadReminders(context).filterNot { it.id == id })
    }

    private fun saveReminders(context: Context, list: List<SmartReminderItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("title", it.title)
                put("triggerAtMs", it.triggerAtMs)
            })
        }
        sp(context).edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    // ─── Daily Habit Tracker ────────────────────────────────────────────────
    fun todayDayKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    fun loadHabits(context: Context): List<HabitItem> {
        val raw = sp(context).getString(KEY_HABITS, null) ?: return defaultHabits()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                HabitItem(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    lastCompletedDay = o.optString("lastCompletedDay"),
                    streak = o.optInt("streak", 0)
                )
            }
        } catch (_: Exception) {
            defaultHabits()
        }
    }

    private fun defaultHabits(): List<HabitItem> = listOf(
        HabitItem("h_water", "Drink 8 glasses of water"),
        HabitItem("h_walk", "20 min morning walk"),
        HabitItem("h_read", "Read 10 pages / learn")
    )

    fun saveHabits(context: Context, habits: List<HabitItem>) {
        val arr = JSONArray()
        habits.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("lastCompletedDay", it.lastCompletedDay)
                put("streak", it.streak)
            })
        }
        sp(context).edit().putString(KEY_HABITS, arr.toString()).apply()
    }

    fun toggleHabitToday(context: Context, habitId: String, nowMs: Long = System.currentTimeMillis()): List<HabitItem> {
        val today = todayDayKey(nowMs)
        val yesterday = todayDayKey(nowMs - 86_400_000L)
        val updated = loadHabits(context).map { h ->
            if (h.id != habitId) h
            else if (h.lastCompletedDay == today) {
                h.copy(lastCompletedDay = "", streak = (h.streak - 1).coerceAtLeast(0))
            } else {
                val nextStreak = if (h.lastCompletedDay == yesterday) h.streak + 1 else 1
                h.copy(lastCompletedDay = today, streak = nextStreak)
            }
        }
        saveHabits(context, updated)
        return updated
    }

    // ─── Personal Expense & Income Ledger ───────────────────────────────────
    fun loadExpenses(context: Context): List<ExpenseEntry> {
        val raw = sp(context).getString(KEY_EXPENSES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                ExpenseEntry(
                    id = o.optString("id"),
                    label = o.optString("label"),
                    amount = o.optDouble("amount", 0.0),
                    isIncome = o.optBoolean("isIncome", false),
                    category = o.optString("category", "General"),
                    timestampMs = o.optLong("timestampMs", 0L)
                )
            }.sortedByDescending { it.timestampMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveExpenses(context: Context, list: List<ExpenseEntry>) {
        val arr = JSONArray()
        list.take(200).forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("label", it.label)
                put("amount", it.amount)
                put("isIncome", it.isIncome)
                put("category", it.category)
                put("timestampMs", it.timestampMs)
            })
        }
        sp(context).edit().putString(KEY_EXPENSES, arr.toString()).apply()
    }

    fun buildExpensesSummaryCsv(list: List<ExpenseEntry>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val income = list.filter { it.isIncome }.sumOf { it.amount }
        val expense = list.filterNot { it.isIncome }.sumOf { it.amount }
        return buildString {
            appendLine("ChatWave Expense Summary (Balance: ₹${"%.2f".format(income - expense)})")
            appendLine("Date,Type,Category,Label,Amount")
            list.forEach { e ->
                val type = if (e.isIncome) "INCOME" else "EXPENSE"
                appendLine("${fmt.format(Date(e.timestampMs))},$type,${e.category},${e.label.replace(",", " ")},${"%.2f".format(e.amount)}")
            }
        }
    }

    fun incrementFocusSessions(context: Context): Int {
        val next = getFocusSessions(context) + 1
        sp(context).edit().putInt(KEY_FOCUS_SESSIONS, next).apply()
        return next
    }

    fun getFocusSessions(context: Context): Int = sp(context).getInt(KEY_FOCUS_SESSIONS, 0)

    // ─── Daily Activity Streak ──────────────────────────────────────────────
    fun recordActivity(context: Context, nowMs: Long = System.currentTimeMillis()): ActivityStreakState {
        val prefs = sp(context)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = fmt.format(Date(nowMs))
        val yesterday = fmt.format(Date(nowMs - 86_400_000L))
        val lastDay = prefs.getString(KEY_STREAK_DAY, "") ?: ""
        var cur = prefs.getInt(KEY_STREAK_COUNT, 0)
        var best = prefs.getInt(KEY_STREAK_BEST, 0)
        var count = prefs.getInt(KEY_TODAY_COUNT, 0)

        when (lastDay) {
            today -> count += 1
            yesterday -> { cur += 1; count = 1 }
            else -> { cur = 1; count = 1 }
        }
        if (cur > best) best = cur
        prefs.edit()
            .putString(KEY_STREAK_DAY, today)
            .putInt(KEY_STREAK_COUNT, cur)
            .putInt(KEY_STREAK_BEST, best)
            .putInt(KEY_TODAY_COUNT, count)
            .apply()
        return ActivityStreakState(cur, best, count)
    }

    fun getStreak(context: Context): ActivityStreakState {
        val prefs = sp(context)
        return ActivityStreakState(
            currentStreak = prefs.getInt(KEY_STREAK_COUNT, 0),
            bestStreak = prefs.getInt(KEY_STREAK_BEST, 0),
            todayCount = prefs.getInt(KEY_TODAY_COUNT, 0)
        )
    }

    // ─── Emergency SOS Preset ───────────────────────────────────────────────
    fun saveSos(context: Context, contact: String, message: String) {
        sp(context).edit()
            .putString(KEY_SOS_CONTACT, contact.trim())
            .putString(KEY_SOS_MESSAGE, message.trim())
            .apply()
    }

    fun loadSos(context: Context): Pair<String, String> {
        val prefs = sp(context)
        return (prefs.getString(KEY_SOS_CONTACT, "+919474112549") ?: "+919474112549") to
            (prefs.getString(KEY_SOS_MESSAGE, "Emergency! Please call me back urgently.") ?: "Emergency! Please call me back urgently.")
    }

    // ─── Categorized Bilingual Message Templates ────────────────────────────
    val builtInTemplates: List<Pair<String, String>> = listOf(
        "Greeting (BN)" to "আসসালামু আলাইকুম / নমস্কার! কেমন আছেন?",
        "On my way (BN)" to "আমি রওনা দিয়েছি, ১০–১৫ মিনিটের মধ্যে পৌঁছে যাবো।",
        "Call back (BN)" to "এখন একটু ব্যস্ত আছি, পরে আপনাকে কল করছি।",
        "Order Confirmed (BN)" to "✅ আপনার অর্ডারটি কনফার্ম করা হয়েছে। ধন্যবাদ!",
        "Payment Received (BN)" to "💸 পেমেন্ট পেয়েছি! শীঘ্রই ডেলিভারি করা হবে।",
        "Meeting Link (EN)" to "Hi! Please join our quick ChatWave meeting when ready.",
        "Thank You (EN)" to "Thank you so much for your support and trust! 🙏",
        "Follow Up (EN)" to "Just following up — let me know if you need any help."
    )
}
