package com.tk.quicksearch.search.apps.speedBump

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Per-app "SpeedBump" state.
 *
 * When an app is bumped, launching it from Quick Search first plays a short calming
 * interstitial that gives the user a chance to back out before the app opens.
 *
 * Kept as a lightweight façade over its own [android.content.SharedPreferences] file,
 * mirroring [com.tk.quicksearch.pinnedNotifications.PinnedNotifications], so the app
 * action menu can read and toggle it without extra state plumbing.
 */
object SpeedBump {
    /** How long the interstitial runs before the app is launched. */
    const val DELAY_MILLIS = 6_000L

    /** How long pausing SpeedBump for an app lasts. */
    const val PAUSE_MINUTES = 10

    /** How many times SpeedBump can be paused for the same app in one day. */
    const val MAX_PAUSES_PER_DAY = 3

    private const val PreferencesName = "speed_bump_state"
    private const val BumpedPackagesKey = "bumped_packages"
    private const val ExplainerSeenKey = "explainer_seen"
    private const val OutsideQuickSearchKey = "outside_quick_search_enabled"

    fun isEnabled(context: Context, packageName: String): Boolean =
        bumpedPackages(context).contains(packageName)

    fun shouldShow(context: Context, packageName: String): Boolean =
        isEnabled(context, packageName) && !isPaused(context, packageName)

    fun isPaused(context: Context, packageName: String): Boolean =
        prefs(context).getLong(pauseKey(packageName), 0L) > System.currentTimeMillis()

    fun pause(context: Context, packageName: String) {
        val expiresAt = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(PAUSE_MINUTES.toLong())
        val pausesToday = SpeedBumpPauseHistory.encode(LocalDate.now(), pausesToday(context, packageName) + 1)
        prefs(context)
            .edit()
            .putLong(pauseKey(packageName), expiresAt)
            .putString(pauseHistoryKey(packageName), pausesToday)
            .apply()
    }

    /**
     * How many times [packageName] was paused today. Turning SpeedBump off and on again keeps the
     * count, so it can't be used to get more pauses.
     */
    private fun pausesToday(context: Context, packageName: String): Int =
        SpeedBumpPauseHistory.countOn(
            LocalDate.now(),
            prefs(context).getString(pauseHistoryKey(packageName), null),
        )

    fun canPause(context: Context, packageName: String): Boolean =
        pausesToday(context, packageName) < MAX_PAUSES_PER_DAY

    /** Flips the bump for [packageName] and returns the resulting state. */
    fun toggle(context: Context, packageName: String): Boolean {
        val enabled = !isEnabled(context, packageName)
        setEnabled(context, packageName, enabled)
        return enabled
    }

    fun setEnabled(context: Context, packageName: String, enabled: Boolean) {
        val updated =
            bumpedPackages(context).toMutableSet().apply {
                if (enabled) add(packageName) else remove(packageName)
            }
        val editor = prefs(context).edit().putStringSet(BumpedPackagesKey, updated)
        if (!enabled) editor.remove(pauseKey(packageName))
        editor.apply()
    }

    fun bumpedPackages(context: Context): Set<String> =
        prefs(context).getStringSet(BumpedPackagesKey, emptySet()).orEmpty()

    /** True once the user has been shown the explainer for this feature. */
    fun hasSeenExplainer(context: Context): Boolean =
        prefs(context).getBoolean(ExplainerSeenKey, false)

    fun markExplainerSeen(context: Context) {
        prefs(context).edit().putBoolean(ExplainerSeenKey, true).apply()
    }

    /**
     * Whether bumped apps also get the pause when opened outside Quick Search (other launchers,
     * recents, notifications). Detection runs in the accessibility service, so it only takes
     * effect while that service is on.
     */
    fun isOutsideQuickSearchEnabled(context: Context): Boolean =
        prefs(context).getBoolean(OutsideQuickSearchKey, false)

    fun setOutsideQuickSearchEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(OutsideQuickSearchKey, enabled).apply()
    }

    /** Notifies [listener] whenever the bumped apps or the outside-Quick-Search switch change. */
    fun registerChangeListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) = prefs(context).registerOnSharedPreferenceChangeListener(listener)

    fun unregisterChangeListener(
        context: Context,
        listener: SharedPreferences.OnSharedPreferenceChangeListener,
    ) = prefs(context).unregisterOnSharedPreferenceChangeListener(listener)

    private fun pauseKey(packageName: String) = "paused_until_$packageName"

    private fun pauseHistoryKey(packageName: String) = "pause_history_$packageName"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
}
