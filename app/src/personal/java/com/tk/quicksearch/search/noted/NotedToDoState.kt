package com.tk.quicksearch.search.noted

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.models.NotedItem
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.DONE_UNDO_WINDOW_MILLIS
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.ui.components.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class ToDoRowState(
    val item: NotedItem,
    val isDone: Boolean,
)

/** A just-toggled task, kept at the [index] its row had while Noted saves it and it can be undone. */
internal data class HeldToDo(
    val index: Int,
    val item: NotedItem,
    val isDone: Boolean,
)

/** The [open] tasks, with each [held] one at its old place whether or not Noted still lists it. */
internal fun toDoRows(open: List<NotedItem>, held: Collection<HeldToDo>): List<ToDoRowState> {
    val heldIds = held.mapTo(mutableSetOf()) { it.item.id }
    val rows = open.filterNot { it.id in heldIds }.mapTo(mutableListOf()) { ToDoRowState(it, isDone = false) }
    held.sortedBy { it.index }.forEach { rows.add(it.index.coerceIn(0, rows.size), ToDoRowState(it.item, it.isDone)) }
    return rows
}

@Stable
internal class NotedToDoState(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val repository = NotedRepository(appContext)
    private var open by mutableStateOf<List<NotedItem>?>(null)
    private var held by mutableStateOf(emptyMap<String, HeldToDo>())
    private val heldJobs = mutableMapOf<String, Job>()

    /** Noted could not share its To Do list, for example because it is an older version. */
    var isUnavailable by mutableStateOf(false)
        private set

    /** Null until the list first loads. */
    val rows: List<ToDoRowState>? by derivedStateOf { open?.let { toDoRows(it, held.values) } }

    suspend fun load() {
        val items = repository.toDoItems()
        isUnavailable = items == null && open == null
        if (items != null) open = items
    }

    fun setDone(item: NotedItem, isDone: Boolean) {
        val index = held[item.id]?.index ?: rows.orEmpty().indexOfFirst { it.item.id == item.id }
        if (index < 0) return
        held = held + (item.id to HeldToDo(index, item, isDone))
        heldJobs.remove(item.id)?.cancel()
        heldJobs[item.id] =
            scope.launch {
                val saved = saveCompleted(repository, item.id, isDone).await()
                if (!saved) {
                    AppMessages.show(appContext, R.string.noted_to_do_update_failed)
                } else if (isDone) {
                    delay(DONE_UNDO_WINDOW_MILLIS)
                }
                // Read the list again first, so dropping the held row never shows a stale one.
                load()
                held = held - item.id
                heldJobs.remove(item.id)
            }
    }

    private companion object {
        /** Outlives the screen, so a check is saved even when search closes right after it. One at a
         * time, so checking and unchecking a task reach Noted in that order. */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        fun saveCompleted(repository: NotedRepository, taskId: String, completed: Boolean) =
            saveScope.async {
                repository.setTaskCompletedBlocking(taskId, completed)
                    .also { saved -> if (saved) ReminderRepository.notifyChanged() }
            }
    }
}

/** Loads the list, and again on resume and whenever reminders or Noted's dated tasks change. */
@Composable
internal fun rememberNotedToDoState(): NotedToDoState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(context) { NotedToDoState(context, scope) }
    val resumeKey = rememberResumeRefreshKey()
    val changes by ReminderRepository.changes.collectAsState()
    LaunchedEffect(state, resumeKey, changes) { state.load() }
    return state
}
