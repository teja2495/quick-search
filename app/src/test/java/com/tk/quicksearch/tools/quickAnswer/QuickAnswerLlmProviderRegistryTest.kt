package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAnswerLlmProviderRegistryTest {
    @Test
    fun eachBuiltInIdHasAnAdapterAndRoundTripsThroughStorage() {
        for (definition in QuickAnswerLlmProviderRegistry.definitions) {
            val id = definition.id
            assertEquals(id, QuickAnswerLlmProviderId.fromStorageValue(id.storageValue))
            val adapter = QuickAnswerLlmProviderRegistry.builtIn(id)
            assertEquals(id, adapter.id)
            assertTrue(adapter.defaultModelId.isNotBlank())
            assertTrue(adapter.fallbackTextModels.isNotEmpty())
        }
    }

    @Test
    fun existingProvidersRetainTheirIdsAndPreferenceNames() {
        val legacy = listOf(
            QuickAnswerLlmProviderId.GEMINI to "gemini",
            QuickAnswerLlmProviderId.PERPLEXITY to "perplexity",
            QuickAnswerLlmProviderId.OPENAI to "openai",
            QuickAnswerLlmProviderId.ANTHROPIC to "anthropic",
            QuickAnswerLlmProviderId.GROQ to "groq",
            QuickAnswerLlmProviderId.META to "meta",
            QuickAnswerLlmProviderId.OPENCODE to "opencode",
            QuickAnswerLlmProviderId.OPENROUTER to "openrouter",
        )
        for ((id, storedId) in legacy) {
            val definition = requireNotNull(QuickAnswerLlmProviderRegistry.definition(id))
            assertEquals(storedId, id.storageValue)
            assertEquals("${storedId}_api_key", definition.apiKeyPreference)
            assertEquals("${storedId}_personal_context", definition.personalContextPreference)
            assertEquals("${storedId}_model", definition.modelPreference)
            assertEquals("${storedId}_grounding_enabled", definition.groundingPreference)
            assertEquals("${storedId}_thinking_enabled", definition.thinkingPreference)
        }
    }

    @Test
    fun keyDetectionChecksSpecificSignaturesBeforeOpenAi() {
        assertEquals(QuickAnswerLlmProviderId.ANTHROPIC, QuickAnswerLlmProviderId.detectFromApiKey(" sk-ant-test "))
        assertEquals(QuickAnswerLlmProviderId.OPENCODE, QuickAnswerLlmProviderId.detectFromApiKey("sk-" + "a".repeat(64)))
        assertEquals(
            QuickAnswerLlmProviderId.OPENROUTER,
            QuickAnswerLlmProviderId.detectFromApiKey("sk-or-v1-" + "a".repeat(64)),
        )
        assertEquals(QuickAnswerLlmProviderId.OPENAI, QuickAnswerLlmProviderId.detectFromApiKey("sk-test"))
        assertEquals(QuickAnswerLlmProviderId.GROQ, QuickAnswerLlmProviderId.detectFromApiKey("gsk_test"))
        assertEquals(QuickAnswerLlmProviderId.META, QuickAnswerLlmProviderId.detectFromApiKey("LLM|test"))
        assertEquals(QuickAnswerLlmProviderId.PERPLEXITY, QuickAnswerLlmProviderId.detectFromApiKey("pplx-test"))
        assertEquals(QuickAnswerLlmProviderId.GEMINI, QuickAnswerLlmProviderId.detectFromApiKey("unknown-prefix"))
    }

    @Test
    fun perplexityIsListedDirectlyBelowGemini() {
        assertEquals(
            listOf(QuickAnswerLlmProviderId.GEMINI, QuickAnswerLlmProviderId.PERPLEXITY),
            QuickAnswerLlmProviderRegistry.ids.take(2),
        )
    }

    @Test
    fun nativeSearchAndThinkingReflectProviderAndModelCapabilities() {
        assertTrue(providerSupportsNativeSearch(QuickAnswerLlmProviderId.OPENAI))
        assertFalse(providerSupportsNativeSearch(QuickAnswerLlmProviderId.OPENCODE))
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.GROQ, "openai/gpt-oss-120b"))
        assertFalse(supportsThinkingControl(QuickAnswerLlmProviderId.GROQ, "llama-3.3-70b"))
        assertFalse(supportsThinkingControl(QuickAnswerLlmProviderId.OPENAI, "gpt-6-luna"))
        assertFalse(modelSupportsGrounding("gemma-4", emptyList(), QuickAnswerLlmProviderId.GEMINI))
    }
}
