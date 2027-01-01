package com.tk.quicksearch.search.anniversary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import java.time.LocalDate

// The celebration popups shown before the release notes live in this package: Quick Search's
// anniversary and New Year. Each shows once per user, when an update arrives within its dates.
//
// To bring the anniversary back: set its isEnabled to true, move its dates, give it new preference
// keys (most users already have the 2026 ones set), and update anniversary_celebration_title and
// the cake's number-one candle, which both say 1 year.
//
// To remove them all: delete this package, the celebration lines in ReleaseNotesHandler and
// ReleaseNotesDrawer, the celebration preferences (KEY_*_CELEBRATION*), the anniversary_* and
// new_year_* strings, the CelebrationFlame colors, AppMotion.playfulBounce and SmoothInOutEasing,
// and AppBottomPopup's backgroundContent and dismissible if nothing else uses them.

/**
 * A celebration popup. [isEnabled] is its own on/off switch, separate from the hidden-features
 * flags: false turns it off for everyone, back arrow in the release notes included. [start] and
 * [end] are the first and last days, on the device's calendar, it can show. [seenKey] and
 * [showCountKey] are the preferences that record it, so each celebration shows on its own.
 */
enum class Celebration(
    internal val isEnabled: Boolean,
    private val start: LocalDate,
    private val end: LocalDate,
    internal val seenKey: String,
    internal val showCountKey: String,
) {
    Anniversary(
        isEnabled = false,
        start = LocalDate.of(2026, 12, 15),
        end = LocalDate.of(2027, 1, 31),
        seenKey = UiPreferences.KEY_HAS_SEEN_ANNIVERSARY_CELEBRATION,
        showCountKey = UiPreferences.KEY_ANNIVERSARY_CELEBRATION_SHOW_COUNT,
    ),
    NewYear(
        isEnabled = true,
        start = LocalDate.of(2027, 1, 1),
        end = LocalDate.of(2027, 1, 15),
        seenKey = UiPreferences.KEY_HAS_SEEN_NEW_YEAR_CELEBRATION,
        showCountKey = UiPreferences.KEY_NEW_YEAR_CELEBRATION_SHOW_COUNT,
    ),
    ;

    internal fun isRunning(today: LocalDate = LocalDate.now()): Boolean = !today.isBefore(start) && !today.isAfter(end)
}

/**
 * Most times the popup opens for a user who never taps its button. A safety cap: since the button
 * is the only way out, a device that crashes while drawing the popup would otherwise crash on
 * every launch until the celebration ends.
 */
private const val MaxShows = 3

/**
 * Decides when a celebration popup shows: once per user, before the release notes, while it is
 * enabled and today is within its dates. It counts as seen only once the user taps its See what's
 * new button, and stops after [MaxShows] openings either way.
 */
object AnniversaryCelebration {
    /** The celebration the release notes now showing start with, and can go back to, if any. */
    var current by mutableStateOf<Celebration?>(null)
        private set

    /**
     * Whether the popup has already been on screen this time, so a second surface (or one
     * recreated before it was closed) doesn't show it again: the release notes open on the notes,
     * with the back arrow.
     */
    var hasShownPopup = false
        private set

    private var preferences: UserAppPreferences? = null

    private fun isDue(celebration: Celebration, userPreferences: UserAppPreferences): Boolean =
        celebration.isEnabled &&
            celebration.isRunning() &&
            !userPreferences.hasSeenCelebration(celebration.seenKey) &&
            userPreferences.getCelebrationShowCount(celebration.showCountKey) < MaxShows

    /**
     * Called as the release notes are about to show. Includes the popup if this user is due to see
     * it. A second call while the same release notes are still open (another surface starting)
     * keeps the popup rather than dropping it mid-show.
     */
    fun prepareForReleaseNotes(userPreferences: UserAppPreferences) {
        if (current != null) return
        val due = Celebration.entries.firstOrNull { isDue(it, userPreferences) }
        // Counted before the popup draws, so an opening that crashes still counts.
        if (due != null) userPreferences.incrementCelebrationShowCount(due.showCountKey)
        preferences = userPreferences.takeIf { due != null }
        hasShownPopup = false
        current = due
    }

    /** Called once the popup is on screen, so another surface opening now skips it. */
    fun onPopupShown() {
        hasShownPopup = true
    }

    /**
     * Called when the user taps the popup's See what's new button; records that this user has seen
     * it, so it never comes back. The button is the only way to close the popup.
     */
    fun onSeeWhatsNewClicked() {
        current?.let { preferences?.setHasSeenCelebration(it.seenKey) }
    }

    /** Called when the release notes are acknowledged; reopening them later skips the popup. */
    fun onReleaseNotesClosed() {
        current = null
        hasShownPopup = false
        preferences = null
    }
}
