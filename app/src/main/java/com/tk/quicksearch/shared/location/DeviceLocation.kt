package com.tk.quicksearch.shared.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

private const val PROVIDER_TIMEOUT_MS = 12_000L
private val RecentFixNanos = TimeUnit.MINUTES.toNanos(10)

/**
 * The device's current position from Android's own location service, so it also works without Google
 * Play services. The caller holds the location permission.
 */
internal object DeviceLocation {
    /** A fix no older than [maxAgeNanos] if there is one, else a new one. Null when none can be found. */
    suspend fun current(
        context: Context,
        maxAgeNanos: Long = RecentFixNanos,
    ): Location? =
        withContext(Dispatchers.IO) {
            val manager =
                context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    ?: return@withContext null
            if (!LocationManagerCompat.isLocationEnabled(manager)) return@withContext null
            val providers = usableProviders(context, manager)
            providers.firstNotNullOfOrNull { recentFix(manager, it, maxAgeNanos) }
                ?: providers.firstNotNullOfOrNull { provider ->
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { newFix(context, manager, provider) }
                }
        }

    /** The town and state at the position ("Austin, Texas"), or null without a geocoder or a match. */
    suspend fun placeName(
        context: Context,
        location: Location,
    ): String? =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            // The callback version needs Android 13; this one is fine off the main thread.
            @Suppress("DEPRECATION")
            val address =
                runCatching {
                    Geocoder(context, Locale.getDefault())
                        .getFromLocation(location.latitude, location.longitude, 1)
                        ?.firstOrNull()
                }.getOrNull() ?: return@withContext null
            listOfNotNull(
                address.locality ?: address.subAdminArea,
                address.adminArea ?: address.countryName,
            ).filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .ifEmpty { null }
        }

    /** Quickest first. Before Android 12, GPS needs precise access. */
    private fun usableProviders(
        context: Context,
        manager: LocationManager,
    ): List<String> {
        val hasPrecise =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        val isAndroid12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return listOfNotNull(
            if (isAndroid12) LocationManager.FUSED_PROVIDER else null,
            LocationManager.NETWORK_PROVIDER,
            if (isAndroid12 || hasPrecise) LocationManager.GPS_PROVIDER else null,
        ).filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
    }

    @SuppressLint("MissingPermission")
    private fun recentFix(
        manager: LocationManager,
        provider: String,
        maxAgeNanos: Long,
    ): Location? =
        runCatching { manager.getLastKnownLocation(provider) }
            .getOrNull()
            ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos <= maxAgeNanos }

    @SuppressLint("MissingPermission")
    private suspend fun newFix(
        context: Context,
        manager: LocationManager,
        provider: String,
    ): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            runCatching {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context),
                ) { location -> if (continuation.isActive) continuation.resume(location) }
            }.onFailure { if (continuation.isActive) continuation.resume(null) }
        }
}
