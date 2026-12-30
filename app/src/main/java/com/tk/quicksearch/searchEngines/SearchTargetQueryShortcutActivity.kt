package com.tk.quicksearch.searchEngines

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpGate
import com.tk.quicksearch.search.apps.appLock.SearchTargetAppLock
import com.tk.quicksearch.search.core.intentHelpers.IntentHelpers
import com.tk.quicksearch.search.core.intentHelpers.SearchIntents
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.shared.util.isLikelyWebUrl
import com.tk.quicksearch.search.data.appShortcutRepository.SearchTargetShortcutMode
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import com.tk.quicksearch.overlay.OverlayModeController
import com.tk.quicksearch.shared.util.AppLanguageManager

class SearchTargetQueryShortcutActivity : FragmentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedAppLanguage(this)
        super.onCreate(savedInstanceState)
        val shortcutIntent = intent
        val lockPackages = shortcutTargetPackages(shortcutIntent)
        SpeedBumpGate.runBeforeSearching(
            this,
            lockPackages,
            // Null when the shortcut was opened from Quick Search, which already ran the pause.
            openedPackage = { shortcutOpenedPackage(shortcutIntent, lockPackages)?.takeUnless(SpeedBumpGate::consumePass) },
            onCancelled = ::finish,
        ) {
            handleShortcutIntent(shortcutIntent)
            finish()
        }
    }

    /** Apps this shortcut could open, so a locked one is gated like a direct search. */
    private fun shortcutTargetPackages(intent: Intent?): List<String> {
        if (intent?.action != ACTION_LAUNCH_SEARCH_TARGET_QUERY_SHORTCUT) return emptyList()
        val query = intent.getStringExtra(EXTRA_QUERY)?.trim().orEmpty()
        return when (intent.getStringExtra(EXTRA_TARGET_TYPE)) {
            TARGET_TYPE_ENGINE -> {
                val engine =
                    intent.getStringExtra(EXTRA_ENGINE_NAME)
                        ?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
                        ?: return emptyList()
                val amazonDomain =
                    if (engine == SearchEngine.AMAZON) UserAppPreferences(this).getAmazonDomain() else null
                SearchTargetAppLock.enginePackages(this, query, engine, amazonDomain)
            }
            TARGET_TYPE_BROWSER ->
                SearchTargetAppLock.browserPackages(intent.getStringExtra(EXTRA_BROWSER_PACKAGE).orEmpty())
            TARGET_TYPE_CUSTOM ->
                SearchTargetAppLock.customPackages(
                    this,
                    query,
                    intent.getStringExtra(EXTRA_CUSTOM_URL_TEMPLATE).orEmpty(),
                    intent.getStringExtra(EXTRA_CUSTOM_BROWSER_PACKAGE),
                )
            else -> emptyList()
        }
    }

    /** The app this shortcut opens; only an engine has more than one candidate in [lockPackages]. */
    private fun shortcutOpenedPackage(
        intent: Intent?,
        lockPackages: List<String>,
    ): String? {
        if (intent?.getStringExtra(EXTRA_TARGET_TYPE) != TARGET_TYPE_ENGINE) return lockPackages.firstOrNull()
        val engine =
            intent.getStringExtra(EXTRA_ENGINE_NAME)
                ?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
                ?.takeUnless { it == SearchEngine.DIRECT_SEARCH }
                ?: return null
        val amazonDomain = if (engine == SearchEngine.AMAZON) UserAppPreferences(this).getAmazonDomain() else null
        return SearchIntents.openedPackage(application, intent.getStringExtra(EXTRA_QUERY)?.trim().orEmpty(), engine, amazonDomain)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        val action = intent?.action
        if (action != ACTION_LAUNCH_SEARCH_TARGET_QUERY_SHORTCUT) {
            return
        }

        val query = intent.getStringExtra(EXTRA_QUERY)?.trim().orEmpty()
        val targetType = intent.getStringExtra(EXTRA_TARGET_TYPE).orEmpty()
        if (query.isBlank()) {
            return
        }

        val app = application as Application
        val userPreferences = UserAppPreferences(this)
        val shouldAddQueryToHistory = !intent.getBooleanExtra(EXTRA_SKIP_QUERY_HISTORY, false)

        when (targetType) {
            TARGET_TYPE_ENGINE -> {
                val engineName = intent.getStringExtra(EXTRA_ENGINE_NAME)
                val engine = engineName?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() } ?: return

                if (engine == SearchEngine.DIRECT_SEARCH) {
                    startActivity(
                        Intent(this, MainActivity::class.java).apply {
                            setAction(MainActivity.ACTION_SEARCH_TARGET_SHORTCUT)
                            putExtra(MainActivity.EXTRA_SHORTCUT_QUERY, query)
                            putExtra(MainActivity.EXTRA_SHORTCUT_TARGET_ENGINE, engine.name)
                            putExtra(OverlayModeController.EXTRA_FORCE_NORMAL_LAUNCH, true)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        },
                    )
                    return
                }

                if (shouldAddQueryToHistory) {
                    userPreferences.addRecentItem(RecentSearchEntry.Query(query))
                }
                val amazonDomain =
                    if (engine == SearchEngine.AMAZON) {
                        userPreferences.getAmazonDomain()
                    } else {
                        null
                    }
                IntentHelpers.openSearchUrl(app, query, engine, amazonDomain, ::showToastMessage)
            }

            TARGET_TYPE_BROWSER -> {
                val browserPackage = intent.getStringExtra(EXTRA_BROWSER_PACKAGE).orEmpty()
                if (browserPackage.isBlank()) return
                val browserShortcutMode =
                    intent
                        .getStringExtra(EXTRA_BROWSER_SHORTCUT_MODE)
                        ?.let {
                            runCatching { SearchTargetShortcutMode.valueOf(it) }.getOrNull()
                        } ?: SearchTargetShortcutMode.AUTO
                if (shouldAddQueryToHistory) {
                    userPreferences.addRecentItem(RecentSearchEntry.Query(query))
                }
                when (browserShortcutMode) {
                    SearchTargetShortcutMode.FORCE_URL ->
                        IntentHelpers.openBrowserUrl(app, query, browserPackage, ::showToastMessage)
                    SearchTargetShortcutMode.FORCE_SEARCH ->
                        IntentHelpers.openBrowserSearch(app, query, browserPackage, ::showToastMessage)
                    SearchTargetShortcutMode.AUTO -> {
                        if (isLikelyWebUrl(query)) {
                            IntentHelpers.openBrowserUrl(app, query, browserPackage, ::showToastMessage)
                        } else {
                            IntentHelpers.openBrowserSearch(app, query, browserPackage, ::showToastMessage)
                        }
                    }
                }
            }

            TARGET_TYPE_CUSTOM -> {
                val urlTemplate = intent.getStringExtra(EXTRA_CUSTOM_URL_TEMPLATE).orEmpty()
                if (urlTemplate.isBlank()) return
                val customBrowserPackage = intent.getStringExtra(EXTRA_CUSTOM_BROWSER_PACKAGE)?.ifBlank { null }
                if (shouldAddQueryToHistory) {
                    userPreferences.addRecentItem(RecentSearchEntry.Query(query))
                }
                IntentHelpers.openCustomSearchUrl(app, query, urlTemplate, customBrowserPackage, ::showToastMessage)
            }
        }
    }

    private fun showToastMessage(
        stringResId: Int,
        formatArg: String?,
    ) {
        val message = runCatching { getString(stringResId, formatArg.orEmpty()) }.getOrElse { getString(stringResId) }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_LAUNCH_SEARCH_TARGET_QUERY_SHORTCUT =
            "com.tk.quicksearch.action.LAUNCH_SEARCH_TARGET_QUERY_SHORTCUT"

        const val EXTRA_QUERY = "com.tk.quicksearch.extra.SHORTCUT_QUERY"
        const val EXTRA_TARGET_TYPE = "com.tk.quicksearch.extra.SHORTCUT_TARGET_TYPE"
        const val EXTRA_ENGINE_NAME = "com.tk.quicksearch.extra.SHORTCUT_ENGINE_NAME"
        const val EXTRA_BROWSER_PACKAGE = "com.tk.quicksearch.extra.SHORTCUT_BROWSER_PACKAGE"
        const val EXTRA_BROWSER_SHORTCUT_MODE = "com.tk.quicksearch.extra.SHORTCUT_BROWSER_SHORTCUT_MODE"
        const val EXTRA_CUSTOM_URL_TEMPLATE = "com.tk.quicksearch.extra.SHORTCUT_CUSTOM_URL_TEMPLATE"
        const val EXTRA_CUSTOM_BROWSER_PACKAGE = "com.tk.quicksearch.extra.SHORTCUT_CUSTOM_BROWSER_PACKAGE"
        const val EXTRA_SKIP_QUERY_HISTORY = "com.tk.quicksearch.extra.SKIP_SHORTCUT_QUERY_HISTORY"

        const val TARGET_TYPE_ENGINE = "engine"
        const val TARGET_TYPE_BROWSER = "browser"
        const val TARGET_TYPE_CUSTOM = "custom"

        fun createIntent(
            context: Context,
            targetType: String,
            query: String,
            engineName: String? = null,
            browserPackage: String? = null,
            browserShortcutMode: String? = null,
            customUrlTemplate: String? = null,
            customBrowserPackage: String? = null,
        ): Intent =
            Intent(context, SearchTargetQueryShortcutActivity::class.java).apply {
                action = ACTION_LAUNCH_SEARCH_TARGET_QUERY_SHORTCUT
                putExtra(EXTRA_TARGET_TYPE, targetType)
                putExtra(EXTRA_QUERY, query)
                putExtra(EXTRA_ENGINE_NAME, engineName)
                putExtra(EXTRA_BROWSER_PACKAGE, browserPackage)
                putExtra(EXTRA_BROWSER_SHORTCUT_MODE, browserShortcutMode)
                putExtra(EXTRA_CUSTOM_URL_TEMPLATE, customUrlTemplate)
                putExtra(EXTRA_CUSTOM_BROWSER_PACKAGE, customBrowserPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
