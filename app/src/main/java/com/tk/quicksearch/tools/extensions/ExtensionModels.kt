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
    /** Year, author or owner: whatever tells similar results apart. */
    val subtitle: String? = null,
    /** Genres or language, shown after [subtitle]. */
    val category: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    /** Sharper image for the result card, when the source has one. */
    val largeImageUrl: String? = null,
    val rating: ExtensionRating? = null,
    /** How many people rated it, when the source says. */
    val ratingCount: Int? = null,
    /** Movies and TV only. */
    val runtimeMinutes: Int? = null,
    /** Books only. */
    val pageCount: Int? = null,
    /** False while the source still has a separate details page to load for this result. */
    val hasDetails: Boolean = true,
) {
    /**
     * The card's cover. Steam's search only has a thumbnail with other artwork than the banner its
     * details bring, so that one is used only when the details turn out to have no banner.
     */
    val cardImageUrl: String? get() = largeImageUrl ?: imageUrl.takeIf { hasDetails }
}

enum class ExtensionStatus { Idle, Loading, Success, Empty, Error }

data class ExtensionState(
    val status: ExtensionStatus = ExtensionStatus.Idle,
    val type: ExtensionType? = null,
    val activeQuery: String? = null,
    /** The result in the card: the best match, until the user picks another. */
    val selected: ExtensionResult? = null,
    /** The remaining matches, listed under the card. Picking one swaps it with [selected]. */
    val others: List<ExtensionResult> = emptyList(),
    val errorMessage: String? = null,
) {
    /** Replaces the listed match that has [row]'s id. */
    fun withRow(row: ExtensionResult): ExtensionState = copy(others = others.map { if (it.id == row.id) row else it })

    /** Puts [result] in the card and the previous one in its place in the list, so no match is lost. */
    fun withSelected(result: ExtensionResult): ExtensionState =
        copy(
            selected = result,
            others = others.mapNotNull { if (it.id == result.id) selected else it },
        )
}
