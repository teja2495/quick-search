package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup

/**
 * Search Result Ranking as a connected choice: Recency, Most Opened, or None. Shared by the Search
 * Options card and the searchable setting row.
 */
@Composable
internal fun SecondaryRankingChoices(
    selectedSignal: SecondaryRankingSignal,
    onSelectSignal: (SecondaryRankingSignal) -> Unit,
    modifier: Modifier = Modifier,
) {
    ConnectedChoiceGroup(
        options =
            listOf(
                ChoiceOption(SecondaryRankingSignal.RECENCY, stringResource(R.string.secondary_ranking_recency)),
                ChoiceOption(SecondaryRankingSignal.MOST_OPENED, stringResource(R.string.secondary_ranking_most_opened)),
                ChoiceOption(SecondaryRankingSignal.NONE, stringResource(R.string.settings_gesture_none)),
            ),
        selected = selectedSignal,
        onSelect = { signal -> if (signal != selectedSignal) onSelectSignal(signal) },
        modifier = modifier,
    )
}
