package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.location.UserLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The user's location for AI questions, or null while the setting is off or no location is available. */
internal suspend fun aiLocationContext(
    context: Context,
    userPreferences: UserAppPreferences,
): UserLocation? =
    withContext(Dispatchers.IO) {
        if (BuildConfig.DEVICE_LOCATION &&
            userPreferences.isBooleanSettingEnabled(BooleanSettings.AI_CURRENT_LOCATION.setting)
        ) {
            UserLocation.current(context)
        } else {
            null
        }
    }

/** The personal context sent with a question, followed by the location when there is one. */
internal fun personalContextWithLocation(
    personalContext: String,
    location: UserLocation?,
): String? =
    listOfNotNull(
        personalContext.trim().ifEmpty { null },
        location?.let { "Current location: ${it.promptText()}. Use it only when it's relevant to the question." },
    ).joinToString("\n\n").ifEmpty { null }
