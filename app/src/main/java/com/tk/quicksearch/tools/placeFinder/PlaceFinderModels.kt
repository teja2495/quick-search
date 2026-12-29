package com.tk.quicksearch.tools.placeFinder

import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import java.time.LocalDateTime
import java.time.LocalTime

enum class PlaceFinderStatus { Idle, Loading, Success, Error }

/** One stretch a place is open for; [close] is earlier than [open] when it runs past midnight. */
data class OpenHours(
    val open: LocalTime,
    val close: LocalTime,
) {
    val isAllDay: Boolean get() = open == close
}

/** A place the AI model found. Only [name] is always known. */
data class PlaceDetails(
    val name: String,
    val address: String? = null,
    /** What kind of place it is in a few words, such as "Indian restaurant". */
    val tagline: String? = null,
    /** Out of 5. */
    val rating: Double? = null,
    /** Dialable: digits with an optional leading +. */
    val phone: String? = null,
    /** Today's hours: empty when closed today, null when unknown. */
    val hoursToday: List<OpenHours>? = null,
    /** When it next opens, in the place's local time. Only set when closed today. */
    val nextOpen: LocalDateTime? = null,
    /** The place's own website. */
    val websiteUrl: String? = null,
    /** False when the answer came from the model alone, so its details may be out of date. */
    val usedWebSearch: Boolean = true,
    /** The AI provider and model that answered, credited in the card's footer. */
    val llmProviderId: QuickAnswerLlmProviderId? = null,
    val usedModelId: String? = null,
)

data class PlaceFinderState(
    val status: PlaceFinderStatus = PlaceFinderStatus.Idle,
    val place: PlaceDetails? = null,
    val activeQuery: String? = null,
    val errorMessage: String? = null,
)
