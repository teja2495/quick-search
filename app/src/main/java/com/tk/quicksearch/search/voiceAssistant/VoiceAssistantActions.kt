package com.tk.quicksearch.search.voiceAssistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.text.format.DateFormat
import androidx.lifecycle.viewModelScope
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import com.tk.quicksearch.reminders.reminderSetMessage
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.contacts.utils.ContactButtonResolver
import com.tk.quicksearch.search.core.CalculatorState
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.appShortcutRepository.resolveSearchTargetLabel
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.ContactMethod
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.searchEngines.AmazonRegionDetector
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.util.PackageConstants
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.inlineSearch.detectInlineSearchTool
import com.tk.quicksearch.searchEngines.AliasHandler
import com.tk.quicksearch.tools.notificationSummary.NotificationSummarySetting
import com.tk.quicksearch.tools.placeFinder.PlaceFinderSetting
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.setAlarm.SetAlarmHandler
import com.tk.quicksearch.tools.setAlarm.StartTimerHandler
import com.tk.quicksearch.tools.speedTest.SpeedTestSetting
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A call about to be placed. [contact] is null when a number was spoken instead of a name. [detail] is the number, or what
 * kind of call it is when an app places it.
 */
internal class VoiceCall(val contact: ContactInfo?, val detail: String)

/** Something the voice assistant has done, or can't do, shown as a card. */
internal class VoiceConfirmation(val kind: Kind, val title: String, val detail: String? = null) {
    enum class Kind { TIMER, ALARM, REMINDER, NOTE, UNAVAILABLE }
}

/** Everything the voice assistant can start, on top of the tools and searches the search screen already has. */
internal class VoiceAssistantActions(private val viewModel: SearchViewModel) {
    private val context: Context get() = viewModel.appContext
    private val userPreferences get() = viewModel.userPreferences
    private val ai by lazy { VoiceIntentAi(context, userPreferences) }

    fun search(query: String) = viewModel.onSpokenQueryChange(query)

    fun clearQuery() = viewModel.clearQuery()

    /** Gets the decision models ready while the user speaks. */
    fun warmUp() {
        viewModel.viewModelScope.launch { ai.warmUp() }
    }

    fun requestAnswer(query: String, source: QuickAnswerSource) =
        viewModel.requestQuickAnswerFromSource(query, source)

    suspend fun understand(transcript: String): VoiceIntent? =
        ai.understand(
            transcript = transcript,
            tools = VoiceTool.entries.filterTo(mutableSetOf(), ::isEnabled),
            extensions = ExtensionType.entries.filterTo(mutableSetOf(), ::isEnabled),
            engines = engines(),
        )

    // Search engines

    /**
     * Every engine, browser, and custom engine on this phone, also those hidden from the search screen, as naming one is a
     * clear request. Quick Answer isn't one: it's what the assistant falls back to.
     */
    fun engines(): List<VoiceEngine> {
        val hasRepositories = isEnabled(ExtensionType.GITHUB)
        val hasGames = isEnabled(ExtensionType.GAMES)
        return searchTargets()
            .filterNot { it is SearchTarget.Engine && it.engine == SearchEngine.DIRECT_SEARCH }
            .map { VoiceEngine(it.getId(), resolveSearchTargetLabel(context, it)) }
            // These sites have an extension that answers in place.
            .filterNot { (hasRepositories && "github" in it.spokenNames) || (hasGames && "steam" in it.spokenNames) }
    }

    fun searchOn(engineId: String, query: String) {
        searchTargets().firstOrNull { it.getId() == engineId }?.let { viewModel.openSearchTarget(query, it) }
    }

    private fun searchTargets(): List<SearchTarget> = viewModel.featureState.value.searchTargetsOrder

    // Tools

    fun isEnabled(extension: ExtensionType): Boolean = userPreferences.isBooleanSettingEnabled(extension.setting)

    fun isEnabled(tool: VoiceTool): Boolean =
        when (tool) {
            // Each inline tool checks its own setting.
            VoiceTool.INLINE -> true
            VoiceTool.WEATHER -> userPreferences.isWeatherEnabled()
            VoiceTool.WORLD_CLOCK -> userPreferences.isWorldClockEnabled()
            VoiceTool.CURRENCY -> userPreferences.isCurrencyConverterEnabled()
            VoiceTool.DICTIONARY -> userPreferences.isDictionaryEnabled()
            VoiceTool.SPEED_TEST ->
                BuildConfig.INTERNET_SPEED_TEST && userPreferences.isBooleanSettingEnabled(SpeedTestSetting)
            VoiceTool.NOTIFICATION_SUMMARY ->
                hasAiKey() &&
                    userPreferences.isBooleanSettingEnabled(NotificationSummarySetting) &&
                    !userPreferences.getAliasCode(AliasHandler.NOTIFICATION_SUMMARY_ALIAS_FEATURE_ID).isNullOrEmpty()
            VoiceTool.PLACE_FINDER -> hasAiKey() && userPreferences.isBooleanSettingEnabled(PlaceFinderSetting)
        }

    private fun hasAiKey(): Boolean = userPreferences.getConfiguredLlmProviderIds().isNotEmpty()

    /** The first of [queries] an inline tool can answer, with its result. */
    suspend fun calculate(queries: List<String>): Pair<String, CalculatorState>? =
        withContext(Dispatchers.Default) {
            queries.firstNotNullOfOrNull { query ->
                detectInlineSearchTool(query, userPreferences::isBooleanSettingEnabled)?.let { query to it }
            }
        }

    /** Starts [tool] for the current query. Inline tools answer by themselves. */
    fun run(tool: VoiceTool) {
        when (tool) {
            VoiceTool.INLINE -> Unit
            VoiceTool.WEATHER -> viewModel.executeWeatherLookup()
            VoiceTool.WORLD_CLOCK -> viewModel.executeWorldClockLookup()
            VoiceTool.CURRENCY -> viewModel.executeCurrencyConversion()
            VoiceTool.DICTIONARY -> viewModel.executeDictionaryLookup()
            VoiceTool.SPEED_TEST -> viewModel.executeSpeedTest()
            VoiceTool.NOTIFICATION_SUMMARY -> viewModel.requestNotificationSummary()
            VoiceTool.PLACE_FINDER -> viewModel.executeSpokenPlaceSearch()
        }
    }

    fun isMissingLocation(state: SearchUiState): Boolean =
        state.weatherState.errorMessage == context.getString(R.string.weather_error_location_required)

    fun run(extension: ExtensionType) = viewModel.executeSpokenExtensionSearch(extension)

    // People

    /** The number to use without asking, or null when the contact has several and none is preferred. */
    fun numberFor(contact: ContactInfo): String? =
        userPreferences.getPreferredPhoneNumber(contact.contactId)?.takeIf(contact.phoneNumbers::contains)
            ?: contact.phoneNumbers.singleOrNull()

    /** Calls the contact, or asks which number to use when there are several. */
    fun call(contact: ContactInfo) =
        viewModel.onCustomAction(contact, ContactCardAction.Phone(contact.phoneNumbers.firstOrNull().orEmpty()))

    /** Opens the conversation. Nothing is sent: [body] is only filled in for the user to review. */
    fun message(contact: ContactInfo, body: String?) {
        val number = numberFor(contact)
        if (body != null && number != null) {
            val intent =
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                    .putExtra("sms_body", body)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Falls back to the contact's own message action.
            }
        }
        viewModel.smsContact(contact)
    }

    /** The contacts with everything they can be reached with, which search results may not have loaded yet. */
    suspend fun withMethods(people: List<ContactInfo>): List<ContactInfo> =
        withContext(Dispatchers.IO) {
            ContactRepository(context).getContactsByIds(people.mapTo(mutableSetOf()) { it.contactId })
        }

    /** The contacts [spoken] names that have an email address but no number, which the contact search leaves out. */
    suspend fun withEmailOnly(spoken: String): List<ContactInfo> =
        withContext(Dispatchers.IO) {
            if (!PermissionUtils.hasContactsPermission(context)) return@withContext emptyList()
            val projection = arrayOf(Email.CONTACT_ID, Email.LOOKUP_KEY, Email.DISPLAY_NAME_PRIMARY, Email.ADDRESS)
            val found = mutableListOf<ContactInfo>()
            try {
                context.contentResolver
                    .query(
                        Email.CONTENT_URI,
                        projection,
                        "${Email.HAS_PHONE_NUMBER} = 0",
                        null,
                        "${Email.IS_SUPER_PRIMARY} DESC, ${Email.IS_PRIMARY} DESC",
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            ensureActive()
                            val name = cursor.getString(2) ?: continue
                            val address = cursor.getString(3)?.takeIf(String::isNotBlank) ?: continue
                            found +=
                                ContactInfo(
                                    contactId = cursor.getLong(0),
                                    lookupKey = cursor.getString(1).orEmpty(),
                                    displayName = name,
                                    phoneNumbers = emptyList(),
                                    contactMethods = listOf(ContactMethod.Email(address, address)),
                                )
                        }
                    }
            } catch (_: SecurityException) {
                // The permission was taken away meanwhile.
            }
            VoiceContacts.closest(spoken, found)
        }

    fun openEmail(address: String) = viewModel.openEmail(address)

    fun canReach(contact: ContactInfo, action: ContactButtonAction): Boolean =
        methodFor(contact, action) != null || cardActionFor(contact, action) != null

    /** For someone who is in the app but has no row for its conversation, which the number opens instead. */
    private fun cardActionFor(contact: ContactInfo, action: ContactButtonAction): ContactCardAction? {
        if (!action.allowsAnyProviderMethod || !ContactButtonResolver.isAvailableForContact(contact, action)) return null
        val number = numberFor(contact) ?: contact.phoneNumbers.firstOrNull() ?: return null
        return action.cardAction?.invoke(number)
    }

    /** Uses the preferred number's account when an app has several for the contact. */
    private fun methodFor(contact: ContactInfo, action: ContactButtonAction): ContactMethod? =
        numberFor(contact)?.let { ContactButtonResolver.findMethod(contact, action, it) }
            ?: ContactButtonResolver.findMethod(contact, action)

    fun label(action: ContactButtonAction): String = context.getString(action.labelRes)

    /** Calls, or opens the conversation. Nothing is sent: [body] is only filled in where the app allows it. */
    fun reach(contact: ContactInfo, action: ContactButtonAction, body: String?) {
        val method = methodFor(contact, action)
        if (method == null) {
            cardActionFor(contact, action)?.let { viewModel.onCustomAction(contact, it) }
            return
        }
        val draft = body?.let { draftIntent(contact, method, it) }
        if (draft != null) {
            try {
                context.startActivity(draft.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // Falls back to opening the conversation without the text.
            }
        }
        viewModel.handleContactMethod(contact, method)
    }

    private fun draftIntent(contact: ContactInfo, method: ContactMethod, body: String): Intent? {
        if (method is ContactMethod.Email) {
            return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(method.data)}?body=${Uri.encode(body)}"))
        }
        val number = if (method is ContactMethod.TelegramMessage) numberFor(contact) else method.data
        val digits =
            number?.let { PhoneNumberUtils.toWhatsAppDigits(it, AmazonRegionDetector.detectCountryIso(context)) }
                ?: return null
        val text = Uri.encode(body)
        return when {
            method is ContactMethod.TelegramMessage ->
                Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=$digits&text=$text"))
                    .setPackage(PackageConstants.TELEGRAM_PACKAGE)
            method is ContactMethod.WhatsAppMessage ->
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=$text"))
                    .setPackage(PackageConstants.WHATSAPP_PACKAGE)
            method is ContactMethod.CustomApp && method.packageName == PackageConstants.WHATSAPP_BUSINESS_PACKAGE ->
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=$text"))
                    .setPackage(PackageConstants.WHATSAPP_BUSINESS_PACKAGE)
            else -> null
        }
    }

    /** Says that [name] can't be reached the way [intent] asks for. */
    fun unavailable(intent: VoiceIntent.Reach, name: String): VoiceConfirmation {
        val app =
            when (intent.app) {
                null, VoiceContactApp.EMAIL -> null
                VoiceContactApp.MEET -> context.getString(R.string.contact_method_google_meet_label)
                else -> intent.app.message?.let { context.getString(it.messagingLabelRes) }
            }
        val title =
            when {
                intent.app == VoiceContactApp.EMAIL -> context.getString(R.string.voice_assistant_cannot_email, name)
                app == null -> context.getString(R.string.voice_assistant_cannot_video_call, name)
                else -> {
                    val message =
                        when (intent.kind) {
                            VoiceIntent.Reach.Kind.MESSAGE -> R.string.voice_assistant_cannot_message_on
                            VoiceIntent.Reach.Kind.CALL -> R.string.voice_assistant_cannot_call_on
                            VoiceIntent.Reach.Kind.VIDEO_CALL -> R.string.voice_assistant_cannot_video_call_on
                        }
                    context.getString(message, name, app)
                }
            }
        return VoiceConfirmation(VoiceConfirmation.Kind.UNAVAILABLE, title)
    }

    // Timers, alarms, reminders, and notes. Each returns null when it failed, after telling the user.

    fun startTimer(seconds: Int): VoiceConfirmation? =
        if (StartTimerHandler.launchStartTimer(context, seconds)) {
            VoiceConfirmation(
                VoiceConfirmation.Kind.TIMER,
                context.getString(R.string.start_timer_started),
                spokenDuration(seconds),
            )
        } else {
            showFailure(R.string.set_alarm_no_clock_app)
        }

    /** The clock app is only shown when [needsReview] says that a time alone doesn't cover the request. */
    fun setAlarm(time: LocalTime, needsReview: Boolean): VoiceConfirmation? {
        if (!SetAlarmHandler.launchSetAlarm(context, time, skipUi = !needsReview)) {
            return showFailure(R.string.set_alarm_no_clock_app)
        }
        if (needsReview) return null
        val at = Date.from(LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant())
        return VoiceConfirmation(
            VoiceConfirmation.Kind.ALARM,
            context.getString(R.string.voice_assistant_alarm_set, DateFormat.getTimeFormat(context).format(at)),
        )
    }

    private fun spokenDuration(seconds: Int): String {
        val parts =
            listOf(
                seconds / 3600 to MeasureUnit.HOUR,
                seconds % 3600 / 60 to MeasureUnit.MINUTE,
                seconds % 60 to MeasureUnit.SECOND,
            ).filter { it.first > 0 }.map { (amount, unit) -> Measure(amount, unit) }
        val locale = context.resources.configuration.locales[0]
        return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).formatMeasures(*parts.toTypedArray())
    }

    private fun showFailure(messageRes: Int): VoiceConfirmation? {
        AppMessages.show(context, messageRes)
        return null
    }

    /** Saves the reminder and returns when it is due. Without a date it is for today. */
    suspend fun createReminder(text: String): VoiceConfirmation? =
        saving {
            val schedule = ReminderNaturalLanguageParser.parse(text)
            val title = (schedule?.title?.trim().orEmpty().ifEmpty { text }).replaceFirstChar(Char::titlecase)
            val reminder =
                ReminderRepository(context).createReminder(
                    title = title,
                    date = schedule?.date ?: LocalDate.now(),
                    timeMinutes = schedule?.time?.let { it.hour * 60 + it.minute },
                    repeat = schedule?.repeat,
                )
            VoiceConfirmation(VoiceConfirmation.Kind.REMINDER, reminderSetMessage(context, reminder), title)
        }

    suspend fun createNote(text: String): VoiceConfirmation? =
        saving {
            val content = text.replaceFirstChar(Char::titlecase)
            NotesRepository(context).createNote(title = "", markdownContent = content)
            VoiceConfirmation(
                VoiceConfirmation.Kind.NOTE,
                context.getString(R.string.voice_assistant_note_saved),
                content,
            )
        }

    /** Finishes even when interrupted, so something half said to be saved is never lost or saved twice. */
    private suspend fun saving(block: () -> VoiceConfirmation): VoiceConfirmation? =
        withContext(Dispatchers.IO + NonCancellable) { runCatching(block).getOrNull() }
            ?: showFailure(R.string.voice_assistant_save_failed)
}
