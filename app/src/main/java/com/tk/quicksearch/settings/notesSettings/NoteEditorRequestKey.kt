package com.tk.quicksearch.settings.notesSettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Key for the note editor that changes when a note is requested while the editor is already on
 * screen (a widget or notification tap with Quick Search left open on another note). The editor
 * loads its note only once, so re-keying it saves the current note on dispose and loads the new one.
 *
 * A request made before the editor opens (the normal path) is already counted when this is first
 * remembered, so it never re-keys a freshly opened editor.
 */
@Composable
fun rememberNoteEditorRequestKey(): Int {
    var editorKey by rememberSaveable { mutableIntStateOf(0) }
    val requestVersion = NotesNavigationMemory.requestVersion
    var lastSeenVersion by remember { mutableIntStateOf(requestVersion) }
    LaunchedEffect(requestVersion) {
        if (requestVersion == lastSeenVersion) return@LaunchedEffect
        lastSeenVersion = requestVersion
        if (NotesNavigationMemory.hasUnconsumedRequest()) editorKey++
    }
    return editorKey
}
