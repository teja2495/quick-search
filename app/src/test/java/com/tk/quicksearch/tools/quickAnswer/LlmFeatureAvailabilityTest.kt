package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmFeatureAvailabilityTest {
    @Test
    fun thinkingControlIsShownOnlyForProvidersThatCanToggleIt() {
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.GEMINI, "gemini-flash"))
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.ANTHROPIC, "claude-sonnet"))
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.GROQ, "openai/gpt-oss-120b"))
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.GROQ, "qwen/qwen3-32b"))
        assertFalse(supportsThinkingControl(QuickAnswerLlmProviderId.GROQ, "llama-3.3-70b"))
        assertTrue(supportsThinkingControl(QuickAnswerLlmProviderId.META, "muse-spark"))
        assertFalse(supportsThinkingControl(QuickAnswerLlmProviderId.OPENAI, "gpt-5"))
        assertFalse(supportsThinkingControl(QuickAnswerLlmProviderId.custom("local"), "local"))
    }

    @Test
    fun webSearchRequiresNativeSupportOrAWebSearchKey() {
        assertTrue(isWebSearchAvailable(QuickAnswerLlmProviderId.GEMINI, true, false))
        assertTrue(isWebSearchAvailable(QuickAnswerLlmProviderId.OPENAI, true, false))
        assertFalse(isWebSearchAvailable(QuickAnswerLlmProviderId.GEMINI, false, false))
        assertFalse(isWebSearchAvailable(QuickAnswerLlmProviderId.GROQ, false, false))
        assertTrue(isWebSearchAvailable(QuickAnswerLlmProviderId.GROQ, false, true))
        assertTrue(
            isWebSearchAvailable(
                QuickAnswerLlmProviderId.custom("local"),
                false,
                true,
            ),
        )
    }

    @Test
    fun missingCatalogEntryUsesProviderSpecificWebSearchCapability() {
        assertFalse(modelSupportsGrounding("gpt-5", emptyList(), QuickAnswerLlmProviderId.OPENAI))
        assertTrue(
            modelSupportsGrounding(
                "gpt-4o",
                emptyList(),
                QuickAnswerLlmProviderId.OPENAI,
            ),
        )
        assertFalse(modelSupportsGrounding("anything", emptyList(), QuickAnswerLlmProviderId.GROQ))
        assertFalse(
            modelSupportsGrounding(
                "gemma-3-27b-it",
                emptyList(),
                QuickAnswerLlmProviderId.GEMINI,
            ),
        )
    }
}
