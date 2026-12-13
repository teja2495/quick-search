package com.tk.quicksearch.search.core

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val overlaySettingWrites = Dispatchers.IO.limitedParallelism(1)

internal fun SearchViewModel.setOverlayTransparency(transparency: Float) {
    val sanitized = transparency.coerceIn(0f, 1f)
    viewModelScope.launch(overlaySettingWrites) {
        userPreferences.setOverlayTransparency(sanitized)
        updateConfigState { it.copy(overlayTransparency = sanitized) }
    }
}
