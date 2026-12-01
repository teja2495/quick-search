package com.tk.quicksearch.settings.settingsDetailScreen

import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.AppDetailsContent
import com.tk.quicksearch.search.apps.loadAppDetails
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.models.AppInfo
import java.util.Locale
import com.tk.quicksearch.shared.ui.components.AppTextButton

@Composable
internal fun AppDetailsDialog(
    app: AppInfo,
    iconPackPackage: String?,
    onOpenAppInfo: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val iconResult =
        rememberAppIcon(
            packageName = app.packageName,
            iconPackPackage = iconPackPackage,
            userHandleId = app.userHandleId,
        )
    val notAvailableText = stringResource(R.string.settings_app_info_not_available)
    val metadata =
        remember(app.launchCountKey(), context, notAvailableText) {
            loadAppDetails(context = context, app = app, fallback = notAvailableText)
        }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.ItemRowSpacing),
                ) {
                    Box(modifier = Modifier.size(DesignTokens.Spacing40), contentAlignment = Alignment.Center) {
                        if (iconResult.bitmap != null) {
                            Image(
                                bitmap = iconResult.bitmap,
                                contentDescription = null,
                                modifier = Modifier.size(DesignTokens.Spacing40).clip(AppShapes.medium),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            Text(
                                text = app.appName.take(1).uppercase(Locale.getDefault()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Text(
                    text = metadata.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            AppDetailsContent(
                details = metadata,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            AppTextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.common_close))
            }
        },
        dismissButton = {
            TonalButton(
                text = stringResource(R.string.action_app_info),
                onClick = {
                    onDismiss()
                    onOpenAppInfo(app)
                },
            )
        },
    )
}
