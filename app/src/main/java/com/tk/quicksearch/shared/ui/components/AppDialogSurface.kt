package com.tk.quicksearch.shared.ui.components

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes

/** Standard frame for centered dialogs whose content supplies its own layout and actions. */
@Composable
fun AppDialogSurface(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val hostKeyboardOpen = rememberHostKeyboardOpen()
    PreserveHostKeyboardStateEffect()
    ReportOpenPopupEffect()
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        DialogWindowIgnoresHostKeyboardEffect(hostKeyboardOpen)
        val enterProgress =
            rememberPopupWindowEnterProgress(fillWindow = false, durationMillis = AppMotion.DurationShort)
        Surface(
            modifier =
                modifier
                    .graphicsLayer {
                        val progress = enterProgress.value
                        alpha = progress
                        val scale = DialogEnterStartScale + (1f - DialogEnterStartScale) * progress
                        scaleX = scale
                        scaleY = scale
                    }
                    .dialogEdgeGlow(AppShapes.extraLarge),
            shape = AppShapes.extraLarge,
            color = AppColors.DialogBackground,
            content = content,
        )
    }
}

/** Scale a centered dialog grows from as it opens. */
private const val DialogEnterStartScale = 0.9f
