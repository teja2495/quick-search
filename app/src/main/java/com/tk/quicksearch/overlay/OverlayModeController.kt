package com.tk.quicksearch.overlay

import android.content.Context
import android.content.Intent
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.app.navigation.RootDestination
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.widgets.searchWidget.MicAction
import java.lang.ref.WeakReference

object OverlayModeController {
    const val EXTRA_FORCE_NORMAL_LAUNCH = "overlay_force_normal_launch"
    const val EXTRA_OPEN_SETTINGS = "overlay_open_settings"
    const val EXTRA_OPEN_SETTINGS_DETAIL = "overlay_open_settings_detail"
    const val EXTRA_OPEN_NOTE_ID = "overlay_open_note_id"
    const val EXTRA_OPEN_PAGE = "overlay_open_page"
    const val EXTRA_START_VOICE_SEARCH = "overlay_start_voice_search"
    const val EXTRA_MIC_ACTION = "overlay_mic_action"
    const val EXTRA_ANIMATION_TOKEN = "overlay_animation_token"
    const val EXTRA_INITIAL_QUERY = "overlay_initial_query"
    const val EXTRA_RETURN_TO_OVERLAY = "overlay_return_to_overlay"
    const val EXTRA_OVERLAY_RETURN_QUERY = "overlay_return_query"
    const val EXTRA_PINNED_GLANCE_ONLY = "overlay_pinned_glance_only"
    const val EXTRA_ANCHOR_X = "overlay_anchor_x"

    private var activeOverlay: WeakReference<OverlayActivity>? = null

    internal fun onOverlayCreated(activity: OverlayActivity) {
        activeOverlay = WeakReference(activity)
    }

    internal fun onOverlayDestroyed(activity: OverlayActivity) {
        if (activeOverlay?.get() === activity) {
            activeOverlay = null
        }
    }

    fun startOverlay(
        context: Context,
        startVoiceSearch: Boolean = false,
        micAction: MicAction = MicAction.DEFAULT_VOICE_SEARCH,
        initialQuery: String? = null,
        // Shows only pinned and At a Glance items: no search bar, engines or search history.
        pinnedGlanceOnly: Boolean = false,
        // Screen x in px the pinned glance popup's arrow points at (the tapped notch).
        anchorX: Int? = null,
    ) {
        val intent =
            Intent(context, OverlayActivity::class.java).apply {
                putExtra(EXTRA_PINNED_GLANCE_ONLY, pinnedGlanceOnly)
                anchorX?.let { putExtra(EXTRA_ANCHOR_X, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_START_VOICE_SEARCH, startVoiceSearch)
                putExtra(EXTRA_MIC_ACTION, micAction.value)
                putExtra(EXTRA_ANIMATION_TOKEN, System.currentTimeMillis())
                initialQuery?.let { putExtra(EXTRA_INITIAL_QUERY, it) }
            }
        context.startActivity(intent)
    }

    fun stopOverlay() {
        activeOverlay?.get()?.takeUnless { it.isFinishing }?.finish()
    }

    fun openMainActivity(
        context: Context,
        openSettings: Boolean = false,
        settingsDetailType: SettingsDetailType? = null,
        noteId: Long? = null,
        initialQuery: String? = null,
        openPage: RootDestination? = null,
        // Leaving Settings, All Apps or the Widgets panel goes back to the overlay the user came from.
        returnToOverlay: Boolean = true,
        // Query the overlay had when it was left, typed back in when the user returns to it.
        overlayReturnQuery: String? = null,
    ) {
        context.startActivity(
            createMainActivityIntent(
                context = context,
                openSettings = openSettings,
                settingsDetailType = settingsDetailType,
                noteId = noteId,
                initialQuery = initialQuery,
                openPage = openPage,
                returnToOverlay = returnToOverlay,
                overlayReturnQuery = overlayReturnQuery,
            ),
        )
    }

    /** The intent [openMainActivity] starts, for surfaces that launch it through a PendingIntent. */
    fun createMainActivityIntent(
        context: Context,
        openSettings: Boolean = false,
        settingsDetailType: SettingsDetailType? = null,
        noteId: Long? = null,
        initialQuery: String? = null,
        openPage: RootDestination? = null,
        returnToOverlay: Boolean = true,
        overlayReturnQuery: String? = null,
    ): Intent =
        Intent(context, MainActivity::class.java).apply {
            action =
                if (openSettings || openPage != null) {
                    Intent.ACTION_MAIN
                } else {
                    MainActivity.ACTION_OPEN_FULL_SCREEN
                }
            putExtra(EXTRA_FORCE_NORMAL_LAUNCH, true)
            putExtra(EXTRA_OPEN_SETTINGS, openSettings)
            openPage?.let { putExtra(EXTRA_OPEN_PAGE, it.name) }
            putExtra(EXTRA_RETURN_TO_OVERLAY, returnToOverlay)
            overlayReturnQuery?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_OVERLAY_RETURN_QUERY, it) }
            settingsDetailType?.let { putExtra(EXTRA_OPEN_SETTINGS_DETAIL, it.name) }
            noteId?.let { putExtra(EXTRA_OPEN_NOTE_ID, it) }
            initialQuery?.takeIf { it.isNotBlank() }?.let { putExtra("query", it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
}
