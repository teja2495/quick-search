package com.tk.quicksearch.search.pm

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.R
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.shared.ui.components.AppAlertDialog
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import kotlinx.coroutines.launch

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
    if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return

    SegmentedTile(index = index, count = count) {
        SettingsToggleRow(
            title = stringResource(R.string.pm_integration_title),
            checked = PMService.isConnected,
            onCheckedChange = { checked ->
                if (checked) isConnecting = true else scope.launch { PMService.disconnect(context) }
            },
            leadingIcon = MaterialSymbols.Key,
            isFirstItem = true,
            isLastItem = true,
        )
    }
    if (isConnecting) PMConnectDialog(activity, onDismiss = { isConnecting = false })
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun PMConnectDialog(activity: FragmentActivity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    // Plain remember: the password must not be saved with the screen's state.
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<PMError?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    fun connect() {
        if (isWorking || password.isEmpty()) return
        isWorking = true
        error = null
        scope.launch {
            val bytes = password.toByteArray()
            try {
                if (PMService.connect(activity, bytes)) onDismiss()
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
        title = { Text(stringResource(R.string.pm_prompt_connect)) },
        text = {
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            AppOutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    error = null
                },
                label = stringResource(R.string.pm_master_password),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                singleLine = true,
                isError = error != null,
                readOnly = isWorking,
                supportingText = error?.let { { Text(stringResource(it.messageRes)) } },
                keyboardOptions =
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { connect() }),
                visualTransformation = remember { PasswordVisualTransformation() },
            )
        },
        confirmButton = {
            AppTextButton(onClick = ::connect, enabled = !isWorking && password.isNotEmpty()) {
                Text(stringResource(R.string.pm_connect))
            }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    )
}
