package com.tk.quicksearch.search.voiceAssistant

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.tk.quicksearch.search.core.CalculatorState
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.searchScreen.TopMatchItem
import com.tk.quicksearch.search.searchScreen.stableKey
import com.tk.quicksearch.search.searchScreen.openTopMatch
import com.tk.quicksearch.tools.extensions.ExtensionType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull

/** What the voice assistant is doing about the last thing said. */
internal sealed interface VoicePhase {
    /** Nothing was asked yet, so the matches follow the words as they are heard. */
    data object Idle : VoicePhase

    data object Thinking : VoicePhase

    class Inline(val result: CalculatorState) : VoicePhase

    class Tool(val tool: VoiceTool) : VoicePhase

    data object Extension : VoicePhase

    /** The matches for the current query, narrowed down by [select]. */
    class Matches(val select: (VoiceAssistantMatches) -> List<TopMatchItem>) : VoicePhase

    /** Waiting before placing [call], so it can be cancelled. */
    class Calling(val call: VoiceCall) : VoicePhase

    class Done(val confirmation: VoiceConfirmation) : VoicePhase

    data object Answer : VoicePhase
}

/**
 * Turns what was said into a tool, an extension, an action, or local results, in that order. Quick Answer only steps in
 * when none of them has anything.
 */
@Stable
internal class VoiceAssistantRouter(private val controller: VoiceAssistantController) {
    var phase by mutableStateOf<VoicePhase>(VoicePhase.Idle)
        private set

    /** The search screen's latest results, written after every composition. */
    internal var search by mutableStateOf<VoiceSearch?>(null)

    /** Calls a number that isn't a contact's. */
    internal var callNumber: (String) -> Unit = {}

    /** Asks for the permissions a first reminder needs. */
    internal var onReminderCreated: () -> Unit = {}

    /** How long a call can be cancelled. Longer when accessibility settings ask for more time. */
    internal var callDelayMillis = CALL_DELAY_MS

    private val actions get() = controller.actions

    fun reset() {
        phase = VoicePhase.Idle
    }

    /** Drops work the user interrupted by speaking again. A finished result stays until new words arrive. */
    fun interrupt() {
        if (phase !is VoicePhase.Thinking && phase !is VoicePhase.Calling) return
        controller.markHandled()
        reset()
    }

    fun cancelCall() {
        if (phase is VoicePhase.Calling) reset()
    }

    suspend fun respond(transcript: String) {
        phase = VoicePhase.Thinking
        val intent = VoiceIntentRules.match(transcript, engines = actions.engines())
        if (!perform(intent, transcript)) {
            when (intent) {
                // The tool that was asked for had nothing, so guessing another one won't help.
                is VoiceIntent.Tool, is VoiceIntent.Extension -> showLocalOrAnswer(transcript)
                else -> workOut(intent, transcript)
            }
        }
        controller.markHandled()
    }

    /** Carries out a clear request. False when it can't be done, so something else should be tried. */
    private suspend fun perform(intent: VoiceIntent, transcript: String): Boolean =
        when (intent) {
            is VoiceIntent.Tool -> useTool(intent.tool, intent.query)
            is VoiceIntent.Extension -> useExtension(intent.type, intent.query)
            is VoiceIntent.Call -> call(intent.name)
            is VoiceIntent.Message -> message(intent)
            is VoiceIntent.Reach -> reach(intent)
            is VoiceIntent.SearchOn -> searchOn(intent)
            is VoiceIntent.Open -> open(intent.name)
            is VoiceIntent.Toggle -> toggle(intent)
            is VoiceIntent.StartTimer -> finish { actions.startTimer(intent.seconds) }
            is VoiceIntent.SetAlarm -> finish { actions.setAlarm(intent.time, intent.needsReview) }
            is VoiceIntent.CreateReminder ->
                finish { actions.createReminder(intent.text)?.also { onReminderCreated() } }
            is VoiceIntent.CreateNote -> finish { actions.createNote(intent.text) }
            is VoiceIntent.Find, VoiceIntent.Question, VoiceIntent.Unclear -> calculate(transcript)
        }

    /** For words no rule could act on: what is on the phone, then what the AI makes of them, then Quick Answer. */
    private suspend fun workOut(intent: VoiceIntent, transcript: String) {
        if (intent is VoiceIntent.Find && showMatches(intent.query)) return
        if (intent !is VoiceIntent.Question) {
            val isShort = VoiceMatching.words(transcript).size <= SHORT_PHRASE_WORDS
            if (isShort && showMatches(transcript)) return
        }
        if (showStrongMatches(transcript)) return

        when (val understood = actions.understand(transcript)) {
            is VoiceIntent.Tool -> if (useTool(understood.tool, understood.query)) return
            is VoiceIntent.Extension -> if (useExtension(understood.type, understood.query)) return
            is VoiceIntent.Find -> if (showMatches(understood.query)) return
            is VoiceIntent.Call, is VoiceIntent.Message, is VoiceIntent.Reach, is VoiceIntent.SearchOn ->
                if (perform(understood, transcript)) return
            VoiceIntent.Question -> return answer(transcript)
            else -> Unit
        }
        if (intent !is VoiceIntent.Question && showMatches(transcript)) return
        answer(transcript)
    }

    private suspend fun showLocalOrAnswer(transcript: String) {
        phase = VoicePhase.Thinking
        if (!showStrongMatches(transcript)) answer(transcript)
    }

    // Tools and extensions

    private suspend fun calculate(transcript: String): Boolean {
        val (query, result) = actions.calculate(VoiceIntentRules.inlineToolQueries(transcript)) ?: return false
        controller.search(query)
        phase = VoicePhase.Inline(result)
        return true
    }

    private suspend fun useTool(tool: VoiceTool, query: String): Boolean {
        if (tool == VoiceTool.INLINE) return calculate(query)
        if (!actions.isEnabled(tool)) return false
        controller.search(query)
        awaitQuery(query) ?: return false
        if (tool == VoiceTool.NOTIFICATION_SUMMARY) {
            actions.run(tool)
            phase = VoicePhase.Answer
            return true
        }
        phase = VoicePhase.Tool(tool)
        actions.run(tool)
        // Speed Test asks before it starts and draws its own progress.
        return tool == VoiceTool.SPEED_TEST || succeeds { it.toolProgress(tool, query, actions::isMissingLocation) }
    }

    private suspend fun useExtension(type: ExtensionType, query: String): Boolean {
        if (!actions.isEnabled(type)) return false
        controller.search(query)
        awaitQuery(query) ?: return false
        phase = VoicePhase.Extension
        actions.run(type)
        return succeeds { it.extensionProgress(type, query) }
    }

    private suspend fun succeeds(progress: (SearchUiState) -> VoiceProgress): Boolean {
        val states = snapshotFlow { search }.mapNotNull { it?.state }.map(progress)
        // A request the tool can't read never starts, so only one that is loading gets the longer wait.
        val first =
            withTimeoutOrNull(TOOL_START_TIMEOUT_MS) { states.first { it != VoiceProgress.WAITING } }
        val last =
            if (first == VoiceProgress.LOADING) {
                withTimeoutOrNull(TOOL_TIMEOUT_MS) {
                    states.first { it == VoiceProgress.SUCCEEDED || it == VoiceProgress.FAILED }
                }
            } else {
                first
            }
        if (last == VoiceProgress.SUCCEEDED) return true
        phase = VoicePhase.Thinking
        return false
    }

    // Actions

    private suspend fun call(name: String): Boolean {
        if (VoiceContacts.isPhoneNumber(name)) {
            if (confirmCall(VoiceCall(contact = null, detail = name))) callNumber(name)
            return true
        }
        val people = findPeople(name)
        val contact = people.singleOrNull() ?: return showPeople(people)
        val number = actions.numberFor(contact)
        if (number == null) {
            // The number picker already asks before calling.
            showPeople(people)
            if (controller.takeRequest()) actions.call(contact)
        } else if (confirmCall(VoiceCall(contact, number))) {
            showPeople(people)
            actions.call(contact)
        }
        return true
    }

    /** Counts down and returns whether the call should still go ahead. */
    private suspend fun confirmCall(call: VoiceCall): Boolean {
        if (!controller.takeRequest()) return false
        phase = VoicePhase.Calling(call)
        val wasStopped =
            withTimeoutOrNull(callDelayMillis) {
                snapshotFlow { phase is VoicePhase.Calling && controller.isOpen }.first { !it }
            } != null
        // The surface can leave the screen without another composition, so this is read again here.
        val goesAhead = !wasStopped && phase is VoicePhase.Calling && controller.isOpen
        reset()
        return goesAhead
    }

    private suspend fun message(intent: VoiceIntent.Message): Boolean {
        val people = findPeople(intent.name)
        if (!showPeople(people)) return false
        val contact = people.singleOrNull() ?: return true
        if (controller.takeRequest()) actions.message(contact, intent.body)
        return true
    }

    /** Uses the one contact who has what was asked for, or says that nobody by that name does. */
    private suspend fun reach(intent: VoiceIntent.Reach): Boolean {
        val named = findPeople(intent.name)
        val apps = if (intent.app == null) VoiceContactApp.entries else listOf(intent.app)
        val isEmail = intent.app == VoiceContactApp.EMAIL
        if (isEmail && '@' in intent.name) {
            if (controller.takeRequest()) actions.openEmail(intent.name.replace(" ", ""))
            return true
        }
        val people = actions.withMethods(named) + if (isEmail) actions.withEmailOnly(intent.name) else emptyList()
        val (action, reachable) =
            apps.firstNotNullOfOrNull { app ->
                val action = app.action(intent.kind) ?: return@firstNotNullOfOrNull null
                val having = people.filter { actions.canReach(it, action) }
                if (having.isEmpty()) null else action to having
            } ?: run {
                if (people.isEmpty() && !intent.isCertain) return false
                val name = named.singleOrNull()?.displayName ?: intent.name.replaceFirstChar(Char::titlecase)
                phase = VoicePhase.Done(actions.unavailable(intent, name))
                return true
            }
        val contact = reachable.singleOrNull() ?: return showPeople(reachable)
        if (intent.kind == VoiceIntent.Reach.Kind.MESSAGE) {
            showPeople(reachable)
            if (controller.takeRequest()) actions.reach(contact, action, intent.body)
        } else if (confirmCall(VoiceCall(contact, actions.label(action)))) {
            showPeople(reachable)
            actions.reach(contact, action, body = null)
        }
        return true
    }

    private fun searchOn(intent: VoiceIntent.SearchOn): Boolean {
        reset()
        if (controller.takeRequest()) {
            actions.searchOn(intent.engineId, intent.query)
            // The In-App Browser opens over the search screen, which wouldn't close the assistant by itself.
            controller.close(instantly = true)
        }
        return true
    }

    private suspend fun findPeople(name: String): List<ContactInfo> {
        val found = awaitSearch(name) ?: return emptyList()
        val params = found.matches.params
        return VoiceContacts.named(
            spoken = name,
            contacts = params.renderingState.contactResults,
            nicknameOf = { params.contactsParams.getContactNickname(it.contactId) },
        )
    }

    private fun showPeople(people: List<ContactInfo>): Boolean {
        if (people.isEmpty()) return false
        val items = people.take(VOICE_ASSISTANT_MATCH_LIMIT).mapIndexed { index, contact ->
            TopMatchItem.Contact(contact, priority = 0, sectionOrder = 0, secondaryScore = 0L, index = index)
        }
        phase = VoicePhase.Matches { items }
        return true
    }

    private suspend fun open(name: String): Boolean {
        val found = awaitSearch(name) { matches -> matches.items.any { matches.isExact(it, name) } } ?: return false
        val matches = found.matches
        val item = matches.itemToOpen(name) ?: return false
        showOnly(item)
        // Opening a setting shows its switch. Only asking to turn it on or off changes it.
        val isSwitch = item is TopMatchItem.AppSetting && item.setting.isToggleAction
        if (!isSwitch && controller.takeRequest()) openTopMatch(item, matches.params)
        return true
    }

    private suspend fun toggle(intent: VoiceIntent.Toggle): Boolean {
        val found = awaitSearch(intent.name) ?: return false
        val matches = found.matches
        val named =
            matches.items.filter { item ->
                (item is TopMatchItem.Setting || (item is TopMatchItem.AppSetting && item.setting.isToggleAction)) &&
                    matches.isNamed(item, intent.name)
            }
        val item = named.firstOrNull { matches.isExact(it, intent.name) } ?: named.singleOrNull()
        if (item == null) {
            if (named.isEmpty()) return false
            val keys = named.mapTo(mutableSetOf()) { it.stableKey() }
            phase = VoicePhase.Matches { live -> live.items.filter { it.stableKey() in keys } }
            return true
        }
        showOnly(item)
        if (!controller.takeRequest()) return true
        if (item is TopMatchItem.AppSetting) {
            val settings = matches.params.settingsParams ?: return true
            if (settings.isAppSettingToggleChecked(item.setting) != intent.turnOn) {
                settings.onAppSettingToggle(item.setting, intent.turnOn)
            }
        } else {
            // Apps can't change system settings themselves, so this opens the page with the switch.
            openTopMatch(item, matches.params)
        }
        return true
    }

    /** Runs [action] once per request. Null from it means it failed and has already said so. */
    private suspend fun finish(action: suspend () -> VoiceConfirmation?): Boolean {
        if (!controller.takeRequest()) return true
        phase = action()?.let(VoicePhase::Done) ?: VoicePhase.Idle
        return true
    }

    // Local results

    private fun showOnly(item: TopMatchItem) {
        val key = item.stableKey()
        // Read from the live results, so a switch shows its new value.
        phase = VoicePhase.Matches { live -> live.items.filter { it.stableKey() == key }.ifEmpty { listOf(item) } }
    }

    private suspend fun showMatches(query: String): Boolean {
        val found = awaitSearch(query) ?: return false
        if (found.matches.items.isEmpty()) return false
        phase = VoicePhase.Matches { it.items }
        return true
    }

    private suspend fun showStrongMatches(transcript: String): Boolean {
        val name = VoiceMatching.significantWords(transcript).joinToString(" ")
        if (name.isEmpty()) return false
        val found = awaitSearch(name) { matches -> matches.items.any { matches.isStrong(it, name) } } ?: return false
        if (found.matches.items.none { found.matches.isStrong(it, name) }) return false
        phase = VoicePhase.Matches { live -> live.items.filter { live.isStrong(it, name) } }
        return true
    }

    private suspend fun answer(transcript: String) {
        controller.search(transcript)
        val state = awaitQuery(transcript)?.state ?: return reset()
        actions.requestAnswer(transcript, voiceAssistantAnswerSource(state.quickAnswerSource, state.hasApiKey))
        phase = VoicePhase.Answer
    }

    /** Searches for [query] and waits until it has finished, or until [isEnough] accepts what was found so far. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun awaitSearch(
        query: String,
        isEnough: (VoiceAssistantMatches) -> Boolean = { false },
    ): VoiceSearch? {
        if (query.isBlank()) return null
        controller.search(query)
        val finished =
            withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                snapshotFlow { search?.takeIf { it.isFor(query) } }
                    .distinctUntilChanged { old, new -> old?.results == new?.results }
                    .transformLatest { found ->
                        if (found == null) return@transformLatest
                        // Results of the previous query can stay up for a moment, so nothing is taken at once.
                        when {
                            isEnough(found.matches) -> delay(MATCH_CONFIRM_MS)
                            found.matches.isSettled -> delay(NO_MATCH_CONFIRM_MS)
                            else -> return@transformLatest
                        }
                        emit(found)
                    }.first()
            }
        return finished ?: search?.takeIf { it.isFor(query) }
    }

    /** Waits for the search screen to take in [query], which clears the previous query's cards. */
    private suspend fun awaitQuery(query: String): VoiceSearch? =
        withTimeoutOrNull(SEARCH_TIMEOUT_MS) { snapshotFlow { search }.first { it?.isFor(query) == true } }

    companion object {
        const val CALL_DELAY_MS = 3000L
        private const val SEARCH_TIMEOUT_MS = 4000L
        private const val MATCH_CONFIRM_MS = 120L
        private const val NO_MATCH_CONFIRM_MS = 350L
        private const val TOOL_START_TIMEOUT_MS = 3000L
        private const val TOOL_TIMEOUT_MS = 20_000L

        /** Up to this many words read as a name to look up rather than a sentence. */
        private const val SHORT_PHRASE_WORDS = 3
    }
}

/** The search screen's state and the matches drawn from it. */
internal class VoiceSearch(val state: SearchUiState, val matches: VoiceAssistantMatches) {
    val results = listOf(state.query, matches.isSettled, matches.items, matches.params.renderingState.contactResults)

    fun isFor(query: String): Boolean = state.query.trim() == query.trim()
}
