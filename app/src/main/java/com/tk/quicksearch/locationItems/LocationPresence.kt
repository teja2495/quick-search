package com.tk.quicksearch.locationItems

import android.content.Context
import android.os.SystemClock
import com.tk.quicksearch.shared.location.DeviceLocation
import com.tk.quicksearch.shared.permissions.hasPreciseLocationPermission
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Which saved areas the user is in, shared by every surface. It is only checked while Home is on
 * screen, never in the background, and nothing about it is stored.
 */
internal object LocationPresence {
    /** How often to look again while Home stays open. */
    val RefreshIntervalMs = TimeUnit.MINUTES.toMillis(2)

    private val FixMaxAgeNanos = TimeUnit.SECONDS.toNanos(90)

    /** Past this, the last answer says nothing about now, so it isn't shown while a new one loads. */
    private val StaleAfterMs = TimeUnit.MINUTES.toMillis(15)

    private val currentAreas = MutableStateFlow<Set<LocationArea>>(emptySet())
    val areas: StateFlow<Set<LocationArea>> = currentAreas.asStateFlow()

    private val mutex = Mutex()
    private var checkedAtMs = 0L

    suspend fun refresh(
        context: Context,
        candidates: Set<LocationArea>,
    ) = mutex.withLock {
        if (candidates.isEmpty() || !hasPreciseLocationPermission(context)) {
            currentAreas.value = emptySet()
            return@withLock
        }
        if (SystemClock.elapsedRealtime() - checkedAtMs > StaleAfterMs) currentAreas.value = emptySet()
        val fix = DeviceLocation.current(context, FixMaxAgeNanos) ?: return@withLock
        val previous = currentAreas.value
        currentAreas.value =
            candidates.filterTo(mutableSetOf()) { area ->
                area.contains(fix.latitude, fix.longitude, fix.accuracy, wasInside = area in previous)
            }
        checkedAtMs = SystemClock.elapsedRealtime()
    }
}
