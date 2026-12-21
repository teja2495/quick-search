package com.tk.quicksearch.settings.searchEngineSettings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

private data class QuickAnswerSourceOption(
    val source: QuickAnswerSource,
    @StringRes val label: Int,
    @StringRes val description: Int,
)

private val quickAnswerSourceOptions =
    listOf(
        QuickAnswerSourceOption(
            source = QuickAnswerSource.WIKIPEDIA,
            label = R.string.search_engine_wikipedia,
            description = R.string.settings_quick_answer_source_wikipedia_desc,
        ),
        QuickAnswerSourceOption(
            source = QuickAnswerSource.AI_PROVIDER,
            label = R.string.common_ai_provider,
            description = R.string.settings_quick_answer_source_ai_desc,
        ),
    )

/**
 * Quick Answer's source choice in its search engine row: a tinted box with a one-line "Source"
 * header (plus the current source while closed) that opens a radio row per source, each with a
 * line saying what it needs. [aiProviderName] names the provider whose key is used, when one is set.
 */
@Composable
internal fun QuickAnswerSourceOptions(
    selected: QuickAnswerSource,
    onSelect: (QuickAnswerSource) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAiProviderSettings: (() -> Unit)? = null,
    aiProviderName: String? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(QuickAnswerSourceExpandRequest.consume()) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = AppMotion.defaultSpatial(),
        label = "quickAnswerSourceChevron",
    )
    val selectedOption = quickAnswerSourceOptions.first { it.source == selected }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(AppShapes.medium)
                .background(AppColors.AccentTintLight),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = DesignTokens.MinTouchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel =
                            stringResource(if (expanded) R.string.desc_collapse else R.string.desc_expand),
                    ) { expanded = !expanded }
                    .padding(horizontal = DesignTokens.SpacingMedium, vertical = DesignTokens.SpacingSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        ) {
            Text(
                text = stringResource(R.string.settings_quick_answer_source_label),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // Closed, the header names the current source; open, the selected radio already does.
            AnimatedVisibility(visible = !expanded, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    text = stringResource(selectedOption.label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = MaterialSymbols.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(DesignTokens.IconSize).rotate(chevronRotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = AppMotion.defaultSpatial()),
            exit = shrinkVertically(animationSpec = AppMotion.defaultSpatial()),
        ) {
            Column(
                modifier =
                    Modifier
                        .selectableGroup()
                        .padding(
                            start = DesignTokens.SpacingMedium,
                            end = DesignTokens.SpacingXSmall,
                            bottom = DesignTokens.SpacingSmall,
                        ),
            ) {
                quickAnswerSourceOptions.forEach { option ->
                    val isSelected = option.source == selected
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = DesignTokens.MinTouchTarget)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { if (!isSelected) onSelect(option.source) },
                                ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    ) {
                        // The whole row is the 48dp target, so the radio can sit flush with the header text.
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                            RadioButton(selected = isSelected, onClick = null)
                        }
                        Column(modifier = Modifier.weight(1f).padding(vertical = DesignTokens.SpacingXSmall)) {
                            Text(
                                text = stringResource(option.label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text =
                                    if (option.source == QuickAnswerSource.AI_PROVIDER && aiProviderName != null) {
                                        stringResource(R.string.settings_quick_answer_source_ai_named_desc, aiProviderName)
                                    } else {
                                        stringResource(option.description)
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (option.source == QuickAnswerSource.AI_PROVIDER && onOpenAiProviderSettings != null) {
                            val settingsLabel =
                                stringResource(R.string.desc_launch_app, stringResource(R.string.common_ai_provider))
                            AppIconButton(onClick = onOpenAiProviderSettings, tooltip = settingsLabel) {
                                Icon(
                                    imageVector = MaterialSymbols.SettingsOutlined,
                                    contentDescription = settingsLabel,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(DesignTokens.IconSize),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
