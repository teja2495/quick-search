package com.tk.quicksearch.tools.quickAnswer

import android.util.Log
import com.tk.quicksearch.BuildConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Lightweight client for the Tavily Search API. */
class TavilyClient(
    private val apiKey: String,
) {
    companion object {
        private const val LOG_TAG = "AI_REQUEST"
        private const val SEARCH_ENDPOINT = "https://api.tavily.com/search"
    }

    suspend fun search(query: String): Result<List<WebSearchResult>> =
        withCancellableHttp {
            runCatching {
                val body =
                    JSONObject()
                        .put("query", query.trim().take(WebSearchLimits.MAX_QUERY_LENGTH))
                        .put("search_depth", "basic")
                        .put("max_results", WebSearchLimits.MAX_RESULTS)
                        .put("include_answer", false)
                        .toString()
                if (BuildConfig.DEBUG) {
                    Log.d(LOG_TAG, "Tavily search request")
                }
                val connection =
                    (URL(SEARCH_ENDPOINT).openConnection() as HttpURLConnection).trackCancellation().apply {
                        requestMethod = "POST"
                        doOutput = true
                        setRequestProperty("Authorization", "Bearer $apiKey")
                        setRequestProperty("Content-Type", "application/json")
                        connectTimeout = 15000
                        readTimeout = 20000
                    }
                try {
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val responseCode = connection.responseCode
                    val raw = readResponseBody(connection, responseCode)
                    if (responseCode !in 200..299) {
                        throw IOException(parseError(raw) ?: "Tavily request failed ($responseCode)")
                    }
                    parseResults(raw)
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun parseResults(raw: String): List<WebSearchResult> {
        val results = JSONObject(raw).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            val content = item.optString("content").trim()
            if (content.isBlank()) return@mapNotNull null
            WebSearchResult(
                title = item.optString("title").trim(),
                url = item.optString("url").trim(),
                content = content.take(WebSearchLimits.MAX_CONTENT_LENGTH),
            )
        }
    }

    private fun readResponseBody(
        connection: HttpURLConnection,
        responseCode: Int,
    ): String {
        val stream =
            if (responseCode in 200..299) connection.inputStream else connection.errorStream
                ?: return ""
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    private fun parseError(raw: String): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val detail = JSONObject(raw).opt("detail")
            val message = if (detail is JSONObject) detail.optString("error") else detail as? String
            message?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
