package com.example.data

import android.content.Context

data class MediaAutoDownloadConfig(
    val wifiPhotos: Boolean = true,
    val wifiAudio: Boolean = true,
    val wifiVideos: Boolean = true,
    val wifiDocuments: Boolean = true,
    val mobilePhotos: Boolean = true,
    val mobileAudio: Boolean = true,
    val mobileVideos: Boolean = false,
    val mobileDocuments: Boolean = false,
    val maxCacheMb: Int = 250,
    val noiseSuppressionEnabled: Boolean = true
) {
    fun shouldAutoDownload(fileType: String, isWifi: Boolean): Boolean {
        return when (fileType.lowercase()) {
            "image", "photo" -> if (isWifi) wifiPhotos else mobilePhotos
            "audio", "voice" -> if (isWifi) wifiAudio else mobileAudio
            "video" -> if (isWifi) wifiVideos else mobileVideos
            "document", "pdf", "file" -> if (isWifi) wifiDocuments else mobileDocuments
            else -> true
        }
    }
}

class MediaPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): MediaAutoDownloadConfig = MediaAutoDownloadConfig(
        wifiPhotos = prefs.getBoolean("wifi_photos", true),
        wifiAudio = prefs.getBoolean("wifi_audio", true),
        wifiVideos = prefs.getBoolean("wifi_videos", true),
        wifiDocuments = prefs.getBoolean("wifi_docs", true),
        mobilePhotos = prefs.getBoolean("mob_photos", true),
        mobileAudio = prefs.getBoolean("mob_audio", true),
        mobileVideos = prefs.getBoolean("mob_videos", false),
        mobileDocuments = prefs.getBoolean("mob_docs", false),
        maxCacheMb = prefs.getInt("max_cache_mb", 250),
        noiseSuppressionEnabled = prefs.getBoolean("noise_suppress", true)
    )

    fun save(config: MediaAutoDownloadConfig) {
        prefs.edit()
            .putBoolean("wifi_photos", config.wifiPhotos)
            .putBoolean("wifi_audio", config.wifiAudio)
            .putBoolean("wifi_videos", config.wifiVideos)
            .putBoolean("wifi_docs", config.wifiDocuments)
            .putBoolean("mob_photos", config.mobilePhotos)
            .putBoolean("mob_audio", config.mobileAudio)
            .putBoolean("mob_videos", config.mobileVideos)
            .putBoolean("mob_docs", config.mobileDocuments)
            .putInt("max_cache_mb", config.maxCacheMb.coerceIn(50, 2000))
            .putBoolean("noise_suppress", config.noiseSuppressionEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "chatwave_media_prefs"
    }
}
