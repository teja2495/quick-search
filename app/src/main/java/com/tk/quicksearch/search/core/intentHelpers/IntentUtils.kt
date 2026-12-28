package com.tk.quicksearch.search.core.intentHelpers

import android.app.Application
import android.content.Intent
import android.net.Uri

/** Basic intent utilities. */
internal object IntentUtils {
    /** Checks if the given intent can be resolved by any activity. */
    fun canResolveIntent(
        context: Application,
        intent: Intent,
    ): Boolean = intent.resolveActivity(context.packageManager) != null

    /**
     * An intent opening [url] in [packageName], or null when that app doesn't handle it. Naming the
     * package works even when Android 12+ hasn't approved the app for the link ("Open supported links"
     * is off), which otherwise sends the link to the browser.
     */
    fun createAppLinkIntent(
        context: Application,
        url: String,
        packageName: String,
    ): Intent? =
        Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .apply {
                setPackage(packageName)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }.takeIf { canResolveIntent(context, it) }

    /** Creates an intent with package URI and NEW_TASK flag. */
    fun createPackageIntent(
        action: String,
        packageName: String,
    ): Intent =
        Intent(action).apply {
            data = android.net.Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}