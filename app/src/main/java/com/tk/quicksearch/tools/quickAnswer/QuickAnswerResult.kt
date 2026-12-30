package com.tk.quicksearch.tools.quickAnswer

import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.shared.ui.components.TipBanner
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.tk.quicksearch.shared.util.FeedbackUtils
import com.tk.quicksearch.shared.util.PhoneEmailLinkifiedText
import com.tk.quicksearch.shared.ui.components.AppTonalButton

/** Composable that displays Quick Answer results with loading, success, and error states. */
@Composable
fun QuickAnswerResult(
        quickAnswerState: QuickAnswerState,
        quickAnswerLlmProviderId: QuickAnswerLlmProviderId,
        showWallpaperBackground: Boolean = false,
        onGeminiModelInfoClick: () -> Unit = {},
        onOpenQuickAnswerConfigure: () -> Unit = {},
        hasApiKey: Boolean = false,
        onSearchOnGoogle: (String) -> Unit = {},
        onSearchWithAiProvider: (String) -> Unit = {},
        onPhoneNumberClick: (String) -> Unit = {},
        onEmailClick: (String) -> Unit = {},
) {
    if (quickAnswerState.status == QuickAnswerStatus.Idle) return
    if (quickAnswerState.modelPages.isNotEmpty()) {
        MultiModelQuickAnswerResult(
            quickAnswerState = quickAnswerState,
            showWallpaperBackground = showWallpaperBackground,
            onPhoneNumberClick = onPhoneNumberClick,
            onEmailClick = onEmailClick,
        )
        return
    }

    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    // "No notifications" comes from the app rather than a model, so there is nothing to credit or copy.
    val isEmptyNotificationSummary =
            quickAnswerState.isNotificationSummary && quickAnswerState.usedModelId == null
    val showAttribution =
            quickAnswerState.status == QuickAnswerStatus.Success &&
                    !quickAnswerState.answer.isNullOrBlank() &&
                    !quickAnswerState.isQuickSearchHelp &&
                    !quickAnswerState.isWikipedia &&
                    !isEmptyNotificationSummary
    val uriHandler = LocalUriHandler.current
    val wikipediaFooter =
            stringResource(R.string.search_engine_wikipedia).takeIf {
                quickAnswerState.isWikipedia && quickAnswerState.status == QuickAnswerStatus.Success
            }
    val wikipediaArticleUrl = quickAnswerState.wikipediaArticleUrl
    val showHelpContact =
            quickAnswerState.isQuickSearchHelp && quickAnswerState.status != QuickAnswerStatus.Loading
    val effectiveProviderId = quickAnswerState.llmProviderId ?: quickAnswerLlmProviderId
    val noMatchQuery =
            quickAnswerState.activeQuery?.trim()?.takeIf {
                it.isNotEmpty() &&
                    quickAnswerState.isWikipediaNoMatch &&
                    quickAnswerState.status == QuickAnswerStatus.Error
            }
    val isLoading = quickAnswerState.status == QuickAnswerStatus.Loading
    val aurora = LocalAnswerAurora.current
    var fallbackTipDismissed by remember(quickAnswerState.activeQuery) {
        mutableStateOf(false)
    }

    LaunchedEffect(quickAnswerState.status) {
        if (quickAnswerState.status == QuickAnswerStatus.Loading) {
            fallbackTipDismissed = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        if (quickAnswerState.showWebSearchFallbackTip && !fallbackTipDismissed) {
            TipBanner(
                text = stringResource(R.string.gemini_web_search_quota_fallback_tip),
                onDismiss = { fallbackTipDismissed = true },
            )
        }

        GeminiResultCard(
            showWallpaperBackground = showWallpaperBackground,
            showAttribution = showAttribution,
            usedModelId = quickAnswerState.usedModelId,
            llmProviderId = effectiveProviderId,
            isAttributionClickable = true,
            onGeminiModelInfoClick = onGeminiModelInfoClick,
            onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
            copyText = quickAnswerState.answer.takeUnless { isEmptyNotificationSummary },
            showSpeakAndShare = true,
            footerText = wikipediaFooter,
            onFooterClick = wikipediaArticleUrl?.let { url -> { uriHandler.openUri(url) } },
            footerIconRes = R.drawable.wikipedia.takeIf { wikipediaFooter != null },
            aurora = aurora,
            isLoading = isLoading,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // Help and no-match cards fill the card's minimum height so their buttons sit at the bottom.
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .then(
                                if (showHelpContact || noMatchQuery != null) {
                                    Modifier.heightIn(min = AiResultCardMinHeight)
                                } else {
                                    Modifier
                                },
                            ).padding(DesignTokens.SpacingLarge),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                    ) {
                        if (quickAnswerState.isNotificationSummary && !isLoading) {
                            Text(
                                text = stringResource(R.string.notification_summary_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        when (quickAnswerState.status) {
                            QuickAnswerStatus.Loading -> {
                                // The card draws the loading animation; this holds its height.
                                Box(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .height(AiResultCardMinHeight - DesignTokens.SpacingLarge * 2)
                                            .progressSemantics(),
                                )
                            }
                            QuickAnswerStatus.Success -> {
                                if (quickAnswerState.isQuickSearchHelp && quickAnswerState.answer == null) {
                                    Text(
                                        text = stringResource(R.string.quick_search_help_intro),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                quickAnswerState.answer?.let { answer ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        ClickableQuickAnswerText(
                                            text = answer,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            onPhoneNumberClick = onPhoneNumberClick,
                                            onEmailClick = onEmailClick,
                                            onLongClick = {
                                                clipboardManager.setText(AnnotatedString(answer))
                                            },
                                        )
                                    }
                                }
                            }
                            QuickAnswerStatus.Error -> {
                                Text(
                                    text = quickAnswerState.errorMessage
                                        ?: stringResource(R.string.quick_answer_error_generic),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            QuickAnswerStatus.Idle -> {}
                        }
                    }
                    if (showHelpContact) {
                        QuickSearchHelpContactButton(
                            question = quickAnswerState.activeQuery.orEmpty(),
                            modifier = Modifier.padding(top = DesignTokens.SpacingMedium),
                        )
                    }
                    if (quickAnswerState.needsNotificationAccess) {
                        NotificationAccessButton(modifier = Modifier.padding(top = DesignTokens.SpacingMedium))
                    }
                    if (noMatchQuery != null) {
                        WikipediaNoMatchActions(
                            showAiProvider = hasApiKey,
                            onSearchOnGoogle = { onSearchOnGoogle(noMatchQuery) },
                            onSearchWithAiProvider = { onSearchWithAiProvider(noMatchQuery) },
                            modifier = Modifier.padding(top = DesignTokens.SpacingMedium),
                        )
                    }
                }
            }
        }
    }
}

/** Opens the feedback email prefilled with the `@help` question, minus the alias. */
@Composable
private fun QuickSearchHelpContactButton(
    question: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    AppTonalButton(
        onClick = {
            FeedbackUtils.launchFeedbackEmail(context, QuickSearchHelp.stripAlias(question))
        },
        modifier = modifier,
        tone = AppButtonTone.Secondary,
        size = AppButtonSize.ExtraSmall,
        icon = MaterialSymbols.MailOutline,
    ) {
        Text(
            text = stringResource(R.string.quick_search_help_contact_developer),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun NotificationAccessButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AppTonalButton(
        onClick = { NotificationDotsPermission.openNotificationListenerSettings(context) },
        modifier = modifier,
        tone = AppButtonTone.Secondary,
        size = AppButtonSize.ExtraSmall,
        icon = MaterialSymbols.Notifications,
    ) {
        Text(
            text = stringResource(R.string.notification_summary_allow_access),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/**
 * Subtle fallbacks under "No Wikipedia article found", centered in one row: the AI provider (when a
 * key is set) on the left and Google on the right. Side by side, the labels drop "Search with".
 */
@Composable
private fun WikipediaNoMatchActions(
    showAiProvider: Boolean,
    onSearchOnGoogle: () -> Unit,
    onSearchWithAiProvider: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall, Alignment.CenterHorizontally),
    ) {
        if (showAiProvider) {
            NoMatchActionButton(
                label = stringResource(R.string.common_ai_provider),
                icon = MaterialSymbols.AutoAwesome,
                onClick = onSearchWithAiProvider,
            )
        }
        NoMatchActionButton(
            label =
                stringResource(
                    if (showAiProvider) R.string.search_engine_google else R.string.dictionary_search_on_google,
                ),
            icon = MaterialSymbols.Search,
            onClick = onSearchOnGoogle,
        )
    }
}

@Composable
private fun NoMatchActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    AppTonalButton(
        onClick = onClick,
        tone = AppButtonTone.Secondary,
        size = AppButtonSize.ExtraSmall,
        icon = icon,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

/** Composable that displays text with clickable phone numbers and email IDs. */
@Composable
private fun ClickableQuickAnswerText(
        text: String,
        style: androidx.compose.ui.text.TextStyle,
        color: Color,
        onPhoneNumberClick: (String) -> Unit,
        onEmailClick: (String) -> Unit,
        onLongClick: () -> Unit,
) {
    PhoneEmailLinkifiedText(
            text = text,
            style = style,
            color = color,
            linkColor = MaterialTheme.colorScheme.primary,
            onPhoneNumberClick = onPhoneNumberClick,
            onEmailClick = onEmailClick,
            onLongClick = onLongClick,
    )
}
