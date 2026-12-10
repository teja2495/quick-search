package com.tk.quicksearch.tools.aiSearch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterModelCatalogTest {
    private val catalog =
        listOf(
            OpenRouterModelCatalog.textModel("anthropic/claude-sonnet-5", "Anthropic: Claude Sonnet 5"),
            OpenRouterModelCatalog.textModel("google/gemma-5-27b:free", "Google: Gemma 5 27B (free)"),
            OpenRouterModelCatalog.textModel(OpenRouterModelCatalog.FREE_ROUTER_MODEL_ID, "Free Models Router"),
            OpenRouterModelCatalog.textModel("qwen/qwen3.8-27b:free", "Qwen: Qwen3.8 27B (free)"),
        )

    @Test
    fun defaultIsTheFirstFreeModel() {
        assertEquals(
            "google/gemma-5-27b:free",
            LlmDefaultModels.pick(AiSearchLlmProviderId.OPENROUTER, catalog),
        )
    }

    @Test
    fun defaultFallsBackToFirstModelWithoutFreeModels() {
        assertEquals(
            "anthropic/claude-sonnet-5",
            LlmDefaultModels.pick(AiSearchLlmProviderId.OPENROUTER, catalog.take(1)),
        )
    }

    @Test
    fun pickerFeaturesFreeModelsAndTheFreeRouter() {
        assertEquals(
            listOf("google/gemma-5-27b:free", OpenRouterModelCatalog.FREE_ROUTER_MODEL_ID, "qwen/qwen3.8-27b:free"),
            OpenRouterModelCatalog.pickerModels(catalog).map { it.id },
        )
    }

    @Test
    fun everyModelCanUseTheWebPlugin() {
        assertTrue(providerSupportsNativeSearch(AiSearchLlmProviderId.OPENROUTER))
        assertTrue(catalog.all { it.supportsGrounding })
    }

    @Test
    fun thinkingControlFollowsTheLoadedCatalog() {
        OpenRouterModelCatalog.recordReasoningSupport(setOf("anthropic/claude-sonnet-5"))
        assertTrue(supportsThinkingControl(AiSearchLlmProviderId.OPENROUTER, "anthropic/claude-sonnet-5"))
        assertFalse(supportsThinkingControl(AiSearchLlmProviderId.OPENROUTER, "google/gemma-5-27b:free"))
        OpenRouterModelCatalog.recordReasoningSupport(emptySet())
    }
}
