package com.tk.quicksearch.search.anniversary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import java.time.LocalDate

// Everything about Quick Search's first anniversary popup lives in this package. It shows once per
// user, before the release notes, when an update arrives between 15 Dec 2026 and 31 Jan 2027, and
// never after that.
//
// To remove it: delete this package, the anniversary lines in ReleaseNotesHandler and
// ReleaseNotesDrawer, the has-seen preference (KEY_HAS_SEEN_ANNIVERSARY_CELEBRATION), the
// anniversary_* strings, the CelebrationFlame colors, AppMotion.playfulBounce and SmoothInOutEasing,
// and AppBottomPopup's backgroundContent and dismissible if nothing else uses them.

/** Releases published on GitHub in Quick Search's first year: 1.0 through 5.4. */
internal const val AnniversaryUpdateCount = 43

/**
 * The anniversary popup's own on/off switch, separate from the hidden-features flags: false turns
 * it off for everyone, back arrow in the release notes included.
 */
private const val AnniversaryCelebrationEnabled = true

/** First and last days, on the device's calendar, the popup can show; both included. */
private val CelebrationStart: LocalDate = LocalDate.of(2026, 12, 15)
private val CelebrationEnd: LocalDate = LocalDate.of(2027, 1, 31)

/**
 * Most times the popup opens for a user who never taps its button. A safety cap: since the button
 * is the only way out, a device that crashes while drawing the popup would otherwise crash on
 * every launch until [CelebrationEnd].
 */
private const val MaxShows = 3

private fun isCelebrationRunning(today: LocalDate = LocalDate.now()): Boolean =
    !today.isBefore(CelebrationStart) && !today.isAfter(CelebrationEnd)

/**
 * Decides when the anniversary popup shows: once per user, before the release notes, while
 * [AnniversaryCelebrationEnabled] is on and today is within the celebration window. It counts as
 * seen only once the user taps its See what's new button, and stops after [MaxShows] openings
 * either way.
 */
object AnniversaryCelebration {
    /** Whether the release notes now showing start with, and can go back to, the anniversary popup. */
    var isPartOfReleaseNotes by mutableStateOf(false)
        private set

    /**
     * Whether the popup has already been on screen this time, so a second surface (or one
     * recreated before it was closed) doesn't show it again: the release notes open on the notes,
     * with the back arrow.
     */
    var hasShownPopup = false
        private set

    private var preferences: UserAppPreferences? = null

    private fun isDue(userPreferences: UserAppPreferences): Boolean =
        AnniversaryCelebrationEnabled &&
            isCelebrationRunning() &&
            !userPreferences.hasSeenAnniversaryCelebration() &&
            userPreferences.getAnniversaryCelebrationShowCount() < MaxShows

    /**
     * Called as the release notes are about to show. Includes the popup if this user is due to see
     * it. A second call while the same release notes are still open (another surface starting)
     * keeps the popup rather than dropping it mid-show.
     */
    fun prepareForReleaseNotes(userPreferences: UserAppPreferences) {
        if (isPartOfReleaseNotes) return
        val due = isDue(userPreferences)
        // Counted before the popup draws, so an opening that crashes still counts.
        if (due) userPreferences.incrementAnniversaryCelebrationShowCount()
        preferences = userPreferences.takeIf { due }
        hasShownPopup = false
        isPartOfReleaseNotes = due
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
        preferences?.setHasSeenAnniversaryCelebration()
    }

    /** Called when the release notes are acknowledged; reopening them later skips the popup. */
    fun onReleaseNotesClosed() {
        isPartOfReleaseNotes = false
        hasShownPopup = false
        preferences = null
    }
}
