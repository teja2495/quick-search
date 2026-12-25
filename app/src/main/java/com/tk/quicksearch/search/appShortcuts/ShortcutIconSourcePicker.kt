package com.tk.quicksearch.search.appShortcuts

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.IconPackManager
import com.tk.quicksearch.search.apps.IconPackPickerDrawer
import com.tk.quicksearch.search.core.IconPackInfo
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.searchEngines.loadCustomIconAsBase64
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.AppTonalButton
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ShortcutIconMaxSizePx = 256

/**
 * Returns an action that lets the user pick a shortcut icon. With icon packs installed it opens
 * their icons, with a button for choosing an image file; otherwise it goes straight to the file
 * picker. The chosen icon is stored as an image, so it survives the icon pack being uninstalled.
 */
@Composable
internal fun rememberShortcutIconSourcePicker(
    shortcutName: String,
    onIconPicked: (iconBase64: String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnIconPicked by rememberUpdatedState(onIconPicked)
    // Null while the icon pack drawer is closed.
    var iconPacks by remember { mutableStateOf<List<IconPackInfo>?>(null) }
    val pickFile = rememberShortcutIconFilePicker(onIconPicked)

    iconPacks?.let { packs ->
        IconPackPickerDrawer(
            itemName = shortcutName,
            initialIconPacks = packs,
            onDismiss = { iconPacks = null },
            onIconSelected = { iconPackPackage, drawableName ->
                iconPacks = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        loadIconPackIconAsBase64(context, iconPackPackage, drawableName)
                    }?.let { currentOnIconPicked(it) }
                }
            },
            footer = {
                ChooseImageFileButton(
                    onClick = {
                        iconPacks = null
                        pickFile()
                    },
                )
            },
        )
    }

    return {
        scope.launch {
            val installedPacks =
                withContext(Dispatchers.IO) { IconPackManager.findInstalledIconPacks(context) }
            if (installedPacks.isEmpty()) {
                pickFile()
            } else {
                iconPacks = installedPacks
            }
        }
    }
}

/**
 * Changes the icon a shortcut shows in Quick Search. Picking an icon or an image file saves it
 * right away; the popup stays open behind the file picker, so cancelling returns to it.
 *
 * @param onSave Called with the new icon, or null to reset it. The caller dismisses.
 */
@Composable
internal fun AppShortcutIconDrawer(
    shortcut: StaticShortcut,
    hasCustomIcon: Boolean,
    onDismiss: () -> Unit,
    onSave: (iconBase64: String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnSave by rememberUpdatedState(onSave)
    val pickFile = rememberShortcutIconFilePicker(onSave)

    IconPackPickerDrawer(
        itemName = shortcutDisplayName(shortcut),
        onDismiss = onDismiss,
        onIconSelected = { iconPackPackage, drawableName ->
            scope.launch {
                withContext(Dispatchers.IO) {
                    loadIconPackIconAsBase64(context, iconPackPackage, drawableName)
                }?.let { currentOnSave(it) }
            }
        },
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                ChooseImageFileButton(onClick = pickFile)
                if (hasCustomIcon) {
                    AppTextButton(
                        onClick = { onSave(null) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_reset_app_shortcut_icon))
                    }
                }
            }
        },
    )
}

@Composable
private fun ChooseImageFileButton(onClick: () -> Unit) {
    AppTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.icon_picker_choose_file))
    }
}

@Composable
private fun rememberShortcutIconFilePicker(onIconPicked: (iconBase64: String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnIconPicked by rememberUpdatedState(onIconPicked)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                withContext(Dispatchers.IO) {
                    loadCustomIconAsBase64(context, uri, maxSizePx = ShortcutIconMaxSizePx)
                }?.let { currentOnIconPicked(it) }
            }
        }
    return { launcher.launch(arrayOf("image/*")) }
}

private fun loadIconPackIconAsBase64(
    context: Context,
    iconPackPackage: String,
    drawableName: String,
): String? {
    val bitmap =
        IconPackManager
            .loadDrawableBitmap(context, iconPackPackage, drawableName, ShortcutIconMaxSizePx)
            ?.asAndroidBitmap()
            ?: return null
    return ByteArrayOutputStream().use { out ->
        if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } else {
            null
        }
    }
}
