package com.tk.quicksearch.search.searchScreen.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.anniversary.AnniversaryCelebration
import com.tk.quicksearch.search.anniversary.AnniversaryCelebrationPopup
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.shared.ui.components.AppBottomPopup
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
internal fun ReleaseNotesDrawer(
    versionName: String?,
    onAcknowledge: () -> Unit,
    onOpenPage: (SettingsDetailType) -> Unit,
    // The celebration popup's blur behind it; off in the overlay, which floats over other apps.
    blurBehind: Boolean = true,
) {
    // A celebration popup comes first when this user is due to see it (see AnniversaryCelebration),
    // and the release notes' back arrow returns to it. Once it has been on screen, another surface
    // showing these release notes opens on the notes instead.
    val celebration = AnniversaryCelebration.current
    var showCelebration by rememberSaveable {
        mutableStateOf(celebration != null && !AnniversaryCelebration.hasShownPopup)
    }
    if (showCelebration && celebration != null) {
        AnniversaryCelebrationPopup(
            celebration = celebration,
            versionName = versionName,
            onContinue = { showCelebration = false },
            blurBehind = blurBehind,
        )
        return
    }
    val context = LocalContext.current
    val releaseNotesMarkdown = remember {
        context.assets.open("RELEASE_NOTES.md").bufferedReader().use { it.readText() }
    }
    val bulletPoints = remember(releaseNotesMarkdown) {
        parseReleaseNotesBulletPoints(releaseNotesMarkdown)
    }
    val title =
        if (versionName != null) {
            stringResource(R.string.release_notes_title, versionName)
        } else {
            stringResource(R.string.release_notes_title_no_version)
        }

    AppBottomPopup(
        onDismiss = onAcknowledge,
        contentCardColor = AppColors.DialogBackground,
        contentSpacing = 8.dp,
        contentTopPadding = DesignTokens.SpacingSmall,
        contentBottomPadding = DesignTokens.SpacingSmall,
        showContentScrollbar = true,
        title = {
            Text(text = title)
        },
        belowCardContent = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (celebration != null) {
                    val backLabel = stringResource(R.string.desc_navigate_back)
                    AppIconButton(
                        onClick = { showCelebration = true },
                        tooltip = backLabel,
                        style = AppIconButtonStyle.Tonal,
                    ) {
                        Icon(imageVector = MaterialSymbols.ArrowBack, contentDescription = backLabel)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
                AppTextButton(onClick = { onOpenPage(SettingsDetailType.RELEASE_NOTES) }) {
                    Text(text = stringResource(R.string.release_notes_previous_versions))
                }
                AppButton(onClick = onAcknowledge) {
                    Text(text = stringResource(R.string.release_notes_action_got_it))
                }
            }
        },
    ) {
        ReleaseNotesBulletList(bulletPoints = bulletPoints)
    }
}

@Composable
private fun ReleaseNotesBulletList(
    bulletPoints: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        bulletPoints.forEach { point ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = point,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private fun parseReleaseNotesBulletPoints(markdown: String): List<String> {
    val bulletPattern = Regex("^\\s*[-*+]\\s+(.+)$")
    val numberedPattern = Regex("^\\s*\\d+\\.\\s+(.+)$")
    return markdown
        .lineSequence()
        .mapNotNull { rawLine ->
            val line = rawLine.trim()
            when {
                line.isBlank() -> null
                else -> {
                    bulletPattern.matchEntire(line)?.groupValues?.get(1)
                        ?: numberedPattern.matchEntire(line)?.groupValues?.get(1)
                        ?: line.takeIf { !it.startsWith("#") }
                }
            }
        }.map { it.trim() }
        .filter { it.isNotEmpty() }
        .toList()
}
