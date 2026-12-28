package com.tk.quicksearch.search.core

import androidx.lifecycle.viewModelScope
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.appSettings.BooleanSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val booleanSettingWrites = Dispatchers.IO.limitedParallelism(1)

internal fun SearchViewModel.setBooleanSetting(setting: BooleanSetting, enabled: Boolean) {
    viewModelScope.launch(booleanSettingWrites) {
        userPreferences.setBooleanSetting(setting, enabled)
        updateConfigState { state ->
            state.copy(booleanSettings = state.booleanSettings + (setting.preferenceKey to enabled))
        }
        if (setting == BooleanSettings.APP_USAGE_FROM_SYSTEM.setting) refreshAppUsageMetadata()
    }
}
