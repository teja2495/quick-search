package com.tk.quicksearch.settings.gestureSettings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tk.quicksearch.R
import com.tk.quicksearch.notchGesture.NotchGestureSupport
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.data.preferences.SwipeDirection
import com.tk.quicksearch.settings.shared.SettingsCardItem
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.ui.components.ExpandableCardStack
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.settings.shared.SettingsSegmentNavigationRow

internal enum class AliasPickerKind { SEARCH_ENGINE, TOOL }

@Composable
fun GesturesSettingsSection(
    modifier: Modifier = Modifier,
    searchViewModel: SearchViewModel = viewModel(),
) {
    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val state = rememberGestureSettingsState(searchViewModel)
    GestureSettingsDialogs(state, searchViewModel)
    val context = LocalContext.current
    val notchGesturesSupported = remember(context) { NotchGestureSupport.isSupported(context) }

    val cardPreferences = remember(context) { UserAppPreferences(context.applicationContext) }
    var homeExpanded by remember { mutableStateOf(cardPreferences.isAppearanceCardExpanded(CARD_HOME_GESTURES, defaultExpanded = true)) }
    var notchExpanded by remember { mutableStateOf(cardPreferences.isAppearanceCardExpanded(CARD_NOTCH_GESTURES, defaultExpanded = true)) }
    var keyboardExpanded by remember { mutableStateOf(cardPreferences.isAppearanceCardExpanded(CARD_KEYBOARD_GESTURES, defaultExpanded = true)) }

    ExpandableCardStack(modifier = modifier) {
        card(expanded = homeExpanded) {
            val rows = GestureSettingTarget.homeRows
            ExpandableSegmentedGroup(
                title = stringResource(R.string.settings_home_gestures_title),
                expanded = homeExpanded,
                onExpandedChange = { expanded ->
                    homeExpanded = expanded
                    cardPreferences.setAppearanceCardExpanded(CARD_HOME_GESTURES, expanded)
                },
                tileCount = rows.size + 1,
                modifier = Modifier.fillMaxWidth(),
                icon = MaterialSymbols.Home,
                description = stringResource(R.string.settings_home_gestures_card_desc),
                firstTileContent = null,
            ) {
                rows.forEachIndexed { index, target ->
                    val description =
                        when (target) {
                            is GestureSettingTarget.Swipe -> {
                                val direction = target.direction
                                gestureDescription(
                                    state.selectedSwipeAction(direction),
                                    state.customActions[direction],
                                    state.aliasTargets[direction],
                                    searchState,
                                )
                            }
                            is GestureSettingTarget.Home -> {
                                val gesture = target.gesture
                                homeGestureDescription(
                                    state.homeActions.getValue(gesture),
                                    state.homeCustomActions[gesture],
                                    state.homeAliasTargets[gesture],
                                    searchState,
                                )
                            }
                            is GestureSettingTarget.Keyboard -> error("Keyboard gestures have their own settings group")
                        }
                    SettingsSegmentNavigationRow(
                        item =
                            SettingsCardItem(
                                title = stringResource(target.titleResId),
                                icon = target.icon,
                                description = description,
                                actionOnPress = { state.open(target, context) },
                            ),
                        index = index + 1,
                        count = rows.size + 1,
                    )
                }
            }
        }

        if (notchGesturesSupported) {
            card(expanded = notchExpanded) {
                NotchGesturesCard(
                    state = state,
                    searchState = searchState,
                    expanded = notchExpanded,
                    onExpandedChange = { expanded ->
                        notchExpanded = expanded
                        cardPreferences.setAppearanceCardExpanded(CARD_NOTCH_GESTURES, expanded)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        card(expanded = keyboardExpanded) {
            val rows = GestureSettingTarget.Keyboard.entries
            ExpandableSegmentedGroup(
                title = stringResource(R.string.settings_keyboard_gestures_title),
                expanded = keyboardExpanded,
                onExpandedChange = { expanded ->
                    keyboardExpanded = expanded
                    cardPreferences.setAppearanceCardExpanded(CARD_KEYBOARD_GESTURES, expanded)
                },
                // The header and one row per gesture; the note tile below the header is extra.
                tileCount = rows.size + 1,
                modifier = Modifier.fillMaxWidth(),
                icon = MaterialSymbols.Keyboard,
                description = stringResource(R.string.settings_keyboard_gestures_card_desc),
                firstTileContent = {
                    Text(
                        text = stringResource(R.string.settings_keyboard_gestures_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                rows.forEachIndexed { index, target ->
                    SettingsSegmentNavigationRow(
                        item = SettingsCardItem(
                            title = stringResource(target.titleResId),
                            description = stringResource(
                                state.keyboardGestureDirection(target.action)?.titleResId ?: R.string.settings_gesture_none,
                            ),
                            icon = target.icon,
                            actionOnPress = { state.open(target, context) },
                        ),
                        index = index + 1,
                        count = rows.size + 1,
                    )
                }
            }
        }
    }
}

private const val CARD_HOME_GESTURES = "gestures_home"
private const val CARD_NOTCH_GESTURES = "gestures_notch"
private const val CARD_KEYBOARD_GESTURES = "gestures_keyboard"
