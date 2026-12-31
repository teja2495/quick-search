package com.tk.quicksearch.search.core

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val booleanSettingWrites = Dispatchers.IO.limitedParallelism(1)

internal fun SearchViewModel.setBooleanSetting(setting: BooleanSetting, enabled: Boolean) {
    viewModelScope.launch(booleanSettingWrites) {
        userPreferences.setBooleanSetting(setting, enabled)
        if (setting == BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting) {
            val application = getApplication<Application>()
            if (enabled) TinyAsrStore.download(application) else TinyAsrStore.remove(application)
        }
        updateConfigState { state ->
            state.copy(booleanSettings = state.booleanSettings + (setting.preferenceKey to enabled))
        }
        if (setting == BooleanSettings.APP_USAGE_FROM_SYSTEM.setting) refreshAppUsageMetadata()
    }
}

/** Saves how long typing must pause before Automatically Open Top Result acts. */
internal fun SearchViewModel.setAutoOpenTopResultDelay(delayMs: Int) {
    viewModelScope.launch(booleanSettingWrites) {
        userPreferences.setAutoOpenTopResultDelayMs(delayMs)
        updateConfigState { state ->
            state.copy(autoOpenTopResultDelayMs = UiPreferences.normalizeAutoOpenTopResultDelayMs(delayMs))
        }
    }
}
