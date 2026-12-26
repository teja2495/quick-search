package com.tk.quicksearch.search.noted

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.NotedItem
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.shared.time.ScheduleRepeat

/*
 * Published builds (standard and fdroid) have no Noted integration. These stand-ins do nothing, so
 * shared code compiles without it. The real code, with the same names, is in src/personal.
 */

internal val notedSectionLabelRes = R.string.section_notes
internal val notedSearchHintRes = R.string.search_hint_notes
internal val notedReminderSetRes = R.string.section_reminders

object NotedIntegration {
    const val isAvailable = false
    val packageName: String? = null

    fun refresh(context: Context): Boolean = false

    fun ensureChecked(context: Context): Boolean = false
}

object NotedHiddenCalendarEvents {
    fun namesBlocking(context: Context): Set<String> = emptySet()

    fun isHidden(title: String, names: Set<String>): Boolean = false

    fun invalidate() = Unit
}

class NotedRepository(
    context: Context,
) {
    suspend fun search(query: String): List<NotedItem> = emptyList()

    suspend fun dueTasks(): List<NotedItem> = emptyList()

    fun setTaskCompletedBlocking(taskId: String, completed: Boolean): Boolean = false

    fun createTaskInBackground(
        title: String,
        dueAtMillis: Long,
        isDueTimeSet: Boolean,
        repeat: ScheduleRepeat? = null,
        playRingtone: Boolean = false,
        onResult: (added: Boolean) -> Unit,
    ) = onResult(false)
}

internal abstract class NotedEndAlias {
    abstract val aliasTargetId: String

    companion object {
        val all: List<NotedEndAlias> = emptyList()

        fun activeAliasesById(context: Context): Map<String, String> = emptyMap()

        fun sendIfTriggered(context: Context, query: String, onAdded: () -> Unit) = Unit

        fun openIfTriggered(context: Context, query: String, onOpened: () -> Unit) = Unit
    }
}

internal object NotedToDoListAlias {
    fun isShowing(query: String): Boolean = false
}

@Composable
internal fun NotedToDoCard(showWallpaperBackground: Boolean) = Unit

internal object NotedQuickNoteMirror {
    fun withNotedText(context: Context, note: NoteInfo): NoteInfo = note

    fun save(context: Context, text: String): Boolean = false
}

internal fun List<NoteInfo>.withoutQuickNoteWhileNoted(notesRepository: NotesRepository): List<NoteInfo> = this

internal object NotedLauncher {
    fun open(context: Context, item: NotedItem): Boolean = false

    fun open(context: Context, kind: NotedItem.Kind, id: String): Boolean = false
}

internal data class NotedGlanceTask(
    val item: NotedItem,
    val reminder: ReminderInfo,
) {
    val key: String get() = item.id
}

internal object NotedGlanceTasks {
    fun load(
        context: Context,
        nowMillis: Long,
        isShown: Boolean,
        isTomorrowShown: Boolean,
    ): List<NotedGlanceTask> = emptyList()

    fun visibleAt(
        context: Context,
        tasks: List<NotedGlanceTask>,
        nowMillis: Long,
        isTomorrowShown: Boolean,
    ): List<NotedGlanceTask> = emptyList()

    fun all(context: Context): List<NotedGlanceTask> = emptyList()

    fun find(context: Context, taskId: String): NotedGlanceTask? = null

    fun dismiss(context: Context, task: NotedGlanceTask) = Unit

    fun completeInBackground(context: Context, taskId: String) = Unit

    fun upcomingAsReminders(context: Context, limit: Int): List<ReminderInfo> = emptyList()

    fun byReminderIds(context: Context, reminderIds: Collection<Long>): List<ReminderInfo> = emptyList()

    fun reminderIdFor(taskId: String): Long = 0L

    fun asPinnedReminder(item: NotedItem): ReminderInfo? = null
}

data class NotedSectionParams(
    val onItemClick: (NotedItem) -> Unit,
    val iconPackPackage: String? = null,
)

val LocalNotedSectionParams = compositionLocalOf<NotedSectionParams?> { null }

@Composable
internal fun NotedRow(
    item: NotedItem,
    onClick: (NotedItem) -> Unit,
    iconPackPackage: String?,
    isPredicted: Boolean = false,
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
) = Unit

@Composable
internal fun NotedTaskRelativeDateText(item: NotedItem) = Unit

@Composable
internal fun NotedAppIcon(
    iconPackPackage: String?,
    modifier: Modifier = Modifier,
) = Unit

@Composable
internal fun notedSubtitle(item: NotedItem): String? = null

@Composable
internal fun isNotedSettingVisible(): Boolean = false

@Composable
internal fun NotedIntegrationSettingTile(index: Int, count: Int) = Unit
