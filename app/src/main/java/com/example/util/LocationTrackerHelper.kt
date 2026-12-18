package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class CapturedLocation(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val accuracyMeters: Float = 0f
)

object LocationTrackerHelper {
    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): CapturedLocation? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val candidateProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
            if (isEmpty()) add(LocationManager.PASSIVE_PROVIDER)
        }

        val freshLocation: Location? = withTimeoutOrNull(6_500L) {
            coroutineScope {
                val jobs = candidateProviders.map { provider ->
                    async { requestSingleProviderFix(context, lm, provider) }
                }
                var bestFix: Location? = null
                val remaining = jobs.toMutableList()
                while (remaining.isNotEmpty()) {
                    val result = select<Pair<kotlinx.coroutines.Deferred<Location?>, Location?>> {
                        remaining.forEach { d ->
                            d.onAwait { loc -> d to loc }
                        }
                    }
                    remaining.remove(result.first)
                    val loc = result.second
                    if (loc != null) {
                        bestFix = loc
                        remaining.forEach { it.cancel() }
                        break
                    }
                }
                bestFix
            }
        }

        val resolved = freshLocation ?: run {
            val providers = try { lm.getProviders(true) } catch (_: Exception) { emptyList() }
            var best: Location? = null
            for (p in providers) {
                val cand = try { lm.getLastKnownLocation(p) } catch (_: Exception) { null }
                if (cand != null && (best == null || cand.time > best.time - 60_000L && cand.accuracy < best.accuracy)) {
                    best = cand
                }
            }
            best
        } ?: return null

        val label = resolveAddressLabel(context, resolved.latitude, resolved.longitude)
        return CapturedLocation(
            latitude = resolved.latitude,
            longitude = resolved.longitude,
            label = label,
            accuracyMeters = resolved.accuracy
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleProviderFix(
        context: Context,
        lm: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(
                lm,
                provider,
                signal,
                ContextCompat.getMainExecutor(context)
            ) { loc ->
                if (cont.isActive) cont.resume(loc)
            }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private suspend fun resolveAddressLabel(context: Context, lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        val fallback = "%.5f, %.5f".format(Locale.US, lat, lng)
        try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(2500L) {
                    suspendCancellableCoroutine { cont ->
                        try {
                            geocoder.getFromLocation(lat, lng, 1) { addresses ->
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }
                        } catch (_: Throwable) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }

            if (addr != null) {
                listOfNotNull(addr.featureName, addr.subLocality, addr.locality, addr.countryName)
                    .distinct()
                    .take(3)
                    .joinToString(", ")
                    .ifBlank { fallback }
            } else {
                fallback
            }
        } catch (_: Throwable) {
            fallback
        }
    }

    fun openInMaps(context: Context, lat: Double, lng: Double, label: String) {
        val encodedLabel = Uri.encode(label.ifBlank { "Shared Location" })
        val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($encodedLabel)")
        val intent = Intent(Intent.ACTION_VIEW, geoUri)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            try {
                val webUri = Uri.parse("https://maps.google.com/?q=$lat,$lng")
                context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
            } catch (_: Throwable) {
                Toast.makeText(context, "No maps or browser app found on device", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
