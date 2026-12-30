package com.tk.quicksearch.tools.extensions

/** One rating in the unit its source uses. */
sealed interface ExtensionRating {
    val value: Double

    data class OutOfFive(override val value: Double) : ExtensionRating

    data class OutOfTen(override val value: Double) : ExtensionRating

    /** Share of positive reviews, 0–100. */
    data class PercentPositive(override val value: Double) : ExtensionRating

    data class Stars(override val value: Double) : ExtensionRating
}

data class ExtensionResult(
    val id: String,
    val title: String,
    val pageUrl: String,
    /** Year, author or language: whatever tells similar results apart. */
    val subtitle: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    /** Sharper image for the result card, when the source has one. */
    val largeImageUrl: String? = null,
    val rating: ExtensionRating? = null,
    /** False while the source still has a separate details page to load for this result. */
    val hasDetails: Boolean = true,
)

enum class ExtensionStatus { Idle, Loading, Success, Empty, Error }

data class ExtensionState(
    val status: ExtensionStatus = ExtensionStatus.Idle,
    val type: ExtensionType? = null,
    val activeQuery: String? = null,
    /** The result in the card: the best match, until the user picks another. */
    val selected: ExtensionResult? = null,
    /** The remaining matches, listed under the card. Emptied once the user picks one. */
    val others: List<ExtensionResult> = emptyList(),
    val errorMessage: String? = null,
)
