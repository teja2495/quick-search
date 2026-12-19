package com.tk.quicksearch.widgets.widgetConfigScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.TipBanner
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetConfigScaffold
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetItemsSection
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonsSection
import com.tk.quicksearch.widgets.utils.WidgetButtonSlotConfig
import com.tk.quicksearch.widgets.utils.WidgetRanges
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetBackgroundSection
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetSelectedNotesSection
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetTextColorSection
import com.tk.quicksearch.widgets.utils.WidgetConfigConstants
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.WidgetPreviewCard
import com.tk.quicksearch.widgets.utils.enforceVariantConstraints
import com.tk.quicksearch.widgets.utils.WidgetVariant
import com.tk.quicksearch.widgets.widgetConfigScreen.components.MediaControlsTextColorSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.MediaControlsThemeSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetLoadingState
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetMicIconSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetInternalPaddingSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetIconSizeSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetSearchIconSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetSlidersSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetTextSizeSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetTextIconColorSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetOuterLayerColorSection
import com.tk.quicksearch.widgets.utils.LocalWidgetAccent
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetThemeSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetToggleSection

@Composable
fun WidgetConfigScreen(
    state: WidgetPreferences,
    isLoaded: Boolean,
    isSaveEnabled: Boolean = isLoaded,
    showNotificationAccessBanner: Boolean = false,
    saveLabelResId: Int = R.string.dialog_save,
    onStateChange: (WidgetPreferences) -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
    searchViewModel: SearchViewModel,
    widgetVariant: WidgetVariant = WidgetVariant.STANDARD,
    titleResId: Int = R.string.widget_settings_title,
    onChangeNote: () -> Unit = {},
    launcherContentScale: Float = 1f,
) {
    val constrainedState = state.enforceVariantConstraints(widgetVariant)
    val onConstrainedStateChange: (WidgetPreferences) -> Unit = { updated ->
        onStateChange(updated.enforceVariantConstraints(widgetVariant))
    }

    WidgetConfigScaffold(
        title = stringResource(titleResId),
        onCancel = onCancel,
        onSave = onApply,
        saveEnabled = isSaveEnabled,
        saveLabel = stringResource(saveLabelResId),
    ) { innerPadding ->
        if (!isLoaded) {
            WidgetLoadingState(innerPadding = innerPadding)
            return@WidgetConfigScaffold
        }

        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            // Fixed preview section at the top
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal =
                                WidgetConfigConstants
                                    .HORIZONTAL_PADDING,
                        ),
                verticalArrangement =
                    Arrangement.spacedBy(
                        WidgetConfigConstants.PREVIEW_SECTION_SPACING,
                    ),
            ) {
                WidgetPreviewCard(
                    state = constrainedState,
                    widgetVariant = widgetVariant,
                    launcherContentScale = launcherContentScale,
                )
            }

            // The media controls widget only offers a background, corner radius and transparency.
            val isMediaControls = widgetVariant == WidgetVariant.MEDIA_CONTROLS
            // The note widget offers the note, background, text color, corner radius, transparency and text size.
            val isNote = widgetVariant == WidgetVariant.NOTE
            // At a Glance offers the note widget's settings without the note.
            val isAtAGlance = widgetVariant == WidgetVariant.AT_A_GLANCE

            // Scrollable preferences section
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start =
                                WidgetConfigConstants
                                    .HORIZONTAL_PADDING,
                            // Its first setting sits right under the preview otherwise.
                            top = WidgetConfigConstants.SECTION_SPACING,
                            end =
                                WidgetConfigConstants
                                    .HORIZONTAL_PADDING,
                            bottom =
                                WidgetConfigConstants
                                    .SCROLLABLE_SECTION_BOTTOM_PADDING,
                        ),
                verticalArrangement =
                    Arrangement.spacedBy(WidgetConfigConstants.SECTION_SPACING),
            ) {
                if (showNotificationAccessBanner) {
                    val context = LocalContext.current
                    TipBanner(
                        text = stringResource(R.string.widget_media_controls_permission_hint),
                        icon = MaterialSymbols.Info,
                        onContentClick = { NotificationDotsPermission.openNotificationListenerSettings(context) },
                        showDismissButton = false,
                    )
                }
                if (
                    widgetVariant == WidgetVariant.CUSTOM_BUTTONS_ONLY ||
                    widgetVariant == WidgetVariant.STANDARD
                ) {
                    CustomWidgetButtonsSection(
                        state = constrainedState,
                        searchViewModel = searchViewModel,
                        // The Custom Buttons widget takes any number of buttons; the search widget has two slots.
                        maxButtons =
                            if (widgetVariant == WidgetVariant.CUSTOM_BUTTONS_ONLY) {
                                null
                            } else {
                                WidgetButtonSlotConfig.STANDARD_COUNT
                            },
                        onStateChange = onConstrainedStateChange,
                    )
                }

                if (isNote || isAtAGlance) {
                    if (isNote) {
                        NoteWidgetSelectedNotesSection(noteIds = constrainedState.noteIds, onChangeNotes = onChangeNote)
                    } else {
                        AtAGlanceWidgetItemsSection(
                            state = constrainedState,
                            onStateChange = onConstrainedStateChange,
                            searchViewModel = searchViewModel,
                        )
                    }
                    SegmentedGroup {
                        NoteWidgetBackgroundSection(
                            state = constrainedState,
                            index = 0,
                            count = 2,
                            onStateChange = onConstrainedStateChange,
                        )
                        NoteWidgetTextColorSection(
                            state = constrainedState,
                            index = 1,
                            count = 2,
                            onStateChange = onConstrainedStateChange,
                        )
                    }
                } else if (isMediaControls) {
                    SegmentedGroup {
                        MediaControlsThemeSection(
                            state = constrainedState,
                            index = 0,
                            count = 2,
                            onStateChange = onConstrainedStateChange,
                        )
                        MediaControlsTextColorSection(
                            state = constrainedState,
                            index = 1,
                            count = 2,
                            onStateChange = onConstrainedStateChange,
                        )
                    }
                } else {
                    WidgetThemeSection(
                        state = constrainedState,
                        onStateChange = onConstrainedStateChange,
                    )
                }

                WidgetSlidersSection(
                    state = constrainedState,
                    showBorderControls = !isMediaControls && !isNote && !isAtAGlance,
                    onStateChange = onConstrainedStateChange,
                )
                if (isNote || isAtAGlance) {
                    WidgetTextSizeSection(state = constrainedState, onStateChange = onConstrainedStateChange)
                }
                if (widgetVariant == WidgetVariant.CUSTOM_BUTTONS_ONLY) {
                    // Larger icons get larger tap cells, so fewer fit in each row.
                    SegmentedGroup {
                        WidgetIconSizeSection(
                            state = constrainedState,
                            valueRange = WidgetRanges.ICON_SIZE_SCALE_MIN..WidgetRanges.ICON_SIZE_SCALE_MAX,
                            steps = 11,
                            onStateChange = onConstrainedStateChange,
                        )
                    }
                }
                if (widgetVariant == WidgetVariant.STANDARD) {
                    // The search bar's own options as one group of tiles. The outer layer color is
                    // only offered while the app's accent can be read.
                    val showOuterLayerColor = LocalWidgetAccent.current != null
                    val tileCount = if (showOuterLayerColor) STANDARD_SEARCH_BAR_TILES + 1 else STANDARD_SEARCH_BAR_TILES
                    var tileIndex = 0
                    SegmentedGroup {
                        WidgetSearchIconSection(
                            state = constrainedState,
                            index = tileIndex++,
                            count = tileCount,
                            onStateChange = onConstrainedStateChange,
                        )
                        WidgetMicIconSection(
                            state = constrainedState,
                            index = tileIndex++,
                            count = tileCount,
                            onStateChange = onConstrainedStateChange,
                        )
                        WidgetToggleSection(
                            state = constrainedState,
                            hasCustomButtons = constrainedState.hasCustomButtons,
                            index = tileIndex++,
                            count = tileCount,
                            onStateChange = onConstrainedStateChange,
                        )
                        WidgetTextIconColorSection(
                            state = constrainedState,
                            index = tileIndex++,
                            count = tileCount,
                            onStateChange = onConstrainedStateChange,
                        )
                        if (showOuterLayerColor) {
                            WidgetOuterLayerColorSection(
                                state = constrainedState,
                                index = tileIndex++,
                                count = tileCount,
                                onStateChange = onConstrainedStateChange,
                            )
                        }
                        WidgetIconSizeSection(
                            state = constrainedState,
                            index = tileIndex,
                            count = tileCount,
                            onStateChange = onConstrainedStateChange,
                        )
                    }
                }
                if (!isMediaControls && !isNote && !isAtAGlance) {
                    WidgetInternalPaddingSection(
                        state = constrainedState,
                        onStateChange = onConstrainedStateChange,
                    )
                }
            }
        }
    }
}

private const val STANDARD_SEARCH_BAR_TILES = 5
