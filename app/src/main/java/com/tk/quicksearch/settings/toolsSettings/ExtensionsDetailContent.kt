package com.tk.quicksearch.settings.toolsSettings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.shared.ToolToggleCardModel
import com.tk.quicksearch.settings.shared.ToolToggleRows
import com.tk.quicksearch.settings.shared.settingsContentWidth
import com.tk.quicksearch.settings.shared.settingsRoute.SettingsScreenCallbacks
import com.tk.quicksearch.settings.shared.settingsRoute.SettingsScreenState
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.extensions.icon

/** The Extensions tab. Turning an extension on first asks for the alias that starts it. */
@Composable
internal fun ColumnScope.ExtensionsDetailContent(
    state: SettingsScreenState,
    callbacks: SettingsScreenCallbacks,
) {
    var pendingType by rememberSaveable { mutableStateOf<ExtensionType?>(null) }
    fun setEnabled(
        type: ExtensionType,
        enabled: Boolean,
    ) = callbacks.onApplySettingsCommand(SettingsCommand.SetBoolean(type.setting, enabled))

    Column(
        modifier =
            Modifier
                .settingsContentWidth()
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .padding(
                    start = DesignTokens.ScreenHorizontalPadding,
                    end = DesignTokens.ScreenHorizontalPadding,
                    bottom = DesignTokens.SpacingXXLarge,
                ),
    ) {
        ToolToggleRows(
            tools =
                ExtensionType.entries.map { type ->
                    val enabled = type.setting.valueIn(state.booleanSettings)
                    ToolToggleCardModel(
                        title = stringResource(type.titleRes),
                        subtitle = stringResource(type.descriptionRes),
                        checked = enabled,
                        onCheckedChange = { checked ->
                            if (checked) pendingType = type else setEnabled(type, false)
                        },
                        leadingIcon = type.icon(),
                        aliasCode = state.shortcutCodes[type.aliasFeatureId].orEmpty().takeIf { enabled },
                        onAliasCodeChange = { code ->
                            callbacks.onSetSearchSectionAlias(type.aliasFeatureId, code)
                        },
                        existingShortcuts = state.shortcutCodes,
                        aliasFeatureId = type.aliasFeatureId,
                        // The alias is the only way to reach an extension.
                        allowAliasClear = false,
                    )
                },
            scrollState = rememberScrollState(),
        )
    }

    pendingType?.let { type ->
        RequiredAliasDialog(
            setting = type.setting,
            shortcutCodes = state.shortcutCodes,
            onSave = { aliasId, code ->
                callbacks.onSetSearchSectionAlias(aliasId, code)
                setEnabled(type, true)
            },
            onDismiss = { pendingType = null },
        )
    }
}
