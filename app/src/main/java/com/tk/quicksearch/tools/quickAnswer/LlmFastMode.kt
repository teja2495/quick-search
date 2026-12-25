package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Fast Mode is one setting per provider, so every screen that shows it reads this shared value. */
internal object LlmFastModeStore {
    private val _enabledProviders = MutableStateFlow<Set<QuickAnswerLlmProviderId>>(emptySet())
    val enabledProviders = _enabledProviders.asStateFlow()

    suspend fun load(
        context: Context,
        providerId: QuickAnswerLlmProviderId,
    ) {
        val enabled = withContext(Dispatchers.IO) { UserAppPreferences(context).isLlmFastModeEnabled(providerId) }
        publish(providerId, enabled)
    }

    fun set(
        context: Context,
        providerId: QuickAnswerLlmProviderId,
        enabled: Boolean,
    ) {
        UserAppPreferences(context).setLlmFastModeEnabled(providerId, enabled)
        publish(providerId, enabled)
    }

    private fun publish(
        providerId: QuickAnswerLlmProviderId,
        enabled: Boolean,
    ) = _enabledProviders.update { if (enabled) it + providerId else it - providerId }
}

internal data class LlmFastModeState(
    val enabled: Boolean,
    val onChange: (Boolean) -> Unit,
)

/** Fast Mode for [providerId], or null when the provider doesn't offer it. */
@Composable
internal fun rememberLlmFastMode(providerId: QuickAnswerLlmProviderId): LlmFastModeState? {
    if (!supportsFastMode(providerId)) return null
    val context = LocalContext.current.applicationContext
    val enabledProviders by LlmFastModeStore.enabledProviders.collectAsState()
    LaunchedEffect(providerId) { LlmFastModeStore.load(context, providerId) }
    val enabled = providerId in enabledProviders
    return remember(context, providerId, enabled) {
        LlmFastModeState(enabled) { LlmFastModeStore.set(context, providerId, it) }
    }
}
