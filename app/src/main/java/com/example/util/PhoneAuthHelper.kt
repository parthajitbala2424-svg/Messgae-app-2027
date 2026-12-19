package com.example.util

/**
 * Pure-Kotlin phone number sanitizer & Firebase Phone Auth error mapper
 * supporting India (+91), Bangladesh (+880), US (+1), UK (+44), UAE (+971), Saudi (+966).
 */
object PhoneAuthHelper {

    data class CountryDialCode(
        val code: String,
        val flag: String,
        val iso: String,
        val name: String,
        val hint: String
    )

    val supportedCountries = listOf(
        CountryDialCode("+91", "🇮🇳", "IN", "India", "9474112549"),
        CountryDialCode("+880", "🇧🇩", "BD", "Bangladesh", "1711234567"),
        CountryDialCode("+1", "🇺🇸", "US", "USA / Canada", "4155550199"),
        CountryDialCode("+44", "🇬🇧", "UK", "United Kingdom", "7700900123"),
        CountryDialCode("+971", "🇦🇪", "AE", "UAE", "501234567"),
        CountryDialCode("+966", "🇸🇦", "SA", "Saudi Arabia", "501234567")
    )

    /**
     * Normalizes user-entered phone input into valid E.164 format (e.g. "+919474112549").
     * Automatically strips spaces, hyphens, parentheses, and domestic leading zeros.
     */
    fun normalizeE164(countryCode: String, rawInput: String): String {
        val trimmed = rawInput.trim().replace(Regex("[\\s\\-().]"), "")
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("+")) {
            val digits = trimmed.substring(1).filter(Char::isDigit)
            return if (digits.isNotEmpty()) "+$digits" else ""
        }
        val cleanCc = "+" + countryCode.filter(Char::isDigit).ifBlank { "91" }
        val ccDigits = cleanCc.substring(1)
        var digits = trimmed.filter(Char::isDigit)
        if (digits.startsWith("00")) {
            return "+" + digits.substring(2)
        }
        if (digits.startsWith(ccDigits) && digits.length >= ccDigits.length + 9) {
            return "+$digits"
        }
        // Strip leading trunk '0' (common in BD 017..., IN 094..., UK 077...)
        digits = digits.trimStart('0')
        return if (digits.isNotEmpty()) "$cleanCc$digits" else ""
    }

    fun isValidE164(e164: String): Boolean {
        if (!e164.startsWith("+")) return false
        val digits = e164.substring(1)
        return digits.length in 8..15 && digits.all(Char::isDigit)
    }

    /**
     * Converts Firebase Phone Auth error codes into clear, actionable Bengali + English guidance.
     */
    fun mapPhoneAuthError(errorCode: String?, rawMessage: String?): String {
        val code = errorCode?.uppercase().orEmpty()
        val msg = rawMessage.orEmpty()
        return when {
            code == "ERROR_OPERATION_NOT_ALLOWED" || msg.contains("OPERATION_NOT_ALLOWED", true) ->
                "Phone OTP লগইন এই Firebase প্রজেক্টে চালু নেই। Firebase Console > Authentication > Sign-in method > Phone চালু করুন অথবা এখন Google দিয়ে সাইন ইন করুন।"
            code == "ERROR_INVALID_APP_CREDENTIAL" || msg.contains("app identifier", true) || msg.contains("SHA", true) ->
                "অ্যাপ ভেরিফিকেশন ব্যর্থ (SHA-1/SHA-256 বা reCAPTCHA কনফিগার করা নেই)। Firebase Console-এ SHA-1/SHA-256 যোগ করুন অথবা Google দিয়ে লগইন করুন।"
            code == "ERROR_BILLING_NOT_ENABLED" || msg.contains("BILLING_NOT_ENABLED", true) ->
                "এই Firebase প্রজেক্টে SMS OTP-এর জন্য Blaze প্ল্যান অথবা Test Phone Number প্রয়োজন। Firebase Console-এ টেস্ট নম্বর যোগ করুন অথবা Google দিয়ে লগইন করুন।"
            code == "ERROR_QUOTA_EXCEEDED" || msg.contains("QUOTA_EXCEEDED", true) ->
                "আজকের SMS OTP লিমিট শেষ হয়ে গেছে। কিছুক্ষণ পরে চেষ্টা করুন বা Google দিয়ে লগইন করুন।"
            code == "ERROR_TOO_MANY_REQUESTS" || msg.contains("TOO_MANY_REQUESTS", true) || msg.contains("unusual activity", true) ->
                "অনেকবার চেষ্টা করার কারণে নম্বরটি সাময়িকভাবে ব্লক আছে। কিছু সময় পরে আবার চেষ্টা করুন।"
            code == "ERROR_INVALID_PHONE_NUMBER" || msg.contains("INVALID_PHONE_NUMBER", true) ->
                "ফোন নম্বরটি সঠিক নয়। সঠিক দেশ কোডসহ নম্বর দিন (যেমন: +919474112549 বা +8801711234567)।"
            code == "ERROR_INVALID_VERIFICATION_CODE" || msg.contains("invalid", true) && msg.contains("code", true) ->
                "OTP কোডটি ভুল হয়েছে। SMS-এর ৬-সংখ্যার কোডটি ভালোভাবে মিলিয়ে আবার দিন।"
            code == "ERROR_SESSION_EXPIRED" || msg.contains("expired", true) ->
                "OTP কোডের মেয়াদ শেষ হয়ে গেছে। 'Resend OTP' বাটনে ট্যাপ করে নতুন কোড নিন।"
            code == "ERROR_NETWORK_REQUEST_FAILED" || msg.contains("network", true) ->
                "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। Wi-Fi বা মোবাইল ডেটা চেক করুন।"
            else ->
                msg.ifBlank { "OTP ভেরিফিকেশন ব্যর্থ হয়েছে। আবার চেষ্টা করুন অথবা Google দিয়ে সাইন ইন করুন।" }
        }
    }
}
