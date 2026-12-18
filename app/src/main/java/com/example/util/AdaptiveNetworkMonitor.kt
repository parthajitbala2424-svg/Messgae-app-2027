package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NetworkOverrideMode(val id: String, val label: String) {
    AUTO("auto", "Adaptive Auto"),
    DATA_SAVER("saver", "Data Saver"),
    ULTRA_HD("ultra", "Always Ultra HD");

    companion object {
        fun fromId(id: String): NetworkOverrideMode = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class AdaptiveQualityTier(
    val label: String,
    val shortBadge: String,
    val videoWidth: Int,
    val videoHeight: Int,
    val fps: Int,
    val maxBitrateBps: Int,
    val snapshotIntervalMs: Long,
    val jpegQuality: Int
) {
    ULTRA_HD("Ultra HD • Unmetered Wi-Fi", "Wi-Fi • HD", 640, 480, 24, 1_400_000, 1800L, 48),
    BALANCED("Balanced • Cellular 4G/5G", "Adaptive • SD+", 480, 360, 20, 620_000, 2400L, 38),
    DATA_SAVER("Data Saver • Low Bandwidth", "Data Saver • 240p", 320, 240, 15, 220_000, 4200L, 26),
    OFFLINE("No Internet Connection", "Offline", 240, 180, 10, 140_000, 6000L, 20)
}

data class AdaptiveNetworkStatus(
    val transportLabel: String = "Checking...",
    val isMetered: Boolean = false,
    val isConnected: Boolean = true,
    val downstreamKbps: Int = 0,
    val overrideMode: NetworkOverrideMode = NetworkOverrideMode.AUTO,
    val effectiveTier: AdaptiveQualityTier = AdaptiveQualityTier.BALANCED
)

class AdaptiveNetworkMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("chatwave_network_prefs", Context.MODE_PRIVATE)
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _status = MutableStateFlow(computeStatus())
    val status: StateFlow<AdaptiveNetworkStatus> = _status.asStateFlow()

    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        refresh()
        val manager = cm ?: return
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refresh()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                refresh()
            }

            override fun onLost(network: Network) {
                refresh()
            }
        }
        callback = cb
        try {
            manager.registerDefaultNetworkCallback(cb)
        } catch (t: Throwable) {
            Log.w("AdaptiveNet", "Could not register NetworkCallback: ${t.message}")
        }
    }

    fun stop() {
        val manager = cm ?: return
        val cb = callback ?: return
        callback = null
        try {
            manager.unregisterNetworkCallback(cb)
        } catch (_: Throwable) {}
    }

    fun setOverrideMode(mode: NetworkOverrideMode) {
        prefs.edit().putString(KEY_OVERRIDE, mode.id).apply()
        refresh()
    }

    fun getOverrideMode(): NetworkOverrideMode {
        val id = prefs.getString(KEY_OVERRIDE, NetworkOverrideMode.AUTO.id) ?: NetworkOverrideMode.AUTO.id
        return NetworkOverrideMode.fromId(id)
    }

    fun refresh() {
        _status.value = computeStatus()
    }

    private fun computeStatus(): AdaptiveNetworkStatus {
        val override = getOverrideMode()
        val manager = cm
        if (manager == null) {
            return AdaptiveNetworkStatus(
                transportLabel = "Network",
                isMetered = false,
                isConnected = true,
                overrideMode = override,
                effectiveTier = resolveTier(override, isConnected = true, isWifi = false, isMetered = false, kbps = 2000)
            )
        }

        return try {
            val active = manager.activeNetwork
            val caps = active?.let { manager.getNetworkCapabilities(it) }
            val connected = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            val isMetered = !isWifi && (isCellular || !(caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ?: true))
            val kbps = caps?.linkDownstreamBandwidthKbps ?: 0

            val transport = when {
                !connected -> "Offline"
                isWifi -> "Wi-Fi"
                isCellular && kbps in 1..1500 -> "Cellular (Slow)"
                isCellular -> "Mobile Data"
                else -> "Connected"
            }

            val tier = resolveTier(override, connected, isWifi, isMetered, kbps)
            AdaptiveNetworkStatus(
                transportLabel = transport,
                isMetered = isMetered,
                isConnected = connected,
                downstreamKbps = kbps,
                overrideMode = override,
                effectiveTier = tier
            )
        } catch (_: Throwable) {
            AdaptiveNetworkStatus(
                overrideMode = override,
                effectiveTier = if (override == NetworkOverrideMode.DATA_SAVER) AdaptiveQualityTier.DATA_SAVER else AdaptiveQualityTier.BALANCED
            )
        }
    }

    private fun resolveTier(
        override: NetworkOverrideMode,
        isConnected: Boolean,
        isWifi: Boolean,
        isMetered: Boolean,
        kbps: Int
    ): AdaptiveQualityTier {
        if (!isConnected) return AdaptiveQualityTier.OFFLINE
        return when (override) {
            NetworkOverrideMode.DATA_SAVER -> AdaptiveQualityTier.DATA_SAVER
            NetworkOverrideMode.ULTRA_HD -> AdaptiveQualityTier.ULTRA_HD
            NetworkOverrideMode.AUTO -> when {
                kbps in 1..1800 -> AdaptiveQualityTier.DATA_SAVER
                isWifi && !isMetered -> AdaptiveQualityTier.ULTRA_HD
                isMetered -> AdaptiveQualityTier.BALANCED
                else -> AdaptiveQualityTier.BALANCED
            }
        }
    }

    companion object {
        private const val KEY_OVERRIDE = "network_override_mode"
    }
}
