package com.tk.quicksearch.search.pm

import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REVEAL_MS = 15_000L
private const val MASKED_VALUE = "••••••••"

/** The most of the screen the sheet takes up, drag handle included. */
private const val MAX_HEIGHT_FRACTION = 0.85f

/** [AppBottomSheet]'s 4dp handle and its padding. */
private val DRAG_HANDLE_HEIGHT = 4.dp + DesignTokens.SpacingMedium * 2

private class OpenItem(val item: PMItem, val fields: List<PMField>)

/**
 * Returns the action that unlocks an item with a fingerprint and shows it in a sheet, which this also
 * hosts. Leaving the screen locks the vault and closes the sheet.
 */
@Composable
internal fun rememberPMOpener(): (PMItem) -> Unit {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val generation = PMService.lockGeneration
    var openItem by remember(generation) { mutableStateOf<OpenItem?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { PMService.refresh(context) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        openItem = null
        PMService.lock()
    }
    val activity = remember(context) { context.findFragmentActivity() }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity != null) {
        openItem?.let { PMItemSheet(activity, it, generation, onDismiss = { openItem = null }) }
    }
    return remember(activity, generation, lifecycle) {
        { item ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && activity != null) {
                scope.launch {
                    showingErrors(activity) {
                        val fields = PMService.fields(activity, item.id) ?: return@showingErrors
                        if (PMService.isCurrent(generation) && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            openItem = OpenItem(item, fields)
                        }
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun PMItemSheet(activity: FragmentActivity, open: OpenItem, generation: Long, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val revealed = remember(open) { mutableStateMapOf<Long, String>() }

    suspend fun valueOf(field: PMField): String? {
        if (!PMService.isCurrent(generation)) return null
        val value = field.value ?: revealed[field.id] ?: PMService.value(activity, open.item.id, field.id)
        return value?.takeIf { PMService.isCurrent(generation) }
    }

    AppBottomSheet(onDismissRequest = onDismiss, avoidKeyboard = false) { dismiss ->
        // Keeps the vault out of screenshots, screen recordings and the recent apps preview.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        // The sheet adds its drag handle and the navigation bar around this content.
        val sheetChrome =
            DRAG_HANDLE_HEIGHT + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            modifier =
                Modifier
                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * MAX_HEIGHT_FRACTION - sheetChrome)
                    .padding(horizontal = DesignTokens.SpacingLarge)
                    .padding(bottom = DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            AppDrawerHeader(onClose = dismiss) {
                Text(text = open.item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // Only the fields scroll, so the title and the close button stay in view.
            Column(
                modifier = Modifier.weight(1f, fill = false).clip(AppShapes.large).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall / 2),
            ) {
                open.fields.forEachIndexed { index, field ->
                    val revealedValue = revealed[field.id]
                    if (revealedValue != null) {
                        LaunchedEffect(field.id) {
                            delay(REVEAL_MS)
                            revealed.remove(field.id)
                        }
                    }
                    FieldTile(
                        field = field,
                        shownValue = field.value ?: revealedValue,
                        index = index,
                        count = open.fields.size,
                        onCopy = {
                            scope.launch {
                                showingErrors(activity) {
                                    val value = valueOf(field) ?: return@showingErrors
                                    val copied =
                                        PMField.copyValue(field.kind, value)?.let { PMClipboard.copy(activity, it) } == true
                                    if (!copied) throw PMException(PMError.COPY_FAILED)
                                    // Newer versions of Android confirm a copy themselves.
                                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                        AppMessages.show(activity, R.string.home_copied)
                                    }
                                }
                            }
                        },
                        onToggleReveal = {
                            if (revealedValue != null) {
                                revealed.remove(field.id)
                            } else {
                                scope.launch {
                                    showingErrors(activity) { valueOf(field)?.let { revealed[field.id] = it } }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldTile(
    field: PMField,
    /** Null while masked. */
    shownValue: String?,
    index: Int,
    count: Int,
    onCopy: () -> Unit,
    onToggleReveal: () -> Unit,
) {
    SegmentedTile(index = index, count = count, onClick = onCopy) {
        SegmentedTileRow(
            title = field.label.ifEmpty { stringResource(field.kind.nameRes) },
            description =
                when {
                    shownValue == null -> MASKED_VALUE
                    field.kind == PMField.Kind.ONE_TIME_CODE -> rememberOneTimeCode(shownValue)
                    else -> PMField.displayValue(field.kind, shownValue)
                },
            trailing =
                if (field.isMasked) {
                    {
                        val label =
                            stringResource(if (shownValue == null) R.string.pm_show_value else R.string.pm_hide_value)
                        AppIconButton(onClick = onToggleReveal, tooltip = label) {
                            Icon(
                                imageVector = if (shownValue == null) MaterialSymbols.Visibility else MaterialSymbols.VisibilityOff,
                                contentDescription = label,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    null
                },
        )
    }
}

/** The current code and the seconds it has left; never the secret, even when it can't be read. */
@Composable
private fun rememberOneTimeCode(secret: String): String {
    val code = remember(secret) { OneTimeCode.parse(secret) } ?: return MASKED_VALUE
    val text by produceState("", code) {
        while (true) {
            val now = System.currentTimeMillis()
            value = "${code.codeAt(now / 1000)} · ${code.secondsRemaining(now / 1000)}"
            delay(1000 - now % 1000)
        }
    }
    return text
}

internal suspend fun showingErrors(activity: FragmentActivity, body: suspend () -> Unit) {
    try {
        body()
    } catch (error: PMException) {
        AppMessages.show(activity, error.error.message(activity), long = true)
    }
}
