package com.tk.quicksearch.search.pm

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.R
import com.tk.quicksearch.settings.shared.AliasPill
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.settings.shared.pullUnderTitle
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppOutlinedSecureTextField
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import kotlinx.coroutines.launch

private const val MAX_NAME_LENGTH = 30

/** PM's name on screen: the user's own, or the default. */
@Composable
internal fun pmDisplayName(): String = PMService.customName ?: stringResource(R.string.pm_title)

/** Whether [PMIntegrationSettingTile] has anything to show: only on the author's own phone. */
@Composable
internal fun isPMSettingVisible(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) { PMService.refresh(context) }
    return PMService.isAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
}

/** The PM tile in More Options' integrations group. */
@Composable
internal fun PMIntegrationSettingTile(index: Int, count: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findFragmentActivity() }
    var isConnecting by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var isFileNeeded by remember { mutableStateOf(false) }
    // Plain remember: a vault is too large for the screen's saved state.
    var backup by remember { mutableStateOf<ByteArray?>(null) }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && activity != null) {
                scope.launch {
                    showingErrors(activity) {
                        backup = PMService.readBackup(activity, uri)
                        isConnecting = true
                    }
                }
            }
        }
    if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

    SegmentedTile(index = index, count = count) {
        SettingsToggleRow(
            title = stringResource(R.string.pm_integration_title, pmDisplayName()),
            checked = PMService.isConnected,
            onCheckedChange = { checked ->
                if (!checked) {
                    scope.launch { PMService.disconnect(context) }
                } else if (!isChecking) {
                    isChecking = true
                    scope.launch {
                        try {
                            showingErrors(activity) {
                                backup = null
                                try {
                                    PMService.requireVault(activity)
                                    isConnecting = true
                                } catch (error: PMException) {
                                    if (error.error != PMError.VAULT_MISSING) throw error
                                    isFileNeeded = true
                                }
                            }
                        } finally {
                            isChecking = false
                        }
                    }
                }
            },
            subtitleContent =
                if (PMService.isConnected) {
                    {
                        AliasPill(
                            text = AnnotatedString(PMService.customName ?: stringResource(R.string.pm_rename)),
                            leadingIcon = MaterialSymbols.Edit,
                            onClick = { isRenaming = true },
                            onClearClick = PMService.customName?.let { { PMService.rename(context, "") } },
                            modifier = Modifier.pullUnderTitle(),
                        )
                    }
                } else {
                    null
                },
            leadingIcon = MaterialSymbols.Key,
            isFirstItem = true,
            isLastItem = true,
        )
    }
    if (isFileNeeded) {
        PMChooseFileDialog(
            onChoose = {
                isFileNeeded = false
                // Backup files have no type of their own that Android knows.
                filePicker.launch(arrayOf("*/*"))
            },
            onDismiss = { isFileNeeded = false },
        )
    }
    if (isConnecting) {
        PMConnectDialog(
            activity,
            backup,
            onDismiss = {
                isConnecting = false
                backup = null
            },
        )
    }
    if (isRenaming) PMRenameDialog(onDismiss = { isRenaming = false })
}

@Composable
private fun PMRenameDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val currentName = pmDisplayName()
    var name by remember { mutableStateOf(TextFieldValue(currentName, TextRange(0, currentName.length))) }

    fun save() {
        // Typing the default name is the same as not having one.
        PMService.rename(context, name.text.takeIf { it.trim() != context.getString(R.string.pm_title) }.orEmpty())
        onDismiss()
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pm_rename)) },
        text = {
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            AppOutlinedTextField(
                value = name,
                onValueChange = { if (it.text.length <= MAX_NAME_LENGTH) name = it },
                label = stringResource(R.string.pm_name),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { AppTextButton(onClick = ::save) { Text(stringResource(R.string.dialog_save)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
private fun PMChooseFileDialog(onChoose: () -> Unit, onDismiss: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pm_prompt_connect, pmDisplayName())) },
        text = { Text(stringResource(R.string.pm_error_vault_missing)) },
        confirmButton = { AppTextButton(onClick = onChoose) { Text(stringResource(R.string.pm_choose_file)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun PMConnectDialog(activity: FragmentActivity, backup: ByteArray?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    // Plain remember: the password must not be saved with the screen's state.
    val password = remember { TextFieldState() }
    var error by remember { mutableStateOf<PMError?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    fun connect() {
        if (isWorking || password.text.isEmpty()) return
        isWorking = true
        error = null
        scope.launch {
            val bytes = password.text.toString().toByteArray()
            try {
                if (PMService.connect(activity, bytes, backup)) onDismiss()
            } catch (failure: PMException) {
                error = failure.error
            } finally {
                bytes.fill(0)
                isWorking = false
            }
        }
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pm_prompt_connect, pmDisplayName())) },
        text = {
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            AppOutlinedSecureTextField(
                state = password,
                label = stringResource(R.string.pm_master_password),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                isError = error != null,
                supportingText = error?.let { { Text(it.message(activity)) } },
                keyboardOptions =
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                onKeyboardAction = { connect() },
                // Secure fields have no read-only mode, so edits are undone while connecting.
                inputTransformation =
                    InputTransformation {
                        if (isWorking) {
                            revertAllChanges()
                        } else if (!originalText.contentEquals(asCharSequence())) {
                            error = null
                        }
                    },
            )
        },
        confirmButton = {
            AppTextButton(onClick = ::connect, enabled = !isWorking && password.text.isNotEmpty()) {
                Text(stringResource(R.string.pm_connect))
            }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}
