package com.tk.quicksearch.settings.notesSettings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

object NotesNavigationMemory {
    private var pendingNoteId: Long? = null
    private var hasPendingRequest: Boolean = false

    /** Bumped on every editor request, so an editor already on screen can tell one arrived. */
    var requestVersion by mutableIntStateOf(0)
        private set
    private var pendingHideEditorAppBar: Boolean = false
    private var pendingPinToNotification: Boolean = false

    fun setPendingNoteId(
        noteId: Long?,
        hideEditorAppBar: Boolean = false,
        pinToNotification: Boolean = false,
    ) {
        pendingNoteId = noteId
        pendingHideEditorAppBar = hideEditorAppBar
        pendingPinToNotification = pinToNotification
        hasPendingRequest = true
        requestVersion++
    }

    fun consumePendingNoteId(): Long? {
        val value = pendingNoteId
        pendingNoteId = null
        hasPendingRequest = false
        return value
    }

    /** True while a request (a note, or null for a new one) waits for an editor to load it. */
    fun hasUnconsumedRequest(): Boolean = hasPendingRequest

    fun consumeHideEditorAppBarRequest(): Boolean {
        val value = pendingHideEditorAppBar
        pendingHideEditorAppBar = false
        return value
    }

    fun consumePinToNotificationRequest(): Boolean {
        val value = pendingPinToNotification
        pendingPinToNotification = false
        return value
    }
}
