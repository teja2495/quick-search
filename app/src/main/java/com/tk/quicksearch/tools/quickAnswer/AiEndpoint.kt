package com.tk.quicksearch.tools.quickAnswer

import java.net.URI
import java.net.URL

internal fun isSecureAiEndpoint(baseUrl: String): Boolean =
    runCatching {
        val uri = URI(baseUrl.trim())
        uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
    }.getOrDefault(false)

// Check at the transport boundary too. Existing providers and restored backups can bypass setup.
internal fun aiRequestUrl(baseUrl: String, path: String): URL {
    require(isSecureAiEndpoint(baseUrl))
    return URL("${baseUrl.trim().trimEnd('/')}/$path")
}
