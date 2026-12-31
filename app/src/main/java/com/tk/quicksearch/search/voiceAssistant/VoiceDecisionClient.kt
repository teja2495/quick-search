package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.OpenCodeClient
import com.tk.quicksearch.tools.quickAnswer.OpenCodeModelCatalog
import com.tk.quicksearch.tools.quickAnswer.OpenCodeTier
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** One thing the assistant can do, as described to an AI model. */
internal data class VoiceAiOption(val id: String, val description: String)

/** Asks a decision model to pick one option. The providers share the idea but not the request format. */
internal object VoiceDecisionClient {
    private const val QUESTION = "action"
    private const val INSTRUCTIONS =
        "The input is a request spoken to a phone's search assistant. Pick the option that would answer it best."
    private const val TIMEOUT_MS = 6000

    /** The id of the picked option, or null when the model refused or picked something unknown. */
    suspend fun choose(
        selection: LlmModelSelection,
        apiKey: String,
        transcript: String,
        options: List<VoiceAiOption>,
    ): Result<String?> =
        withCancellableHttp {
            runCatching {
                val body = requestBody(selection, transcript, options).toString().toByteArray()
                val connection =
                    (URL(endpoint(selection)).openConnection() as HttpURLConnection).trackCancellation().apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = TIMEOUT_MS
                        readTimeout = TIMEOUT_MS
                        setRequestProperty("Content-Type", "application/json")
                        if (selection.providerId == QuickAnswerLlmProviderId.GEMINI) {
                            setRequestProperty("x-goog-api-key", apiKey)
                        } else {
                            setRequestProperty("Authorization", "Bearer $apiKey")
                        }
                        if (selection.providerId == QuickAnswerLlmProviderId.OPENCODE) {
                            setRequestProperty("User-Agent", OpenCodeClient.USER_AGENT)
                            setRequestProperty("x-opencode-client", OpenCodeClient.CLIENT_NAME)
                        }
                    }
                try {
                    connection.outputStream.use { it.write(body) }
                    val code = connection.responseCode
                    if (code !in 200..299) throw IOException("Decision request failed ($code)")
                    parseChoice(connection.inputStream.bufferedReader().use { it.readText() })
                        ?.takeIf { choice -> options.any { it.id == choice } }
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun endpoint(selection: LlmModelSelection): String =
        when (selection.providerId) {
            QuickAnswerLlmProviderId.OPENROUTER -> "https://openrouter.ai/api/v1/decisions"
            QuickAnswerLlmProviderId.PERPLEXITY -> "https://api.perplexity.ai/v1/decisions"
            QuickAnswerLlmProviderId.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/decisions"
            QuickAnswerLlmProviderId.OPENAI -> "https://api.openai.com/v1/decisions"
            QuickAnswerLlmProviderId.OPENCODE ->
                when (OpenCodeModelCatalog.parseModelRef(selection.modelId).first) {
                    OpenCodeTier.GO -> "https://opencode.ai/inference/go/systemone/v1/systemone"
                    else -> "https://opencode.ai/inference/systemone/v1/systemone"
                }
            else -> throw IOException("${selection.providerId} has no Decisions API")
        }

    internal fun requestBody(
        selection: LlmModelSelection,
        transcript: String,
        options: List<VoiceAiOption>,
    ): JSONObject {
        val modelId =
            when (selection.providerId) {
                QuickAnswerLlmProviderId.OPENCODE -> OpenCodeModelCatalog.parseModelRef(selection.modelId).second
                QuickAnswerLlmProviderId.GEMINI -> selection.modelId.removePrefix("models/")
                else -> selection.modelId
            }
        val body = JSONObject().put("model", modelId)
        if (selection.providerId == QuickAnswerLlmProviderId.OPENAI) {
            val choices = JSONArray()
            options.forEach { choices.put(JSONObject().put("value", it.id).put("description", it.description)) }
            val question =
                JSONObject()
                    .put("type", "choice")
                    .put("name", QUESTION)
                    .put("instructions", INSTRUCTIONS)
                    .put("choices", choices)
            return body.put("input", transcript).put("questions", JSONArray().put(question))
        }
        val criteria = JSONObject()
        options.forEach { criteria.put(it.id, it.description) }
        val question =
            JSONObject().put("type", "choice").put("instructions", INSTRUCTIONS).put("criteria", criteria)
        val inputField = if (selection.providerId == QuickAnswerLlmProviderId.GEMINI) "input" else "state"
        return body.put(inputField, transcript).put("questions", JSONObject().put(QUESTION, question))
    }

    /** Reads the answer from a list (OpenAI) or a map (everyone else). */
    internal fun parseChoice(raw: String): String? {
        val root = JSONObject(raw)
        val answer = root.optJSONArray("answers")?.optJSONObject(0) ?: root.optJSONObject("answers")?.optJSONObject(QUESTION)
        return answer?.takeIf { it.optString("type") == "choice" }?.optString("choice")?.takeIf(String::isNotBlank)
    }
}
