package com.tk.quicksearch.tools.quickAnswer

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class PerplexityClientTest {
    private val request =
        LlmRequest(
            query = "Capital of France?",
            personalContext = "Lives in Ghent",
            modelId = "perplexity/hydra-1-flash",
            useGroundingWithGoogleSearch = false,
            useSystemInstruction = true,
            systemInstruction = "Be brief.",
        )
    private val grounded = request.copy(useGroundingWithGoogleSearch = true)

    private fun body(request: LlmRequest) = JSONObject(PerplexityClient.buildRequestBody(request))

    private fun response(vararg messages: String): String {
        val output = JSONArray().put(JSONObject().put("type", "search_results").put("results", JSONArray()))
        messages.forEach {
            val content = JSONArray().put(JSONObject().put("type", "output_text").put("text", it))
            output.put(JSONObject().put("type", "message").put("content", content))
        }
        return JSONObject().put("status", "completed").put("output", output).toString()
    }

    @Test
    fun plainRequestSendsStringInputWithoutOptionalFeatures() {
        val body = body(request)
        assertEquals("perplexity/hydra-1-flash", body.getString("model"))
        assertEquals("Capital of France?", body.getString("input"))
        assertEquals("Be brief.\n\nUser personal context:\nLives in Ghent", body.getString("instructions"))
        assertFalse(body.getBoolean("store"))
        assertFalse(body.has("tools"))
        assertFalse(body.has("max_steps"))
        assertFalse(body.has("reasoning"))
    }

    @Test
    fun webSearchAllowsEnoughStepsToSearchAndAnswer() {
        val body = body(grounded)
        assertEquals("web_search", body.getJSONArray("tools").getJSONObject(0).getString("type"))
        assertEquals(3, body.getInt("max_steps"))
    }

    @Test
    fun fastModeUsesFastSearch() {
        fun searchTool(request: LlmRequest) = body(request).getJSONArray("tools").getJSONObject(0)
        assertEquals("fast", searchTool(grounded.copy(fastModeEnabled = true)).getString("search_type"))
        assertFalse(searchTool(grounded).has("search_type"))
        assertFalse(body(request.copy(fastModeEnabled = true)).has("tools"))
    }

    @Test
    fun thinkingIsSentOnlyToModelsThatReason() {
        assertEquals("high", body(request.copy(thinkingEnabled = true)).getJSONObject("reasoning").getString("effort"))
        assertFalse(body(request.copy(thinkingEnabled = true, modelId = "perplexity/sonar")).has("reasoning"))
    }

    @Test
    fun historyIsReplayedAsTypedMessages() {
        val input = body(request.copy(history = listOf(AiConversationTurn("Hi", "Hello")))).getJSONArray("input")
        val items = (0 until input.length()).map { input.getJSONObject(it) }
        assertEquals(listOf("user", "assistant", "user"), items.map { it.getString("role") })
        assertEquals(setOf("message"), items.map { it.getString("type") }.toSet())
        assertEquals("Capital of France?", items.last().getString("content"))
    }

    @Test
    fun answerIsTheLastMessageWithoutSourceMarkers() {
        val raw = response("Let me search.", "Paris [web:1][page:2] is the capital.[1]")
        assertEquals("Paris is the capital.", PerplexityClient.extractAnswer(raw, grounded))
    }

    @Test
    fun jsonAnswersKeepNumericArrays() {
        val raw = response("""{"days": [1], "note": "ok[web:3]"}""")
        assertEquals(
            """{"days": [1], "note": "ok"}""",
            PerplexityClient.extractAnswer(raw, grounded.copy(responseMimeType = "application/json")),
        )
    }

    @Test
    fun failedRunHasNoAnswerAndReportsItsError() {
        val raw = """{"status":"failed","output":[],"error":{"message":"Model overloaded"}}"""
        assertNull(PerplexityClient.extractAnswer(raw, request))
        assertEquals("Model overloaded", PerplexityClient.parseError(raw))
    }

    @Test
    fun retriesHonorRetryAfterAndSkipClientErrors() {
        assertEquals(1000L, PerplexityClient.retryDelayMs(PerplexityClient.ResponseException(429, "", 1)))
        assertEquals(750L, PerplexityClient.retryDelayMs(PerplexityClient.ResponseException(500, "")))
        assertEquals(750L, PerplexityClient.retryDelayMs(IOException()))
        assertNull(PerplexityClient.retryDelayMs(PerplexityClient.ResponseException(429, "", 60)))
        assertNull(PerplexityClient.retryDelayMs(PerplexityClient.ResponseException(401, "")))
        assertNull(PerplexityClient.retryDelayMs(null))
    }

    @Test
    fun modelListIsNamedFromIds() {
        val models =
            PerplexityClient.parseModels(
                """{"data":[{"id":"openai/gpt-6.2-sol"},{"id":"anthropic/claude-opus-5-6"},{"id":"perplexity/sonar"}]}""",
            )
        assertEquals(listOf("Claude Opus 5.6", "GPT 6.2 Sol", "Sonar"), models.map { it.displayName })
    }

    @Test
    fun pickerFeaturesPerplexityModelsAndLatestOfOtherVendors() {
        val catalog =
            listOf(
                "perplexity/sonar",
                "perplexity/glm-5.3",
                "openai/gpt-6.1-sol",
                "openai/gpt-6.2-sol",
                "anthropic/claude-opus-5-5",
                "anthropic/claude-opus-5-6",
                "xai/grok-4.6",
                "xai/grok-4.7",
            ).map(PerplexityModelCatalog::textModel)
        assertEquals(
            listOf(
                "perplexity/sonar",
                "perplexity/glm-5.3",
                "openai/gpt-6.2-sol",
                "anthropic/claude-opus-5-6",
                "xai/grok-4.7",
            ),
            PerplexityModelCatalog.pickerModels(catalog).map { it.id },
        )
    }
}
