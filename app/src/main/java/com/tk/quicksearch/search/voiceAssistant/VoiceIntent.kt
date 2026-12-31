package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.tools.extensions.ExtensionType
import java.time.LocalTime

/** The tools the voice assistant can answer with. Each reads [VoiceIntent.Tool.query] the way it would when typed. */
internal enum class VoiceTool {
    /** Calculator, unit converter, and the other tools that answer while typing. */
    INLINE,
    WEATHER,
    WORLD_CLOCK,
    CURRENCY,
    DICTIONARY,
    SPEED_TEST,
    NOTIFICATION_SUMMARY,
    PLACE_FINDER,
}

/** What the user asked the voice assistant to do. */
internal sealed interface VoiceIntent {
    data class Tool(val tool: VoiceTool, val query: String) : VoiceIntent

    data class Extension(val type: ExtensionType, val query: String) : VoiceIntent

    /** [name] is a contact's name or a phone number. */
    data class Call(val name: String) : VoiceIntent

    data class Message(val name: String, val body: String? = null) : VoiceIntent

    /**
     * Reaches [name] in [app]. A video call without an app uses the first one that has them. [isCertain] is false when the
     * words may mean something else, such as "email settings".
     */
    data class Reach(
        val kind: Kind,
        val app: VoiceContactApp?,
        val name: String,
        val body: String? = null,
        val isCertain: Boolean = true,
    ) : VoiceIntent {
        enum class Kind { MESSAGE, CALL, VIDEO_CALL }
    }

    /** Searches with the engine or browser whose search target is [engineId]. */
    data class SearchOn(val engineId: String, val query: String) : VoiceIntent

    data class Open(val name: String) : VoiceIntent

    data class Toggle(val name: String, val turnOn: Boolean) : VoiceIntent

    data class StartTimer(val seconds: Int) : VoiceIntent

    /** [needsReview] is set when the clock app has to be shown, because a day or a repeat was asked for. */
    data class SetAlarm(val time: LocalTime, val needsReview: Boolean = false) : VoiceIntent

    data class CreateReminder(val text: String) : VoiceIntent

    data class CreateNote(val text: String) : VoiceIntent

    /** Things on the phone: apps, contacts, files, settings, notes, and so on. */
    data class Find(val query: String) : VoiceIntent

    /** Something to be answered, not looked up by name. */
    data object Question : VoiceIntent

    /** Words that fit no rule and don't read as a question. */
    data object Unclear : VoiceIntent
}
