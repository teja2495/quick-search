package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DecisionModelCatalogTest {
    private val perplexity = QuickAnswerLlmProviderId.PERPLEXITY
    private val gemini = QuickAnswerLlmProviderId.GEMINI
    private val openAi = QuickAnswerLlmProviderId.OPENAI
    private val openRouter = QuickAnswerLlmProviderId.OPENROUTER
    private val openCode = QuickAnswerLlmProviderId.OPENCODE

    private fun models(vararg ids: String) = ids.map { LlmTextModel(it, it) }

    private val catalogs =
        mapOf(
            perplexity to DecisionModelCatalog.knownModels(perplexity),
            gemini to DecisionModelCatalog.knownModels(gemini),
            openAi to DecisionModelCatalog.knownModels(openAi),
            openRouter to models("a/paid", "b/free-model:free"),
            openCode to models("opencode/jev-1.13", "opencode/jev-1.13-free"),
        )

    private fun resolve(
        vararg configured: QuickAnswerLlmProviderId,
        selection: LlmModelSelection? = null,
    ) = DecisionModelCatalog.resolveSelection(selection, configured.toSet(), catalogs)

    @Test
    fun `default follows the provider order`() {
        assertEquals(
            LlmModelSelection(perplexity, "pplx-decider-flash-latest"),
            resolve(openCode, openRouter, openAi, gemini, perplexity),
        )
        assertEquals(LlmModelSelection(gemini, "gemini-decision-2"), resolve(openCode, openRouter, openAi, gemini))
        assertEquals(LlmModelSelection(openAi, "gpt-6-luna"), resolve(openCode, openRouter, openAi))
        assertEquals(LlmModelSelection(openRouter, "b/free-model:free"), resolve(openCode, openRouter))
        assertEquals(LlmModelSelection(openCode, "opencode/jev-1.13-free"), resolve(openCode))
        assertNull(resolve(QuickAnswerLlmProviderId.ANTHROPIC))
    }

    @Test
    fun `gemini default is the highest version`() {
        assertEquals(
            "gemini-decision-10",
            DecisionModelCatalog.defaultModel(gemini, models("gemini-decision-2", "gemini-decision-10", "gemini-decision-9.5")),
        )
    }

    @Test
    fun `first model is used when none is free`() {
        assertEquals("a/one", DecisionModelCatalog.defaultModel(openRouter, models("a/one", "a/two")))
    }

    @Test
    fun `saved selection wins until its provider or model is gone`() {
        val saved = LlmModelSelection(openAi, "gpt-6-luna")
        assertEquals(saved, resolve(perplexity, openAi, selection = saved))
        assertEquals(perplexity, resolve(perplexity, selection = saved)?.providerId)
        assertEquals(perplexity, resolve(perplexity, openAi, selection = saved.copy(modelId = "retired"))?.providerId)
    }

    @Test
    fun `default waits for a list that is still loading`() {
        assertNull(
            DecisionModelCatalog.resolveSelection(null, setOf(openRouter, openCode), catalogs - openRouter),
        )
    }

    @Test
    fun `an empty list falls through to the next provider`() {
        assertEquals(
            openCode,
            DecisionModelCatalog
                .resolveSelection(null, setOf(openRouter, openCode), catalogs + (openRouter to emptyList()))
                ?.providerId,
        )
    }

    @Test
    fun `parses only decision models`() {
        val openRouterRaw =
            """{"data":[
                {"id":"x/decider:free","name":"X: Decider","architecture":{"output_modalities":["decisions"]}},
                {"id":"x/chat","name":"X: Chat","architecture":{"output_modalities":["text"]}}]}"""
        assertEquals(listOf("x/decider:free"), DecisionModelCatalog.parseOpenRouterModels(openRouterRaw).map { it.id })

        val geminiRaw =
            """{"models":[{"name":"models/gemini-decision-3","displayName":"Gemini Decision 3"},
                {"name":"models/gemini-flash-latest"}]}"""
        assertEquals(listOf("gemini-decision-3"), DecisionModelCatalog.parseGeminiModels(geminiRaw).map { it.id })
    }

    @Test
    fun `OpenCode decision models stay out of the text model list`() {
        for (id in listOf("jev-1.16", "gemini-decision-2", "gpt-6-luna-decision")) {
            assertEquals(true, DecisionModelCatalog.isOpenCodeDecisionModel(id))
            assertNull(OpenCodeModelCatalog.apiFormatFor(OpenCodeTier.ZEN, id))
        }
        assertEquals(false, DecisionModelCatalog.isOpenCodeDecisionModel("gpt-6-luna"))
    }
}
