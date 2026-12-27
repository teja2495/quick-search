package com.tk.quicksearch.app.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppMessages

private const val POLICY_URL = "https://github.com/teja2495/quick-search/blob/main/PRIVACY_POLICY.md"

internal fun openPrivacyPolicy(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(POLICY_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }.onFailure {
        AppMessages.show(context, context.getString(R.string.common_error_unable_to_open, context.getString(R.string.common_privacy_policy)))
    }
}
