package com.tk.quicksearch.tools.quickAnswer

import android.util.Log
import com.tk.quicksearch.BuildConfig
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight client for Perplexity's Agent API, which answers with Perplexity's own and other
 * vendors' models and can search the web while answering.
 */
class PerplexityClient(
    private val apiKey: String,
) {
    companion object {
        private const val LOG_TAG = "AI_REQUEST"
        private const val BASE_URL = "https://api.perplexity.ai/v1"
        private const val MODELS_ENDPOINT = "$BASE_URL/models"
        private const val AGENT_ENDPOINT = "$BASE_URL/agent"
        private const val SYSTEM_PROMPT =
            "Return only the direct answer as a single short sentence. " +
                "Provide additional context ONLY when its needed. " +
                "Use plain text with no markdown, bullets, emphasis, or special characters like *, _, `, or ~. " +
                "Whenever a phone number is included, format it in E.164 with country code so it can be dialed directly."
        private const val MAX_ATTEMPTS = 2
        private const val RETRY_DELAY_MS = 750L

        /** Longest `Retry-After` worth waiting for; past this the error is shown instead. */
        private const val MAX_RETRY_AFTER_MS = 5_000L

        /** Requests that name a model default to a single step, too few to search and then answer. */
        private const val WEB_SEARCH_MAX_STEPS = 3

        /** Source markers the Agent API writes into grounded answers, such as `[web:1][page:2]`. */
        private val sourceMarkerRegex = Regex("[ \\t]*\\[[a-z_]+:\\d+(?:,\\s*[a-z_]+:\\d+)*\\]")
        private val numericMarkerRegex = Regex("[ \\t]*\\[\\d+(?:,\\s*\\d+)*\\]")

        suspend fun fetchAvailableTextModels(apiKey: String): Result<List<LlmTextModel>> =
            withCancellableHttp {
                runCatching {
                    val connection =
                        (URL(MODELS_ENDPOINT).openConnection() as HttpURLConnection).trackCancellation().apply {
                            requestMethod = "GET"
                            setRequestProperty("Authorization", "Bearer $apiKey")
                            connectTimeout = 15000
                            readTimeout = 20000
                        }
                    try {
                        val responseCode = connection.responseCode
                        val raw = readResponseBody(connection, responseCode)
                        if (responseCode !in 200..299) {
                            throw IOException(parseError(raw) ?: "Failed to load Perplexity models")
                        }
                        parseModels(raw)
                    } finally {
                        connection.disconnect()
                    }
                }
            }

        internal fun parseModels(raw: String): List<LlmTextModel> {
            val data = JSONObject(raw).optJSONArray("data") ?: JSONArray()
            return (0 until data.length())
                .mapNotNull { data.optJSONObject(it)?.optString("id")?.trim()?.takeIf(String::isNotEmpty) }
                .distinct()
                .map(PerplexityModelCatalog::textModel)
                .sortedBy { it.displayName.lowercase() }
        }

        internal fun buildRequestBody(request: LlmRequest): String =
            JSONObject().apply {
                put("model", request.modelId.trim().ifBlank { PerplexityQuickAnswerLlmProvider.defaultModelId })
                put("input", buildInput(request))
                put("store", false)
                request.sessionId?.let { put("prompt_cache_key", it) }
                if (request.useSystemInstruction) {
                    val instructions =
                        buildString {
                            append(request.systemInstruction?.trim()?.takeIf { it.isNotBlank() } ?: SYSTEM_PROMPT)
                            if (!request.personalContext.isNullOrBlank()) {
                                append("\n\nUser personal context:\n${request.personalContext.trim()}")
                            }
                        }
                    put("instructions", instructions)
                }
                if (request.useGroundingWithGoogleSearch) {
                    val webSearch = JSONObject().put("type", "web_search")
                    if (request.fastModeEnabled) webSearch.put("search_type", "fast")
                    put("tools", JSONArray().put(webSearch))
                    put("max_steps", WEB_SEARCH_MAX_STEPS)
                }
                if (request.thinkingEnabled && PerplexityModelCatalog.supportsThinking(request.modelId)) {
                    put("reasoning", JSONObject().put("effort", "high"))
                }
                // JSON answers rely on the prompt: the API only accepts a full JSON Schema.
            }.toString()

        private fun buildInput(request: LlmRequest): Any {
            if (request.history.isEmpty()) return request.query
            val messages =
                JSONArray()
                    .putChatHistory(request.history)
                    .put(JSONObject().put("role", "user").put("content", request.query))
            // Unlike other Responses-style APIs, every input item must name its type.
            for (index in 0 until messages.length()) messages.getJSONObject(index).put("type", "message")
            return messages
        }

        /** Text of the last message; earlier ones only narrate the steps before the answer. */
        internal fun extractAnswer(
            raw: String,
            request: LlmRequest,
        ): String? =
            runCatching {
                val output = JSONObject(raw).optJSONArray("output") ?: return null
                val text =
                    (output.length() - 1 downTo 0).firstNotNullOfOrNull { index ->
                        output
                            .optJSONObject(index)
                            ?.takeIf { it.optString("type") == "message" }
                            ?.optJSONArray("content")
                            ?.let(::outputText)
                    } ?: return null
                cleanAnswer(text, request).takeIf { it.isNotBlank() }
            }.getOrNull()

        private fun outputText(content: JSONArray): String? =
            (0 until content.length())
                .mapNotNull { content.optJSONObject(it) }
                .filter { it.optString("type") == "output_text" }
                .map { it.optString("text") }
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
                .takeIf { it.isNotEmpty() }

        private fun cleanAnswer(
            text: String,
            request: LlmRequest,
        ): String {
            var answer = text
            if (request.useGroundingWithGoogleSearch) {
                answer = answer.replace(sourceMarkerRegex, "")
                // In JSON, [1] is a real array rather than a source marker.
                if (!request.responseMimeType.equals("application/json", ignoreCase = true)) {
                    answer = answer.replace(numericMarkerRegex, "")
                }
            }
            return answer
                .replace("*", "")
                .replace(Regex("degrees?\\s+Fahrenheit", RegexOption.IGNORE_CASE), "°F")
                .replace(Regex("degrees?\\s+Celsius", RegexOption.IGNORE_CASE), "°C")
                .replace(Regex("degrees?\\s+F(?=\\b)", RegexOption.IGNORE_CASE), "°F")
                .replace(Regex("degrees?\\s+C(?=\\b)", RegexOption.IGNORE_CASE), "°C")
                .trim()
        }

        /** Delay before retrying [error], or null when it should be reported right away. */
        internal fun retryDelayMs(error: Throwable?): Long? =
            when (error) {
                is ResponseException ->
                    when {
                        error.code != 429 && error.code < 500 -> null
                        error.retryAfterSeconds == null -> RETRY_DELAY_MS
                        else -> (error.retryAfterSeconds * 1000).takeIf { it in 0..MAX_RETRY_AFTER_MS }
                    }
                is IOException -> RETRY_DELAY_MS
                else -> null
            }

        private fun readResponseBody(
            connection: HttpURLConnection,
            responseCode: Int,
        ): String {
            val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            return stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        }

        /** Also covers runs that fail after the 200 status, which carry the same `error` object. */
        internal fun parseError(raw: String): String? =
            runCatching {
                JSONObject(raw).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            }.getOrNull()
    }

    suspend fun fetchAnswer(request: LlmRequest): Result<String> =
        withCancellableHttp {
            var result = executeRequest(request)
            repeat(MAX_ATTEMPTS - 1) {
                val retryDelay = retryDelayMs(result.exceptionOrNull()) ?: return@withCancellableHttp result
                delay(retryDelay)
                result = executeRequest(request)
            }
            result
        }

    private fun executeRequest(request: LlmRequest): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            connection =
                (URL(AGENT_ENDPOINT).openConnection() as HttpURLConnection).trackCancellation().apply {
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 15000
                    // Web search and reasoning can take noticeably longer than a plain completion.
                    readTimeout = 60000
                }
            val payload = buildRequestBody(request)
            if (BuildConfig.DEBUG) {
                Log.d(LOG_TAG, "Perplexity request payload: ${redactApiKeyForLogging(payload, apiKey)}")
            }
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val responseCode = connection.responseCode
            val raw = readResponseBody(connection, responseCode)
            if (BuildConfig.DEBUG) {
                Log.d(LOG_TAG, "Perplexity response: code=$responseCode, length=${raw.length}")
            }
            if (responseCode in 200..299) {
                extractAnswer(raw, request)?.let { Result.success(it) }
                    ?: Result.failure(IllegalStateException(parseError(raw) ?: "Empty response from Perplexity"))
            } else {
                Result.failure(
                    ResponseException(
                        code = responseCode,
                        message = parseError(raw) ?: "Request failed ($responseCode)",
                        retryAfterSeconds = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull(),
                    ),
                )
            }
        } catch (error: Exception) {
            Log.e(LOG_TAG, "Perplexity request failed", error)
            Result.failure(error)
        } finally {
            connection?.disconnect()
        }
    }

    internal data class ResponseException(
        val code: Int,
        override val message: String,
        val retryAfterSeconds: Long? = null,
    ) : Exception(message)
}
