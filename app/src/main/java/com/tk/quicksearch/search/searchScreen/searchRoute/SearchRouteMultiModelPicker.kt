package com.tk.quicksearch.search.searchScreen.searchRoute

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.MultiModelPickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether the multi-model picker is open. [open] first asks for it, and it shows once the keyboard
 * is down. [open] is stable so it can be provided to the engine buttons.
 */
@Stable
internal class MultiModelPickerState {
    var requested by mutableStateOf(false)
    var visible by mutableStateOf(false)
    val open: () -> Unit = { requested = true }

    fun close() {
        requested = false
        visible = false
    }
}

@Composable
internal fun rememberMultiModelPickerState(): MultiModelPickerState = remember { MultiModelPickerState() }

/** The picker opened by long pressing the Quick Answer button; Search asks every checked model. */
@Composable
internal fun MultiModelPickerHost(
    state: MultiModelPickerState,
    viewModel: SearchViewModel,
    uiState: SearchUiState,
) {
    if (!state.requested) return
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    LaunchedEffect(Unit) {
        viewModel.refreshAvailableLlmModels()
        // Quick Answer leaves the search bar's keyboard up. A drawer opened over it keeps the
        // keyboard's height as bottom padding after the keyboard closes, so close it first.
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        withTimeoutOrNull(KEYBOARD_CLOSE_TIMEOUT_MS) {
            snapshotFlow { imeInsets.getBottom(density) }.first { it == 0 }
        }
        state.visible = true
    }
    if (!state.visible) return
    val savedSelections by
        produceState<List<LlmModelSelection>?>(initialValue = null) {
            value = withContext(Dispatchers.IO) { viewModel.getMultiModelSelections() }
        }
    MultiModelPickerDialog(
        savedSelections = savedSelections,
        activeProviderId = uiState.quickAnswerLlmProviderId,
        modelsByProvider = uiState.availableLlmModelsByProvider,
        configuredProviderIds = uiState.llmApiKeyLast4ByProvider.keys,
        onSearch = { selections ->
            state.close()
            viewModel.requestMultiModelQuickAnswer(uiState.query, selections)
        },
        onDismiss = state::close,
    )
}

/** How long the picker waits for the keyboard to close before opening anyway. */
private const val KEYBOARD_CLOSE_TIMEOUT_MS = 600L
