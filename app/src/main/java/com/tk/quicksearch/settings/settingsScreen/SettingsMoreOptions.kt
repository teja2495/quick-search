package com.tk.quicksearch.settings.settingsScreen

import com.tk.quicksearch.settings.autoBackup.AutoBackupState
import com.tk.quicksearch.settings.autoBackup.AutoBackupStatusLine
import androidx.compose.ui.semantics.Role
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonDefaults
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.AppTopAppBar
import com.tk.quicksearch.settings.aboutSettings.preloadFeaturesMarkdown
import com.tk.quicksearch.settings.aboutSettings.preloadPrivacyPolicy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.app.navigation.launchRateQuickSearch
import com.tk.quicksearch.app.navigation.launchSubreddit
import com.tk.quicksearch.settings.shared.*
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import com.tk.quicksearch.shared.featureFlags.HiddenFeatures
import com.tk.quicksearch.shared.featureFlags.HiddenFeaturesTapCounter
import com.tk.quicksearch.shared.util.FeedbackUtils
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.components.ConnectedButtonRowScope
import com.tk.quicksearch.shared.ui.components.ConnectedButtonRow

/**
 * More options section with rating, feedback, GitHub, and features.
 */
@Composable
fun SettingsMoreOptions(
    modifier: Modifier = Modifier,
    onOpenReleaseNotes: () -> Unit = {},
    onOpenFeaturesList: () -> Unit = {},
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        preloadFeaturesMarkdown(context)
        preloadPrivacyPolicy(context)
    }

    val onSendFeedback = {
        FeedbackUtils.launchFeedbackEmail(context, null)
    }

    val onOpenGitHub = {
        val url = "https://github.com/teja2495/quick-search"
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (e: Exception) {
            // Handle case where browser is not available
        }
    }

    val onOpenFeatures = {
        onOpenFeaturesList()
    }

    val onOpenDeveloperGooglePlay: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/developer?id=Teja+Karlapudi"),
                ),
            )
        }
    }

    val onOpenDeveloperGitHub: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/teja2495/")))
        }
    }

    val feedbackItems =
        listOf(
            SettingsCardItem(
                title = stringResource(R.string.settings_release_notes_title),
                description = stringResource(R.string.settings_release_notes_desc),
                icon = MaterialSymbols.RocketLaunch,
                actionOnPress = onOpenReleaseNotes,
            ),
            SettingsCardItem(
                title = stringResource(R.string.settings_all_quick_search_features),
                description = stringResource(R.string.settings_all_quick_search_features_desc),
                icon = MaterialSymbols.FormatListBulleted,
                actionOnPress = onOpenFeatures,
            ),
            SettingsCardItem(
                title = stringResource(R.string.settings_feedback_send_title),
                description = stringResource(R.string.settings_feedback_send_desc),
                icon = MaterialSymbols.Email,
                actionOnPress = onSendFeedback,
            ),
            SettingsCardItem(
                title = stringResource(R.string.settings_feedback_rate_title),
                description = stringResource(R.string.settings_feedback_rate_desc),
                iconResId = R.drawable.google_play,
                actionOnPress = { launchRateQuickSearch(context) },
            ),
            SettingsCardItem(
                title = stringResource(R.string.nudge_reddit_title),
                description = stringResource(R.string.nudge_reddit_desc),
                iconResId = R.drawable.reddit,
                actionOnPress = { launchSubreddit(context) },
            ),
            SettingsCardItem(
                title = stringResource(R.string.settings_feedback_github_title),
                description = stringResource(R.string.settings_feedback_github_desc),
                iconResId = R.drawable.ic_github,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                actionOnPress = onOpenGitHub,
            ),
        )

    // Feedback rows, then More apps closes the group.
    val count = feedbackItems.size + 1
    SegmentedGroup(modifier = modifier) {
        feedbackItems.forEachIndexed { index, item ->
            SettingsSegmentNavigationRow(item = item, index = index, count = count)
        }

        SegmentedTile(index = count - 1, count = count) {
            // Title row, then a connected Google Play / GitHub pair in the Backup button style.
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(DesignTokens.SpacingLarge),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
                ) {
                    TonalIconBadge(icon = MaterialSymbols.Apps)
                    Text(
                        text = stringResource(R.string.settings_more_apps_from_developer_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                ConnectedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                    height = BackupButtonHeight,
                    pressMorph = false,
                ) {
                    backupButton(
                        text = stringResource(R.string.search_engine_google_play),
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.google_play),
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color.Unspecified,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        onClick = onOpenDeveloperGooglePlay,
                    )
                    backupButton(
                        text = stringResource(R.string.settings_github_label),
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_github),
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        onClick = onOpenDeveloperGitHub,
                    )
                }
            }
        }
    }
}

/**
 * Quiet Privacy Policy and Open Source Licenses links that end the settings screen. They share one
 * line with a dot between them; when a translation or large font doesn't fit, they stack without it.
 */
@Composable
fun SettingsLegalLinks(
    onOpenPrivacyPolicy: () -> Unit,
    onOpenOssLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            SettingsLegalLink(R.string.common_privacy_policy, onOpenPrivacyPolicy)
            SettingsLegalLink(R.string.settings_open_source_licenses_title, onOpenOssLicenses)
            Box(
                modifier =
                    Modifier
                        .size(LegalLinkSeparatorSize)
                        .background(legalLinkColor(), AppShapes.full),
            )
        },
    ) { measurables, constraints ->
        val (privacy, licenses, dot) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = constraints.maxWidth
        val rowWidth = privacy.width + dot.width + licenses.width
        if (rowWidth <= width) {
            val height = maxOf(privacy.height, licenses.height)
            layout(width, height) {
                val start = (width - rowWidth) / 2
                privacy.placeRelative(start, (height - privacy.height) / 2)
                dot.placeRelative(start + privacy.width, (height - dot.height) / 2)
                licenses.placeRelative(start + privacy.width + dot.width, (height - licenses.height) / 2)
            }
        } else {
            layout(width, privacy.height + licenses.height) {
                privacy.placeRelative((width - privacy.width) / 2, 0)
                licenses.placeRelative((width - licenses.width) / 2, privacy.height)
            }
        }
    }
}

@Composable
private fun SettingsLegalLink(
    @androidx.annotation.StringRes label: Int,
    onClick: () -> Unit,
) {
    AppTextButton(
        onClick = onClick,
        tone = AppButtonTone.Custom(legalLinkColor()),
        contentPadding = PaddingValues(horizontal = DesignTokens.SpacingSmall),
    ) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun legalLinkColor() =
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = AppColors.ContentStrongAlpha)

private val LegalLinkSeparatorSize = 3.dp

/**
 * Backup tile: title and description over a connected Import / Export button pair. With an
 * auto-backup scheduled, the description shows its last backup instead.
 */
@Composable
internal fun BackupRestoreRow(
    index: Int,
    count: Int,
    onImportClick: () -> Unit,
    onExportClick: () -> Unit,
    autoBackup: AutoBackupState? = null,
) {
    SegmentedTile(index = index, count = count) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = DesignTokens.SpacingLarge,
                        vertical = DesignTokens.SpacingLarge,
                    ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                TonalIconBadge(icon = MaterialSymbols.History)
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing)) {
                    Text(
                        text = stringResource(R.string.settings_backup_restore_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (autoBackup != null) {
                        AutoBackupStatusLine(autoBackup)
                    } else {
                        Text(
                            text = stringResource(R.string.settings_backup_restore_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            ConnectedButtonRow(
                modifier = Modifier.fillMaxWidth(),
                height = BackupButtonHeight,
                pressMorph = false,
            ) {
                backupButton(
                    text = stringResource(R.string.settings_backup_import_button),
                    icon = { BackupButtonIcon(MaterialSymbols.Download) },
                    onClick = onImportClick,
                )
                backupButton(
                    text = stringResource(R.string.settings_backup_export_button),
                    icon = { BackupButtonIcon(MaterialSymbols.Upload) },
                    onClick = onExportClick,
                )
            }
        }
    }
}

@Composable
private fun BackupButtonIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(ButtonDefaults.IconSize),
    )
}

/** A button of a backup/links row: [icon] then a single-line [text]. */
private fun ConnectedButtonRowScope.backupButton(
    text: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    button(onClick = onClick) {
        icon()
        Spacer(modifier = Modifier.width(DesignTokens.SpacingSmall))
        Text(text = text, maxLines = 1)
    }
}

private val BackupButtonHeight = 48.dp

/**
 * Header component for the settings screen.
 */
@Composable
fun SettingsHeader(onBack: () -> Unit) {
    AppTopAppBar(
        title = stringResource(R.string.settings_gesture_settings),
        onBack = onBack,
    )
}

/**
 * App identity footer at the bottom of the settings screen: icon, name, version, and developer link.
 * Tapping the version repeatedly shows or hides the features behind [FeatureFlag].
 */
@Composable
fun SettingsVersionDisplay(
    onHiddenFeaturesToggled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val versionName = getAppVersionName() ?: BuildConfig.VERSION_NAME
    val appName = stringResource(R.string.app_name)
    val versionLabel = stringResource(R.string.app_menu_version, versionName)
    val developerName = stringResource(R.string.settings_feedback_developer_name)
    val madeByLabel = stringResource(R.string.settings_feedback_developer_made_by)

    val versionTapCounter = remember { HiddenFeaturesTapCounter() }
    val versionTapInteractionSource = remember { MutableInteractionSource() }
    val identityModifier =
        Modifier.combinedClickable(
            interactionSource = versionTapInteractionSource,
            indication = null,
            onClick = {
                // Nothing to unlock when no feature is being held back.
                if (FeatureFlag.entries.isNotEmpty() && versionTapCounter.onTap(SystemClock.uptimeMillis())) {
                    val messageRes =
                        if (HiddenFeatures.toggle()) {
                            R.string.hidden_features_enabled
                        } else {
                            R.string.hidden_features_disabled
                        }
                    Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
                    onHiddenFeaturesToggled()
                }
            },
            onLongClick = {
                FeedbackUtils.launchFeedbackEmailWithCrashLog(context)
            },
        )
    val onDeveloperClick = {
        val url = "https://teja2495.github.io/teja-karlapudi-links/"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
        }
    }
    // Bento: the icon tile spans both rows; name/version and the credit stack to its right.
    val outer = DesignTokens.SegmentedListOuterCorner
    val inner = DesignTokens.SegmentedListInnerCorner
    val gap = DesignTokens.SegmentedListGap
    val tileColor = AppColors.getSettingsCardContainerColor()
    val iconShape = AppShapes.connected(start = outer, end = inner)
    val nameShape = AppShapes.corners(topStart = inner, topEnd = outer, bottomEnd = inner, bottomStart = inner)
    val creditShape = AppShapes.corners(topStart = inner, topEnd = inner, bottomEnd = outer, bottomStart = inner)
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        // The icon and name tiles both allow long-press feedback.
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(iconShape)
                    .background(tileColor, iconShape)
                    .then(identityModifier),
        ) {
            VersionFooterCookie()
            VersionFooterLogo()
        }
        // Icon tile takes a third of the width so all three tiles have about the same area.
        Column(
            modifier = Modifier.weight(2f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            // App name leads; the version sits beneath it as a tonal pill.
            Column(
                verticalArrangement = Arrangement.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(nameShape)
                        .background(tileColor, nameShape)
                        .then(identityModifier)
                        .padding(horizontal = DesignTokens.SpacingXLarge, vertical = DesignTokens.SpacingLarge),
            ) {
                Text(
                    text = appName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(DesignTokens.SpacingXSmall))
                Text(
                    text = versionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier =
                        Modifier
                            .clip(AppShapes.full)
                            .background(MaterialTheme.colorScheme.secondaryContainer, AppShapes.full)
                            .padding(horizontal = DesignTokens.SpacingSmall + 2.dp, vertical = 2.dp),
                )
            }
            // Developer credit, with a round link button so the tile reads as tappable.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(creditShape)
                        .background(tileColor, creditShape)
                        .clickable(role = Role.Button, onClick = onDeveloperClick)
                        .padding(start = DesignTokens.SpacingXLarge, end = DesignTokens.SpacingLarge),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = madeByLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = developerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(DesignTokens.SpacingSmall))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(DesignTokens.Spacing40)
                            .background(MaterialTheme.colorScheme.secondaryContainer, AppShapes.cookie4),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall),
                    )
                }
            }
        }
    }
}

/**
 * Cookie behind the app icon. It turns slowly while at least half of it is on screen and pauses
 * where it is when scrolled away, so it costs no frames while hidden.
 */
@Composable
private fun VersionFooterCookie() {
    var isVisible by remember { mutableStateOf(false) }
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        while (true) {
            // Continue from the paused angle so resuming never jumps.
            val start = rotation.value % 360f
            rotation.snapTo(start)
            rotation.animateTo(
                targetValue = start + 360f,
                animationSpec = tween(durationMillis = VersionFooterCookieRotationMillis, easing = LinearEasing),
            )
        }
    }
    Box(
        modifier =
            Modifier
                .size(VersionFooterCookieSize)
                .onVisibilityChanged(minFractionVisible = 0.5f) { visible -> isVisible = visible }
                .graphicsLayer { rotationZ = rotation.value }
                .background(MaterialTheme.colorScheme.secondaryContainer, AppShapes.cookie9),
    )
}

/** The logo without its icon background, in the colors made for how light the cookie is. */
@Composable
private fun VersionFooterLogo() {
    val isDarkCookie =
        MaterialTheme.colorScheme.secondaryContainer.luminance() < DesignTokens.DarkModeLuminanceThreshold
    Image(
        painter =
            painterResource(
                if (isDarkCookie) R.drawable.ic_launcher_logo_fg_dark else R.drawable.ic_launcher_logo_fg_light,
            ),
        contentDescription = null,
        // The drawable has the adaptive icon's empty margin, which may overflow the logo's bounds.
        modifier =
            Modifier
                .size(VersionFooterLogoSize)
                .wrapContentSize(unbounded = true)
                .size(VersionFooterLogoSize * LauncherCanvasToLogoRatio),
    )
}

private val VersionFooterLogoSize = 44.dp

// The logo is about 47dp wide on the 108dp adaptive icon canvas.
private const val LauncherCanvasToLogoRatio = 108f / 47f
private val VersionFooterCookieSize = 88.dp

// Looping period, not a transition duration, so it stays local (see DESIGN_SYSTEM.md motion).
private const val VersionFooterCookieRotationMillis = 16_000
