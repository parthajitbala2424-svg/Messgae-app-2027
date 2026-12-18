package com.example.util

import androidx.compose.runtime.staticCompositionLocalOf

data class AppStringsSet(
    val langCode: String,
    val tabChats: String,
    val tabChannels: String,
    val tabStatus: String,
    val tabPeople: String,
    val tabProfile: String,
    val appTitle: String,
    val messageHint: String,
    val secretSpoilerHint: String,
    val silentHint: String,
    val darkTheme: String,
    val readReceipts: String,
    val onlineStatus: String,
    val privacyLock: String,
    val appLanguage: String,
    val storageManager: String,
    val activeDevices: String,
    val signOut: String
)

val EnglishStrings = AppStringsSet(
    langCode = "en",
    tabChats = "Chats",
    tabChannels = "Channels",
    tabStatus = "Status",
    tabPeople = "People",
    tabProfile = "Profile",
    appTitle = "ChatWave",
    messageHint = "Message...",
    secretSpoilerHint = "Type secret spoiler message...",
    silentHint = "Type silent message...",
    darkTheme = "Dark Theme",
    readReceipts = "Read Receipts (Seen / Unseen)",
    onlineStatus = "Show Online & Last Seen",
    privacyLock = "Privacy & Biometric Lock",
    appLanguage = "App Language (EN / বাংলা)",
    storageManager = "Storage & Cache Manager",
    activeDevices = "Active Devices & Sessions",
    signOut = "Sign Out"
)

val BengaliStrings = AppStringsSet(
    langCode = "bn",
    tabChats = "চ্যাট",
    tabChannels = "চ্যানেল",
    tabStatus = "স্ট্যাটাস",
    tabPeople = "মানুষ",
    tabProfile = "প্রোফাইল",
    appTitle = "চ্যাটওয়েভ",
    messageHint = "মেসেজ লিখুন...",
    secretSpoilerHint = "গোপন স্পয়লার মেসেজ...",
    silentHint = "সাইলেন্ট মেসেজ লিখুন...",
    darkTheme = "ডার্ক থিম",
    readReceipts = "সিন / আনসিন স্ট্যাটাস",
    onlineStatus = "অনলাইন ও লাস্ট সিন",
    privacyLock = "প্রাইভেসি ও বায়োমেট্রিক লক",
    appLanguage = "অ্যাপের ভাষা (EN / বাংলা)",
    storageManager = "স্টোরেজ ও ক্যাশ ম্যানেজার",
    activeDevices = "সক্রিয় ডিভাইস ও সেশন",
    signOut = "সাইন আউট"
)

val LocalAppStrings = staticCompositionLocalOf { EnglishStrings }

fun stringsForCode(code: String): AppStringsSet =
    if (code == "bn") BengaliStrings else EnglishStrings
