package com.tk.quicksearch.shared.permissions

import com.tk.quicksearch.shared.ui.theme.AppColors
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens

private const val SOURCE_CODE_URL = "https://github.com/teja2495/quick-search"

/**
 * Compact checklist of the three promises shown at the top of both permissions pages:
 * every permission is optional, your data stays on your device, and the code is public. They sit
 * in one card on the segmented tile color, with a footer linking to the privacy policy (in the app)
 * and the source code (in the browser).
 */
@Composable
fun PermissionsTrustPoints(
    onOpenPrivacyPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accent = trustAccentColor()
    val openSource = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_CODE_URL)))
        }
        Unit
    }

    val sourceDescription = stringResource(R.string.settings_feedback_github_desc)

    SegmentedTile(index = 0, count = 1, modifier = modifier) {
        Column {
            Column(
                modifier =
                    Modifier.padding(
                        horizontal = SegmentedTileContentPadding,
                        vertical = DesignTokens.SpacingMedium,
                    ),
            ) {
                TrustPointLine(text = stringResource(R.string.permissions_trust_optional), accent = accent)
                TrustPointLine(text = stringResource(R.string.permissions_trust_on_device), accent = accent)
                TrustPointLine(text = stringResource(R.string.permissions_trust_open_source), accent = accent)
            }
            HorizontalDivider(color = AppColors.SettingsDivider)
            // Both links share the taller one's height when a translated label wraps.
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                FooterLink(
                    label = stringResource(R.string.common_privacy_policy),
                    icon = MaterialSymbols.ChevronRight,
                    onClick = onOpenPrivacyPolicy,
                    modifier = Modifier.weight(1f),
                )
                VerticalDivider(color = AppColors.SettingsDivider)
                FooterLink(
                    label = stringResource(R.string.permissions_trust_view_code),
                    icon = MaterialSymbols.OpenInNew,
                    onClick = openSource,
                    modifier = Modifier.weight(1f).semantics { contentDescription = sourceDescription },
                )
            }
        }
    }
}

@Composable
private fun TrustPointLine(
    text: String,
    accent: Color,
) {
    Row(
        // Keep all three checklist lines on the same rhythm.
        modifier = Modifier.fillMaxWidth().heightIn(min = DesignTokens.Spacing28),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        Icon(
            imageVector = MaterialSymbols.Check,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(DesignTokens.IconSizeSmall),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One half of the card's footer; the whole half is the touch target. */
@Composable
private fun FooterLink(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxHeight()
                .heightIn(min = DesignTokens.MinTouchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = DesignTokens.SpacingMedium, vertical = DesignTokens.SpacingSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall, Alignment.CenterHorizontally),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(DesignTokens.SpacingLarge),
        )
    }
}

@Composable
internal fun trustAccentColor(): Color {
    return AppColors.TrustAccent
}
