package com.tk.quicksearch.tools.quickAnswer

import com.tk.quicksearch.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** A Wikipedia article summary for a Quick Answer. */
data class WikipediaSummary(
    val extract: String,
    val articleUrl: String?,
)

/**
 * Looks up the article closest to a query and returns its summary, using the free Wikipedia APIs
 * (no API key). Requests identify the app as the Wikimedia User-Agent policy asks.
 */
internal object WikipediaClient {
    private const val ENGLISH = "en"
    private const val TIMEOUT_MS = 10_000
    private val USER_AGENT =
        "QuickSearch/${BuildConfig.VERSION_NAME} (https://github.com/teja2495/quick-search)"

    /** Null when no article matches; fails on network errors. Searches the device language first, then English. */
    suspend fun fetchSummary(
        query: String,
        locale: Locale = Locale.getDefault(),
    ): Result<WikipediaSummary?> =
        runCatching {
            withCancellableHttp {
                val language = wikipediaLanguage(locale)
                fetchFrom(language, query)
                    ?: if (language != ENGLISH) fetchFrom(ENGLISH, query) else null
            }
        }

    private fun fetchFrom(
        language: String,
        query: String,
    ): WikipediaSummary? {
        val host = "https://$language.wikipedia.org"
        val title = findTitle(host, query) ?: return null
        val summary = getJson("$host/api/rest_v1/page/summary/${encodePath(title)}") ?: return null
        // A disambiguation page only lists other articles, so it doesn't answer anything.
        if (summary.optString("type") == "disambiguation") return null
        val extract = summary.optString("extract").trim()
        if (extract.isEmpty()) return null
        val articleUrl =
            summary
                .optJSONObject("content_urls")
                ?.optJSONObject("mobile")
                ?.optString("page")
                ?.takeIf { it.isNotBlank() }
        return WikipediaSummary(extract = extract, articleUrl = articleUrl)
    }

    private fun findTitle(
        host: String,
        query: String,
    ): String? {
        val json =
            getJson("$host/w/rest.php/v1/search/title?limit=1&q=${URLEncoder.encode(query, "UTF-8")}")
                ?: return null
        val pages = json.optJSONArray("pages") ?: return null
        if (pages.length() == 0) return null
        return pages.getJSONObject(0).optString("key").takeIf { it.isNotBlank() }
    }

    /** Wikipedia subdomains mostly match language codes; Norwegian Bokmål is the common exception. */
    private fun wikipediaLanguage(locale: Locale): String =
        when (val language = locale.toLanguageTag().substringBefore('-').lowercase()) {
            "", "und" -> ENGLISH
            "nb" -> "no"
            else -> language
        }

    private fun encodePath(title: String): String =
        URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")

    /** Null for 404 (no such wiki or page); throws on other failures. */
    private fun getJson(url: String): JSONObject? {
        val connection =
            (URL(url).openConnection() as HttpURLConnection).trackCancellation().apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) error("Request failed ($code)")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
