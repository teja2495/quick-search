package com.tk.quicksearch.search.noted

import android.content.Context
import android.os.SystemClock
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.AliasPreferences
import com.tk.quicksearch.search.data.preferences.SearchCustomizationStore
import com.tk.quicksearch.search.utils.lowercaseRange
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import com.tk.quicksearch.shared.ui.components.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An alias set under More Options > Noted Integration, which works only while that toggle is on.
 * Unlike other aliases, it fires as soon as its last letter is typed, even when "trigger after
 * space" is on.
 */
internal abstract class NotedAlias(
    /** The alias's target id in [AliasPreferences]; it is stored and backed up like other aliases. */
    val aliasTargetId: String,
    /** Used until the user saves or clears an alias; a cleared alias stays cleared. */
    private val defaultAlias: String,
) {
    private class CachedAlias(
        val storeVersion: Long,
        val raw: String,
        val codes: Set<String>,
    )

    @Volatile
    private var cached: CachedAlias? = null

    private fun currentAlias(context: Context): CachedAlias {
        val version = SearchCustomizationStore.version
        val existing = cached
        if (existing != null && existing.storeVersion == version) return existing
        val loaded = AliasPreferences(context).getAliasCode(aliasTargetId) ?: defaultAlias
        val codes = splitAliasCodes(loaded).toSet()
        return CachedAlias(version, loaded, codes).also { cached = it }
    }

    /** Whether [word], in lowercase, is one of this alias's codes. */
    protected fun matches(context: Context, word: String): Boolean = word in currentAlias(context).codes

    /**
     * The saved alias, [defaultAlias] when never set, or "" when cleared. Cached per customization
     * store version so every keystroke reads from memory while still reflecting imports.
     */
    fun get(context: Context): String = currentAlias(context).raw

    /**
     * The alias keyed by [aliasTargetId] while the Noted Integration toggle is on, for alias and
     * trigger conflict checks; empty while it is off, since the alias does nothing then.
     */
    fun activeAliasById(context: Context): Map<String, String> {
        if (!NotedIntegration.isEnabled(context)) return emptyMap()
        val code = get(context)
        return if (code.isEmpty()) emptyMap() else mapOf(aliasTargetId to code)
    }

    fun set(context: Context, code: String) {
        val preferences = AliasPreferences(context)
        preferences.setAliasCode(aliasTargetId, code)
        val stored = preferences.getAliasCode(aliasTargetId).orEmpty()
        cached = CachedAlias(SearchCustomizationStore.version, stored, splitAliasCodes(stored).toSet())
    }
}

/** An alias typed at the end of a query that sends the text before it to Noted. */
internal abstract class NotedEndAlias(
    aliasTargetId: String,
    defaultAlias: String,
) : NotedAlias(aliasTargetId, defaultAlias) {
    protected abstract val addedMessage: Int
    protected abstract val failedMessage: Int

    /** Hands [text] to Noted. Returns whether Noted took it. */
    protected abstract suspend fun send(repository: NotedRepository, text: String): Boolean

    private fun dispatchSend(context: Context, text: String, onAdded: () -> Unit) {
        val appContext = context.applicationContext
        val startedAt = SystemClock.uptimeMillis()
        scope.launch {
            val added = send(NotedRepository(appContext), text)
            AppMessages.show(appContext, if (added) addedMessage else failedMessage)
            if (!added) return@launch
            // Leave the search bar a frame or so to see the typed query applied before clearing it.
            delay(MIN_CLEAR_DELAY_MS - (SystemClock.uptimeMillis() - startedAt))
            onAdded()
        }
    }

    companion object {
        private const val MIN_CLEAR_DELAY_MS = 100L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private val endAliases: List<NotedEndAlias> = listOf(NotedQuickNoteAlias, NotedTaskAlias)

        /** Every Noted alias, in the order their pills show. */
        val all: List<NotedAlias> = endAliases + NotedToDoListAlias + ShoppingListTrigger

        /** [activeAliasById] of every Noted alias. */
        fun activeAliasesById(context: Context): Map<String, String> =
            all.fold(emptyMap()) { acc, alias -> acc + alias.activeAliasById(context) }

        /**
         * When [query] ends with a Noted alias after other text, sends the text before it to Noted
         * (keeping line breaks) and shows a toast with the result. [onAdded] runs on the main thread
         * once Noted took it; on failure the query stays, so nothing typed is lost.
         *
         * Call it after the query itself was applied: the search bar ignores a shorter query while its
         * last keystroke is unacknowledged, so an immediate clear would be dropped as a stale echo.
         */
        fun sendIfTriggered(context: Context, query: String, onAdded: () -> Unit) {
            if (!NotedIntegration.isEnabled(context)) return
            val trimmed = query.trimEnd()
            val lastWordStart = trimmed.indexOfLast { it.isWhitespace() } + 1
            if (lastWordStart == 0) return
            val lastWord = trimmed.lowercaseRange(lastWordStart)
            val alias = endAliases.firstOrNull { it.matches(context, lastWord) } ?: return
            val text = trimmed.substring(0, lastWordStart).trim()
            if (text.isNotEmpty()) alias.dispatchSend(context, text, onAdded)
        }

        /** Opens the shopping list when [query] is just its trigger. [onOpened] runs once it opened. */
        fun openIfTriggered(context: Context, query: String, onOpened: () -> Unit) =
            ShoppingListTrigger.openIfTriggered(context, query, onOpened)
    }
}

/** "nn": puts the query at the top of Noted's Quick Note. */
internal object NotedQuickNoteAlias : NotedEndAlias(aliasTargetId = "noted_quick_note", defaultAlias = "nn") {
    override val addedMessage = R.string.noted_quick_note_added
    override val failedMessage = R.string.noted_quick_note_failed

    override suspend fun send(repository: NotedRepository, text: String) = repository.addToQuickNote(text)
}

/** "ntt": adds the query as an unscheduled task to Noted's To Do list. */
internal object NotedTaskAlias : NotedEndAlias(aliasTargetId = "noted_task", defaultAlias = "ntt") {
    override val addedMessage = R.string.noted_task_added
    override val failedMessage = R.string.noted_task_failed

    override suspend fun send(repository: NotedRepository, text: String) =
        repository.createTask(text, dueAtMillis = null, isDueTimeSet = false)
}

/** "td": typed on its own, shows the open tasks of Noted's To Do list in place of the results. */
internal object NotedToDoListAlias : NotedAlias(aliasTargetId = "noted_to_do_list", defaultAlias = "td") {
    /**
     * Whether [query] shows [NotedToDoCard]. Reads only memory, so UI code can ask while composing;
     * the context comes from the availability check that every query runs first.
     */
    fun isShowing(query: String): Boolean {
        val word = query.trim()
        if (word.isEmpty()) return false
        val context = NotedIntegration.checkedContext ?: return false
        return matches(context, word.lowercase()) && NotedIntegration.isEnabled(context)
    }
}

/** "ng": typed on its own, opens the shopping list in TickTick. */
internal object ShoppingListTrigger : NotedAlias(aliasTargetId = "ticktick_shopping_list", defaultAlias = "ng") {
    fun openIfTriggered(context: Context, query: String, onOpened: () -> Unit) {
        if (query.isEmpty() || !NotedIntegration.isEnabled(context)) return
        if (!matches(context, query.lowercase())) return
        if (!TickTickShoppingList.open(context, onOpened)) {
            AppMessages.show(context.applicationContext, R.string.shopping_list_open_failed)
        }
    }
}
