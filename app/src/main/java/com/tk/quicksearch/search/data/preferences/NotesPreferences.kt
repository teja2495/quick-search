package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicLong

class NotesPreferences(
    context: Context,
) : BasePreferences(context) {
    init {
        registerPinnedNotesListener(prefs)
    }

    fun getPinnedNoteIds(): Set<Long> {
        val version = pinnedNoteIdsVersion.get()
        cachedPinnedNoteIds?.let { (cachedVersion, ids) ->
            if (cachedVersion == version) return ids
        }
        val parsed = getPinnedLongItems(BasePreferences.KEY_PINNED_NOTE_IDS)
        cachedPinnedNoteIds = version to parsed
        return parsed
    }

    fun getPinnedNoteOrder(): List<Long> =
        getStringListPref(BasePreferences.KEY_PINNED_NOTE_ORDER).mapNotNull { it.toLongOrNull() }

    fun setPinnedNoteOrder(order: List<Long>): List<Long> =
        order.distinct().also {
            setStringListPref(BasePreferences.KEY_PINNED_NOTE_ORDER, it.map(Long::toString))
        }

    fun pinNote(noteId: Long): Set<Long> =
        pinLongItem(BasePreferences.KEY_PINNED_NOTE_IDS, noteId).also { updated ->
            val version = pinnedNoteIdsVersion.incrementAndGet()
            cachedPinnedNoteIds = version to updated
            if (noteId !in getPinnedNoteOrder()) {
                setPinnedNoteOrder(getPinnedNoteOrder() + noteId)
            }
        }

    fun unpinNote(noteId: Long): Set<Long> =
        unpinLongItem(BasePreferences.KEY_PINNED_NOTE_IDS, noteId).also { updated ->
            val version = pinnedNoteIdsVersion.incrementAndGet()
            cachedPinnedNoteIds = version to updated
            setPinnedNoteOrder(getPinnedNoteOrder().filterNot { it == noteId })
        }

    fun nextNoteId(): Long {
        val next = prefs.getLong(BasePreferences.KEY_NOTE_ID_COUNTER, 1L)
        prefs.edit().putLong(BasePreferences.KEY_NOTE_ID_COUNTER, next + 1L).apply()
        return next
    }

    fun ensureNoteIdCounterAtLeast(nextCandidate: Long) {
        val current = prefs.getLong(BasePreferences.KEY_NOTE_ID_COUNTER, 1L)
        if (nextCandidate > current) {
            prefs.edit().putLong(BasePreferences.KEY_NOTE_ID_COUNTER, nextCandidate).apply()
        }
    }

    fun getQuickNoteId(): Long = prefs.getLong(BasePreferences.KEY_QUICK_NOTE_ID, -1L)

    fun setQuickNoteId(noteId: Long) {
        prefs.edit().putLong(BasePreferences.KEY_QUICK_NOTE_ID, noteId).apply()
    }

    fun isQuickNoteEnabled(): Boolean =
        prefs.getBoolean(BasePreferences.KEY_QUICK_NOTE_ENABLED, true)

    fun setQuickNoteEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(BasePreferences.KEY_QUICK_NOTE_ENABLED, enabled).apply()
    }

    private companion object {
        val pinnedNoteIdsVersion = AtomicLong()

        @Volatile
        var cachedPinnedNoteIds: Pair<Long, Set<Long>>? = null

        val pinnedNotesListener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == BasePreferences.KEY_PINNED_NOTE_IDS) {
                    pinnedNoteIdsVersion.incrementAndGet()
                }
            }

        @Volatile
        var listenerRegistered = false

        fun registerPinnedNotesListener(prefs: SharedPreferences) {
            if (listenerRegistered) return
            synchronized(this) {
                if (listenerRegistered) return
                prefs.registerOnSharedPreferenceChangeListener(pinnedNotesListener)
                listenerRegistered = true
            }
        }
    }
}
