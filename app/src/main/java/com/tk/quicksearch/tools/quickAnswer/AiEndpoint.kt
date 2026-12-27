package com.tk.quicksearch.tools.quickAnswer

import androidx.annotation.StringRes
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import java.net.URI
import java.net.URL

/** What to tell the user about the address of a custom provider. Only the Google Play build insists on HTTPS. */
@get:StringRes
internal val aiEndpointHintRes: Int
    get() =
        if (BuildConfig.HTTP_AI_PROVIDERS) {
            R.string.settings_custom_provider_base_url_example
        } else {
            R.string.settings_custom_provider_base_url_hint
        }

/** Whether requests may be sent to [baseUrl]. The Google Play build doesn't allow http://. */
internal fun isAllowedAiEndpoint(
    baseUrl: String,
    allowHttp: Boolean = BuildConfig.HTTP_AI_PROVIDERS,
): Boolean =
    runCatching {
        val uri = URI(baseUrl.trim())
        val isAllowedScheme =
            uri.scheme.equals("https", ignoreCase = true) || (allowHttp && uri.scheme.equals("http", ignoreCase = true))
        isAllowedScheme && !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
    }.getOrDefault(false)

// Check at the transport boundary too. Existing providers and restored backups can bypass setup.
internal fun aiRequestUrl(
    baseUrl: String,
    path: String,
    allowHttp: Boolean = BuildConfig.HTTP_AI_PROVIDERS,
): URL {
    require(isAllowedAiEndpoint(baseUrl, allowHttp))
    return URL("${baseUrl.trim().trimEnd('/')}/$path")
}
