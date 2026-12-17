package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import android.util.Log
import com.tk.quicksearch.BuildConfig
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Client for OpenRouter's OpenAI-compatible Chat Completions API (openrouter.ai/docs/api/reference).
 * Web search uses OpenRouter's `web` plugin; reasoning uses its unified `reasoning` parameter.
 */
class OpenRouterClient(
    private val apiKey: String,
) {
    companion object {
        private const val LOG_TAG = "AI_REQUEST"
        private const val BASE_URL = "https://openrouter.ai/api/v1"

        // Filtered by the account's provider preferences and privacy settings; unlike /models it
        // requires a valid key, so loading the catalog also verifies the key.
        private const val MODELS_ENDPOINT = "$BASE_URL/models/user"
        private const val CHAT_ENDPOINT = "$BASE_URL/chat/completions"

        // Optional app attribution headers (openrouter.ai/docs/app-attribution).
        private const val APP_URL = "https://github.com/teja2495/quick-search"
        private const val APP_TITLE = "Quick Search"
        private const val SYSTEM_PROMPT =
            "Return only the direct answer as a single short sentence. " +
                "Provide additional context ONLY when its needed. " +
                "Use plain text with no markdown, bullets, emphasis, or special characters like *, _, `, or ~. " +
                "Whenever a phone number is included, format it in E.164 with country code so it can be dialed directly."
        private const val MAX_ATTEMPTS = 2
        private const val INITIAL_RETRY_DELAY_MS = 750L

        suspend fun fetchAvailableTextModels(
            apiKey: String,
            context: Context,
        ): Result<List<LlmTextModel>> =
            withCancellableHttp {
                runCatching {
                    val connection =
                        (URL(MODELS_ENDPOINT).openConnection() as HttpURLConnection).trackCancellation().apply {
                            requestMethod = "GET"
                            setRequestProperty("Authorization", "Bearer $apiKey")
                            applyAttributionHeaders()
                            connectTimeout = 15000
                            readTimeout = 20000
                        }
                    try {
                        val responseCode = connection.responseCode
                        val raw = readResponseBody(connection, responseCode)
                        if (responseCode !in 200..299) {
                            throw IOException(parseError(raw) ?: "Failed to load OpenRouter models")
                        }
                        parseModels(raw)
                    } finally {
                        connection.disconnect()
                    }
                }
            }

        private fun parseModels(raw: String): List<LlmTextModel> {
            val data = JSONObject(raw).optJSONArray("data") ?: JSONArray()
            val models = mutableListOf<LlmTextModel>()
            val toggleableReasoning = mutableSetOf<String>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.optString("id").trim().takeIf { it.isNotEmpty() } ?: continue
                val outputs = item.optJSONObject("architecture")?.optJSONArray("output_modalities")
                if (outputs != null && !outputs.contains("text")) continue
                val name = item.optString("name").trim().ifEmpty { id }
                models.add(OpenRouterModelCatalog.textModel(id, name))
                if (supportsReasoningToggle(item)) toggleableReasoning.add(id)
            }
            OpenRouterModelCatalog.recordReasoningSupport(toggleableReasoning)
            return models.distinctBy { it.id }.sortedBy { it.displayName.lowercase() }
        }

        /** A model whose reasoning is configurable and can be turned off (not mandatory). */
        private fun supportsReasoningToggle(item: JSONObject): Boolean {
            val reasoning = item.optJSONObject("reasoning")
            if (reasoning != null) return !reasoning.optBoolean("mandatory", false)
            return item.optJSONArray("supported_parameters")?.contains("reasoning") == true
        }

        private fun JSONArray.contains(value: String): Boolean =
            (0 until length()).any { optString(it).equals(value, ignoreCase = true) }

        private fun HttpURLConnection.applyAttributionHeaders() {
            setRequestProperty("HTTP-Referer", APP_URL)
            setRequestProperty("X-OpenRouter-Title", APP_TITLE)
        }

        private fun readResponseBody(connection: HttpURLConnection, responseCode: Int): String {
            val stream =
                if (responseCode in 200..299) connection.inputStream else connection.errorStream
                    ?: return ""
            return BufferedReader(InputStreamReader(stream)).use { it.readText() }
        }

        private fun parseError(raw: String): String? {
            if (raw.isBlank()) return null
            return runCatching {
                val error = JSONObject(raw).optJSONObject("error") ?: return null
                error.optString("message").takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }

    suspend fun fetchAnswer(
        query: String,
        personalContext: String?,
        modelId: String,
        useWebSearch: Boolean,
        thinkingEnabled: Boolean,
        useSystemInstruction: Boolean,
        systemInstruction: String?,
        history: List<AiConversationTurn>,
        advancedPayloadJson: String?,
    ): Result<String> =
        withCancellableHttp {
            val payload =
                buildRequestBody(
                    query = query,
                    personalContext = personalContext,
                    modelId = modelId,
                    useWebSearch = useWebSearch,
                    thinkingEnabled = thinkingEnabled,
                    useSystemInstruction = useSystemInstruction,
                    systemInstruction = systemInstruction,
                    history = history,
                    advancedPayloadJson = advancedPayloadJson,
                )
            var attempt = 1
            var delayMs = INITIAL_RETRY_DELAY_MS
            var lastError: Throwable? = null
            while (attempt <= MAX_ATTEMPTS) {
                val result = executeRequest(payload, modelId)
                if (result.isSuccess) return@withCancellableHttp result

                lastError = result.exceptionOrNull()
                if (attempt == MAX_ATTEMPTS || !shouldRetry(lastError)) break
                delay(delayMs)
                delayMs *= 2
                attempt++
            }
            Result.failure(lastError ?: IllegalStateException("Unknown error"))
        }

    private fun executeRequest(
        payload: String,
        modelId: String,
    ): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            connection =
                (URL(CHAT_ENDPOINT).openConnection() as HttpURLConnection).trackCancellation().apply {
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $apiKey")
                    setRequestProperty("Content-Type", "application/json")
                    applyAttributionHeaders()
                    doOutput = true
                    connectTimeout = 15000
                    // Web search and reasoning can take noticeably longer than a plain completion.
                    readTimeout = 60000
                }

            if (BuildConfig.DEBUG) {
                Log.d(LOG_TAG, "OpenRouter request: model=$modelId")
                Log.d(LOG_TAG, "OpenRouter request payload: ${redactApiKeyForLogging(payload, apiKey)}")
            }

            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val responseCode = connection.responseCode
            val raw = readResponseBody(connection, responseCode)

            if (BuildConfig.DEBUG) {
                Log.d(LOG_TAG, "OpenRouter response: code=$responseCode, length=${raw.length}")
            }

            if (responseCode in 200..299) {
                val answer =
                    extractAnswer(raw)
                        ?: return Result.failure(
                            IllegalStateException(extractChoiceError(raw) ?: "Empty response from OpenRouter"),
                        )
                Result.success(answer)
            } else {
                Result.failure(ResponseException(responseCode, parseError(raw) ?: "Request failed ($responseCode)"))
            }
        } catch (e: Exception) {
            Log.e(LOG_TAG, "OpenRouter request failed", e)
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildRequestBody(
        query: String,
        personalContext: String?,
        modelId: String,
        useWebSearch: Boolean,
        thinkingEnabled: Boolean,
        useSystemInstruction: Boolean,
        systemInstruction: String?,
        history: List<AiConversationTurn>,
        advancedPayloadJson: String?,
    ): String {
        val messages = JSONArray()
        if (useSystemInstruction) {
            val systemContent =
                buildString {
                    append(systemInstruction?.trim()?.takeIf { it.isNotBlank() } ?: SYSTEM_PROMPT)
                    if (!personalContext.isNullOrBlank()) {
                        append("\n\nUser personal context:\n${personalContext.trim()}")
                    }
                }
            messages.put(JSONObject().put("role", "system").put("content", systemContent))
        }
        messages.putChatHistory(history)
        messages.put(JSONObject().put("role", "user").put("content", query))

        val model = modelId.trim().ifBlank { OpenRouterQuickAnswerLlmProvider.defaultModelId }
        val root =
            JSONObject()
                .put("model", model)
                .put("messages", messages)
        if (useWebSearch) {
            root.put("plugins", JSONArray().put(JSONObject().put("id", "web")))
        }
        if (OpenRouterModelCatalog.supportsReasoningToggle(model)) {
            val reasoning = JSONObject().put("enabled", thinkingEnabled)
            if (thinkingEnabled) reasoning.put("exclude", true)
            root.put("reasoning", reasoning)
        }
        mergeAdvancedPayload(root, advancedPayloadJson)
        return root.toString()
    }

    private fun mergeAdvancedPayload(
        root: JSONObject,
        advancedPayloadJson: String?,
    ) {
        val trimmed = advancedPayloadJson?.trim().takeUnless { it.isNullOrBlank() } ?: return
        val advancedPayload = JSONObject(trimmed)
        val protectedKeys = setOf("model", "messages")
        advancedPayload.keys().forEach { key ->
            if (key in protectedKeys) return@forEach
            root.put(key, advancedPayload.get(key))
        }
    }

    private fun extractAnswer(raw: String): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val choices = JSONObject(raw).optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val message = choices.getJSONObject(0).optJSONObject("message") ?: return null
            val text = message.optString("content").takeIf { it.isNotBlank() && it != "null" } ?: return null
            LlmResponseText.stripThinkingMarkers(text).trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /** OpenRouter reports mid-generation upstream failures inside a 200 response's choice. */
    private fun extractChoiceError(raw: String): String? =
        runCatching {
            JSONObject(raw)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("error")
                ?.optString("message")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun shouldRetry(error: Throwable?): Boolean =
        when (error) {
            is ResponseException -> error.code == 429 || error.code >= 500
            is IOException -> true
            else -> false
        }

    private data class ResponseException(val code: Int, override val message: String) : Exception(message)
}
