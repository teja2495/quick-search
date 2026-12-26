package com.tk.quicksearch.search.noted

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.tk.quicksearch.tools.tickTick.TickTickTaskHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Opens the "Shopping List" list in the TickTick app. */
internal object TickTickShoppingList {
    private const val TAG = "TickTickShoppingList"
    private const val LIST_NAME = "shopping list"
    // TickTick's own provider, read-only: its lists with the local ids its deep links take.
    private const val LISTS_URI = "content://com.ticktick.task.data/tasklist"
    private const val COLUMN_ID = "ID"
    private const val COLUMN_NAME = "NAME"
    private const val LIST_DEEP_LINK = "ticktick://v2/list/"
    private const val LIST_LOOKUP_TIMEOUT_MS = 1_500L

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    /** Whether [name] is the shopping list's, ignoring case and any emoji TickTick keeps in list names. */
    fun isListName(name: String): Boolean =
        name.filter { it.isLetterOrDigit() || it.isWhitespace() }.trim().equals(LIST_NAME, ignoreCase = true)

    /**
     * Opens the list in the TickTick app, or TickTick's start screen when the list can't be found.
     * [onOpened] runs on the main thread once either is started. Returns false when TickTick isn't installed.
     */
    fun open(context: Context, onOpened: () -> Unit = {}): Boolean {
        val launchIntent =
            context.packageManager.getLaunchIntentForPackage(TickTickTaskHandler.PACKAGE_NAME) ?: return false
        val appContext = context.applicationContext
        scope.launch {
            // Its own job, so a slow TickTick start is abandoned at the timeout instead of awaited.
            val lookup = scope.async(Dispatchers.IO) { localListId(appContext) }
            val listId = withTimeoutOrNull(LIST_LOOKUP_TIMEOUT_MS) { lookup.await() }
            val listIntent =
                listId?.let {
                    Intent(Intent.ACTION_VIEW, Uri.parse(LIST_DEEP_LINK + it))
                        .setPackage(TickTickTaskHandler.PACKAGE_NAME)
                }
            val opened =
                (listIntent != null && start(appContext, listIntent)) || start(appContext, launchIntent)
            if (opened) onOpened()
        }
        return true
    }

    private fun start(context: Context, intent: Intent): Boolean =
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }

    private fun localListId(context: Context): Long? =
        runCatching {
            context.contentResolver
                .query(Uri.parse(LISTS_URI), arrayOf(COLUMN_ID, COLUMN_NAME), null, null, null)
                ?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(COLUMN_ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(COLUMN_NAME)
                    while (cursor.moveToNext()) {
                        if (isListName(cursor.getString(nameColumn).orEmpty())) return@use cursor.getLong(idColumn)
                    }
                    null
                }
        }.onFailure { Log.w(TAG, "TickTick list lookup failed: ${it.javaClass.simpleName}") }.getOrNull()
}
