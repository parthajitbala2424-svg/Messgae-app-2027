package com.example.data

import android.content.Context
import com.example.BuildConfig

data class AppUpdateSettings(
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val autoCheckEnabled: Boolean = true,
    val dismissedVersionCode: Int = 0
)

class AppUpdatePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("chatwave_app_updates", Context.MODE_PRIVATE)

    fun load(): AppUpdateSettings {
        val savedRepo = prefs.getString("github_repo", "")?.trim().orEmpty()
        val resolvedRepo = if (savedRepo.isNotBlank()) savedRepo else BuildConfig.GITHUB_REPO
        return AppUpdateSettings(
            githubRepo = resolvedRepo,
            autoCheckEnabled = prefs.getBoolean("auto_check_enabled", true),
            dismissedVersionCode = prefs.getInt("dismissed_version_code", 0)
        )
    }

    fun saveRepo(repoInput: String): AppUpdateSettings {
        val clean = normalizeRepoSlug(repoInput)
        prefs.edit().putString("github_repo", clean).apply()
        return load()
    }

    fun setAutoCheck(enabled: Boolean): AppUpdateSettings {
        prefs.edit().putBoolean("auto_check_enabled", enabled).apply()
        return load()
    }

    fun dismissVersion(versionCode: Int): AppUpdateSettings {
        prefs.edit().putInt("dismissed_version_code", versionCode).apply()
        return load()
    }

    companion object {
        fun normalizeRepoSlug(raw: String): String {
            val trimmed = raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removeSuffix(".git")
                .trim('/')
            val parts = trimmed.split("/").filter { it.isNotBlank() }
            return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else ""
        }
    }
}
