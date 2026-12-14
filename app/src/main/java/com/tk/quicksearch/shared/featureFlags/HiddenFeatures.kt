package com.tk.quicksearch.shared.featureFlags

import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot

/** Whether this device shows the features behind [FeatureFlag]. One switch covers all of them. */
object HiddenFeatures {
    /** The `feature_flag_` prefix keeps this key out of settings backups. */
    internal const val KEY_UNLOCKED = "feature_flag_hidden_features_unlocked"

    @Volatile
    private var prefs: SharedPreferences? = null

    /** Bumped on every change so composables that read [isUnlocked] recompose. */
    private val changes = mutableIntStateOf(0)

    val isUnlocked: Boolean
        get() {
            changes.intValue
            return prefs?.getBoolean(KEY_UNLOCKED, false) == true
        }

    /** Only keeps the reference, so it adds no disk read to startup. */
    internal fun attach(prefs: SharedPreferences) {
        this.prefs = prefs
    }

    /** Switches hidden features on or off and returns the new state. */
    internal fun toggle(): Boolean {
        val unlocked = !isUnlocked
        prefs?.edit()?.putBoolean(KEY_UNLOCKED, unlocked)?.apply()
        Snapshot.withMutableSnapshot { changes.intValue++ }
        return unlocked
    }
}

/** Counts quick taps on the version label; [onTap] returns true on the tap that completes a run. */
internal class HiddenFeaturesTapCounter {
    private var count = 0
    private var lastTapMs = 0L

    fun onTap(nowMs: Long): Boolean {
        count = if (count > 0 && nowMs - lastTapMs <= MAX_GAP_MS) count + 1 else 1
        lastTapMs = nowMs
        if (count < REQUIRED_TAPS) return false
        count = 0
        return true
    }

    companion object {
        const val REQUIRED_TAPS = 7
        const val MAX_GAP_MS = 1_000L
    }
}
