package com.tk.quicksearch.shared.util

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings

@Volatile
private var cachedDefaultAssistantStatus: Boolean? = null

@Volatile
private var defaultAssistantStatusResolvedAtMs = 0L

// The default assistant role can't change while the user stays inside the app, so reuse recent
// lookups across keystrokes and resume observers instead of hammering RoleManager/Settings IPC.
private const val DEFAULT_ASSISTANT_STATUS_REUSE_MS = 2_000L

/** Ends the reuse window so the next check asks the system again (e.g. after returning from system settings). */
fun expireDefaultDigitalAssistantStatusReuse() {
    defaultAssistantStatusResolvedAtMs = 0L
}

/** Returns the last resolved assistant role status without doing IPC during composition. */
fun Context.cachedDefaultDigitalAssistantStatus(): Boolean = cachedDefaultAssistantStatus ?: false

/**
 * Helpers for determining whether this app is configured as the system assistant.
 */
fun Context.isDefaultDigitalAssistant(): Boolean {
    val now = SystemClock.elapsedRealtime()
    cachedDefaultAssistantStatus?.let { cached ->
        val resolvedAtMs = defaultAssistantStatusResolvedAtMs
        if (resolvedAtMs != 0L && now - resolvedAtMs in 0 until DEFAULT_ASSISTANT_STATUS_REUSE_MS) {
            return cached
        }
    }
    val result = resolveDefaultDigitalAssistantStatus()
    cachedDefaultAssistantStatus = result
    defaultAssistantStatusResolvedAtMs = now
    return result
}

private fun Context.resolveDefaultDigitalAssistantStatus(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true) {
            return true
        }
    }

    val assistantSetting =
        Settings.Secure.getString(contentResolver, "assistant")
    return assistantSetting?.startsWith(packageName) == true
}

/**
 * The package of the app the user picked as their digital assistant, or null if none is set or
 * the setting can't be read. The voice interaction service is what Assistant settings change;
 * the older "assistant" setting is often left empty.
 */
fun Context.defaultAssistantPackage(): String? =
    listOf("voice_interaction_service", "assistant")
        .firstNotNullOfOrNull { key ->
            runCatching { Settings.Secure.getString(contentResolver, key) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { ComponentName.unflattenFromString(it)?.packageName }
        }

/**
 * Whether [this] intent opens Quick Search as an assistant: ACTION_ASSIST from the system's
 * assistant gesture, or ACTION_VOICE_COMMAND from entry points such as the Accessibility Menu.
 */
fun Intent?.isAssistantLaunch(): Boolean =
    this?.action == Intent.ACTION_ASSIST || this?.action == Intent.ACTION_VOICE_COMMAND
