package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.pow

/**
 * Pure-Kotlin lifestyle calculators: EMI Loan, Sale Discount, Age/Birthday, and World Clock.
 */
object LifestyleCalculators {

    data class EmiResult(
        val monthlyEmi: Double,
        val totalPayment: Double,
        val totalInterest: Double
    )

    fun calculateEmi(principal: Double, annualRatePercent: Double, months: Int): EmiResult? {
        if (principal <= 0.0 || months <= 0 || annualRatePercent < 0.0) return null
        if (annualRatePercent == 0.0) {
            val emi = principal / months
            return EmiResult(emi, principal, 0.0)
        }
        val r = (annualRatePercent / 12.0) / 100.0
        val factor = (1.0 + r).pow(months.toDouble())
        val emi = principal * r * factor / (factor - 1.0)
        val total = emi * months
        return EmiResult(emi, total, total - principal)
    }

    fun calculateDiscount(originalPrice: Double, discountPercent: Double): Pair<Double, Double> {
        val safePrice = originalPrice.coerceAtLeast(0.0)
        val safeDisc = discountPercent.coerceIn(0.0, 100.0)
        val saved = safePrice * (safeDisc / 100.0)
        return (safePrice - saved) to saved
    }

    data class AgeBreakdown(val years: Int, val months: Int, val days: Int, val daysUntilBirthday: Int)

    fun calculateAge(birthYear: Int, birthMonth1To12: Int, birthDay: Int, nowCal: Calendar = Calendar.getInstance()): AgeBreakdown? {
        if (birthYear < 1900 || birthMonth1To12 !in 1..12 || birthDay !in 1..31) return null
        val dob = Calendar.getInstance().apply {
            isLenient = false
            set(birthYear, birthMonth1To12 - 1, birthDay, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return try {
            if (dob.after(nowCal)) return null
            var years = nowCal.get(Calendar.YEAR) - dob.get(Calendar.YEAR)
            var months = nowCal.get(Calendar.MONTH) - dob.get(Calendar.MONTH)
            var days = nowCal.get(Calendar.DAY_OF_MONTH) - dob.get(Calendar.DAY_OF_MONTH)
            if (days < 0) {
                months -= 1
                val prevMonth = nowCal.clone() as Calendar
                prevMonth.add(Calendar.MONTH, -1)
                days += prevMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
            }
            if (months < 0) {
                years -= 1
                months += 12
            }
            val todayStart = (nowCal.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val nextBday = Calendar.getInstance().apply {
                set(todayStart.get(Calendar.YEAR), birthMonth1To12 - 1, birthDay, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
                if (before(todayStart)) add(Calendar.YEAR, 1)
            }
            val diffDays = ((nextBday.timeInMillis - todayStart.timeInMillis) / 86_400_000L).toInt().coerceAtLeast(0)
            AgeBreakdown(years, months, days, diffDays)
        } catch (_: Exception) {
            null
        }
    }

    data class BmiResult(val bmi: Double, val category: String, val dailyWaterLiters: Double)

    fun calculateBmi(weightKg: Double, heightCm: Double): BmiResult? {
        if (weightKg <= 0.0 || heightCm <= 0.0) return null
        val hM = heightCm / 100.0
        val bmi = weightKg / (hM * hM)
        val cat = when {
            bmi < 18.5 -> "Underweight"
            bmi < 25.0 -> "Healthy Weight"
            bmi < 30.0 -> "Overweight"
            else -> "Obese"
        }
        val water = (weightKg * 0.035).coerceIn(1.5, 5.0)
        return BmiResult(bmi, cat, water)
    }

    data class GstResult(val baseAmount: Double, val gstAmount: Double, val totalAmount: Double)

    fun calculateGst(amount: Double, gstPercent: Double, inclusive: Boolean): GstResult? {
        if (amount <= 0.0 || gstPercent < 0.0) return null
        return if (inclusive) {
            val base = amount * 100.0 / (100.0 + gstPercent)
            val tax = amount - base
            GstResult(base, tax, amount)
        } else {
            val tax = amount * (gstPercent / 100.0)
            GstResult(amount, tax, amount + tax)
        }
    }

    data class SplitTipResult(val tipAmount: Double, val grandTotal: Double, val perPerson: Double)

    fun calculateSplitTip(billAmount: Double, tipPercent: Double, peopleCount: Int): SplitTipResult? {
        if (billAmount <= 0.0 || peopleCount <= 0 || tipPercent < 0.0) return null
        val tip = billAmount * (tipPercent / 100.0)
        val grand = billAmount + tip
        return SplitTipResult(tip, grand, grand / peopleCount)
    }

    val worldClocks = listOf(
        "Kolkata (IST)" to "Asia/Kolkata",
        "Dhaka (BST)" to "Asia/Dhaka",
        "Dubai (GST)" to "Asia/Dubai",
        "London (GMT/BST)" to "Europe/London",
        "New York (EST/EDT)" to "America/New_York",
        "Tokyo (JST)" to "Asia/Tokyo"
    )

    fun formatWorldTime(timeZoneId: String, nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("hh:mm:ss a • EEE", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone(timeZoneId)
        return fmt.format(Date(nowMs))
    }

    fun formatStopwatch(elapsedMs: Long): String {
        val safe = elapsedMs.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val tenths = (safe % 1000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
    }

    fun formatCountdown(remainingSec: Int): String {
        val safe = remainingSec.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
