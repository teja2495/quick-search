package com.tk.quicksearch.tools.quickAnswer

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.tools.inlineSearch.SearchToolType
import com.tk.quicksearch.search.searchScreen.shared.InformationCard
import com.tk.quicksearch.search.searchScreen.shared.InformationCardCopyAction
import com.tk.quicksearch.search.searchScreen.shared.InformationCardFooter
import com.tk.quicksearch.search.searchScreen.shared.InformationCardShareAction
import com.tk.quicksearch.search.searchScreen.shared.InformationCardSpeakAction
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.shared.ui.theme.DesignTokens

internal val AiResultCardMinHeight = 175.dp

@Composable
internal fun GeminiResultCard(
        showWallpaperBackground: Boolean,
        showAttribution: Boolean,
        usedModelId: String?,
        llmProviderId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI,
        isAttributionClickable: Boolean = false,
        onGeminiModelInfoClick: () -> Unit = {},
        onOpenQuickAnswerConfigure: () -> Unit = {},
        copyText: String? = null,
        /** Adds read-aloud and share next to copy. For Quick Answers only; tool results just copy. */
        showSpeakAndShare: Boolean = false,
        toolAttribution: ToolAttribution? = null,
        footerText: String? = null,
        /** Makes [footerText] a button, e.g. to open the source an answer came from. */
        onFooterClick: (() -> Unit)? = null,
        /** Logo shown before [footerText], tinted like the text. */
        @DrawableRes footerIconRes: Int? = null,
        /** Pinned to the bottom of the card, just above the footer, however short the content. */
        aboveFooter: (@Composable () -> Unit)? = null,
        /** Shown at the end of the footer, after any copy action. */
        footerAction: (@Composable () -> Unit)? = null,
        /** Draws the loading animation over the card while [isLoading], then brings the content into focus. */
        aurora: AnswerAuroraState? = null,
        isLoading: Boolean = false,
        content: @Composable () -> Unit,
) {
    ColumnWithContent(
            showWallpaperBackground = showWallpaperBackground,
            content = content,
            showAttribution = showAttribution,
            usedModelId = usedModelId,
            llmProviderId = llmProviderId,
            isAttributionClickable = isAttributionClickable,
            onGeminiModelInfoClick = onGeminiModelInfoClick,
            onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
            copyText = copyText,
            showSpeakAndShare = showSpeakAndShare,
            toolAttribution = toolAttribution,
            footerText = footerText,
            onFooterClick = onFooterClick,
            footerIconRes = footerIconRes,
            aboveFooter = aboveFooter,
            footerAction = footerAction,
            aurora = aurora,
            isLoading = isLoading,
    )
}

/** Tool branding shown at the bottom of a result card in place of the AI provider attribution. */
internal data class ToolAttribution(
        val icon: ImageVector,
        @param:StringRes val titleRes: Int,
)

@Composable
private fun ColumnWithContent(
        showWallpaperBackground: Boolean,
        content: @Composable () -> Unit,
        showAttribution: Boolean,
        usedModelId: String?,
        llmProviderId: QuickAnswerLlmProviderId,
        isAttributionClickable: Boolean,
        onGeminiModelInfoClick: () -> Unit,
        onOpenQuickAnswerConfigure: () -> Unit,
        copyText: String?,
        showSpeakAndShare: Boolean,
        toolAttribution: ToolAttribution?,
        footerText: String?,
        onFooterClick: (() -> Unit)?,
        @DrawableRes footerIconRes: Int?,
        aboveFooter: (@Composable () -> Unit)?,
        footerAction: (@Composable () -> Unit)?,
        aurora: AnswerAuroraState?,
        isLoading: Boolean,
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    // Flat (compact) cards have no container to fill, so they size to the answer.
    val cardMinHeight = if (!LocalCompactLayoutEnabled.current) AiResultCardMinHeight else 0.dp
    val cardModifier =
            Modifier.fillMaxWidth()
                    .then(if (aurora != null) Modifier.answerAurora(aurora, isLoading) else Modifier)
                    .heightIn(min = cardMinHeight)
                    .let { baseModifier ->
                        if (copyText.isNullOrBlank()) {
                            baseModifier
                        } else {
                            baseModifier.combinedClickable(
                                    onClick = {},
                                    onLongClickLabel = stringResource(R.string.calculator_copy_result),
                                    onLongClick = {
                                        clipboardManager.setText(AnnotatedString(copyText))
                                    },
                            )
                        }
                    }

    InformationCard(
            modifier = cardModifier,
            showWallpaperBackground = showWallpaperBackground,
    ) {
        if (aurora != null) {
            Box(modifier = Modifier.answerReveal(aurora)) { content() }
        } else {
            content()
        }
        val copyAnswer = copyText?.takeIf { it.isNotBlank() }
        val footerLabel = footerText?.takeIf { it.isNotBlank() }
        if (toolAttribution != null || showAttribution || footerLabel != null || copyAnswer != null || footerAction != null) {
            // Pins the footer to the card's bottom edge when the answer is shorter than the minimum height.
            Spacer(modifier = Modifier.weight(1f))
            aboveFooter?.let { pinned ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { pinned() }
            }
            InformationCardFooter(
                    modifier = if (aurora != null) Modifier.auroraFooterReveal(aurora) else Modifier,
                    source = {
                        if (toolAttribution != null) {
                            ToolAttributionRow(icon = toolAttribution.icon, titleRes = toolAttribution.titleRes)
                        } else if (footerLabel != null) {
                            Box(
                                    modifier =
                                            if (onFooterClick != null) {
                                                // Same touch target and ripple inset as the AI provider attribution.
                                                Modifier.offset(x = -DesignTokens.SpacingXSmall)
                                                        .heightIn(min = 48.dp)
                                                        .clip(AppShapes.small)
                                                        .clickable(role = Role.Button, onClick = onFooterClick)
                                                        .padding(horizontal = DesignTokens.SpacingXSmall)
                                            } else {
                                                Modifier
                                            },
                                    contentAlignment = Alignment.CenterStart,
                            ) {
                                Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
                                ) {
                                    footerIconRes?.let { iconRes ->
                                        Image(
                                                painter = painterResource(iconRes),
                                                contentDescription = null,
                                                colorFilter = ColorFilter.tint(informationAttributionContentColor()),
                                                modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                            text = footerLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = informationAttributionContentColor(),
                                    )
                                }
                            }
                        } else if (showAttribution) {
                            AiProviderAttributionRow(
                                    usedModelId = usedModelId,
                                    llmProviderId = llmProviderId,
                                    isClickable = isAttributionClickable,
                                    onClick = onGeminiModelInfoClick,
                                    onLongClick = onOpenQuickAnswerConfigure,
                            )
                        }
                    },
                    actions = {
                        copyAnswer?.let {
                            if (showSpeakAndShare) InformationCardSpeakAction(text = it)
                            InformationCardCopyAction(text = it)
                            if (showSpeakAndShare) InformationCardShareAction(text = it)
                        }
                        footerAction?.invoke()
                    },
            )
        }
    }
}

@Composable
private fun informationAttributionContentColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun AnthropicClaudeWordmark(
        contentDescription: String,
        modifier: Modifier = Modifier,
        wordmarkTextColor: Color,
) {
    Box(modifier = modifier) {
        Image(
                painter = painterResource(R.drawable.claude_wordmark_mark),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                colorFilter = null,
                modifier = Modifier.fillMaxSize(),
        )
        Image(
                painter = painterResource(R.drawable.claude_wordmark_type),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(wordmarkTextColor),
                modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun GeminiWordmark(
        contentDescription: String,
        modifier: Modifier = Modifier,
        wordmarkTextColor: Color,
) {
    Box(modifier = modifier) {
        Image(
                painter = painterResource(R.drawable.gemini_wordmark_mark),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                colorFilter = null,
                modifier = Modifier.fillMaxSize(),
        )
        Image(
                painter = painterResource(R.drawable.gemini_wordmark_type),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(wordmarkTextColor),
                modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun GemmaWordmark(
        contentDescription: String,
        modifier: Modifier = Modifier,
        wordmarkTextColor: Color,
) {
    Box(modifier = modifier) {
        Image(
                painter = painterResource(R.drawable.gemma_wordmark_mark),
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                colorFilter = null,
                modifier = Modifier.fillMaxSize(),
        )
        Image(
                painter = painterResource(R.drawable.gemma_wordmark_type),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(wordmarkTextColor),
                modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Attribution row showing the branding for the provider that generated the answer. */
@Composable
internal fun AiProviderAttributionRow(
        modifier: Modifier = Modifier,
        usedModelId: String? = null,
        llmProviderId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI,
        isClickable: Boolean = false,
        onClick: () -> Unit = {},
        onLongClick: () -> Unit = {},
) {
    val contentColor = informationAttributionContentColor()
    val poweredByText = stringResource(R.string.quick_answer_powered_by)
    val isGemma = usedModelId?.lowercase()?.startsWith("gemma-") == true
    val rowModifier =
            if (isClickable) {
                // Full footer height as the touch target, with a rounded ripple around the wordmark.
                // The offset cancels the ripple's side padding so the wordmark stays on the body inset.
                modifier
                        .offset(x = -DesignTokens.SpacingXSmall)
                        .heightIn(min = 48.dp)
                        .clip(AppShapes.small)
                        .combinedClickable(
                                role = Role.Button,
                                onClick = onClick,
                                onLongClick = onLongClick,
                        )
                        .padding(horizontal = DesignTokens.SpacingXSmall)
            } else {
                modifier
            }
    Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        val definition = QuickAnswerLlmProviderRegistry.definition(llmProviderId)
        if (definition == null) {
            Text(
                    text = usedModelId.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
            )
            return@Row
        }
        when (val attribution = definition.branding.attribution) {
            is AiProviderAttribution.Wordmark ->
                Image(
                        painter = painterResource(attribution.drawable),
                        contentDescription = poweredByText,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(contentColor),
                        modifier = Modifier.height(attribution.heightDp.dp).aspectRatio(attribution.aspectRatio),
                )
            AiProviderAttribution.Claude ->
                AnthropicClaudeWordmark(
                        contentDescription = poweredByText,
                        wordmarkTextColor = contentColor,
                        modifier = Modifier.height(18.dp).aspectRatio(689.97997f / 148.17999f),
                )
            AiProviderAttribution.Label ->
                Row(
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
                        verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                            painter = painterResource(definition.branding.icon),
                            contentDescription = poweredByText,
                            modifier = Modifier.size(16.dp),
                    )
                    Text(
                            text = stringResource(definition.nameRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                    )
                }
            AiProviderAttribution.Gemini ->
                if (isGemma) {
                    GemmaWordmark(
                            contentDescription = poweredByText,
                            wordmarkTextColor = contentColor,
                            modifier = Modifier.height(18.dp).aspectRatio(250f / 64f),
                    )
                } else {
                    GeminiWordmark(
                            contentDescription = poweredByText,
                            wordmarkTextColor = contentColor,
                            modifier = Modifier.height(14.dp).aspectRatio(288f / 65f),
                    )
                }
        }
    }
}

/** Attribution row showing calculator branding. */
@Composable
internal fun CalculatorAttributionRow(
        modifier: Modifier = Modifier,
        toolType: SearchToolType = SearchToolType.CALCULATOR,
) {
    ToolAttributionRow(
        modifier = modifier,
        icon = toolType.attributionIcon(),
        titleRes = toolType.setting.titleRes,
    )
}

/** Attribution row showing a tool's icon and name. */
@Composable
internal fun ToolAttributionRow(
        icon: ImageVector,
        @StringRes titleRes: Int,
        modifier: Modifier = Modifier,
) {
    val contentColor = informationAttributionContentColor()
    Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        // Decorative: the label beside it already names the tool for screen readers.
        Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
        )
        Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
        )
    }
}
