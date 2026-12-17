package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSearchPlanTest {
    @Test
    fun withoutWebSearchKeyKeepsNativeBehavior() {
        WebSearchMode.entries.forEach { mode ->
            assertEquals(
                WebSearchPlan(useNativeSearch = true, useWebSearchProvider = false),
                resolveWebSearchPlan(mode, hasWebSearchKey = false, nativeSearchSupported = true, nativeSearchRequested = true),
            )
            assertEquals(
                WebSearchPlan(useNativeSearch = false, useWebSearchProvider = false),
                resolveWebSearchPlan(mode, hasWebSearchKey = false, nativeSearchSupported = false, nativeSearchRequested = true),
            )
        }
    }

    @Test
    fun alwaysModeReplacesNativeSearch() {
        assertEquals(
            WebSearchPlan(useNativeSearch = false, useWebSearchProvider = true),
            resolveWebSearchPlan(WebSearchMode.ALWAYS, hasWebSearchKey = true, nativeSearchSupported = true, nativeSearchRequested = true),
        )
    }

    @Test
    fun alwaysModeIgnoresTheWebSearchToggle() {
        assertEquals(
            WebSearchPlan(useNativeSearch = false, useWebSearchProvider = true),
            resolveWebSearchPlan(WebSearchMode.ALWAYS, hasWebSearchKey = true, nativeSearchSupported = false, nativeSearchRequested = false),
        )
    }

    @Test
    fun whenUnsupportedModeOnlyUsesWebSearchProviderForModelsWithoutNativeSearch() {
        val mode = WebSearchMode.WHEN_MODEL_UNSUPPORTED
        assertEquals(
            WebSearchPlan(useNativeSearch = true, useWebSearchProvider = false),
            resolveWebSearchPlan(mode, hasWebSearchKey = true, nativeSearchSupported = true, nativeSearchRequested = true),
        )
        assertEquals(
            WebSearchPlan(useNativeSearch = false, useWebSearchProvider = false),
            resolveWebSearchPlan(mode, hasWebSearchKey = true, nativeSearchSupported = true, nativeSearchRequested = false),
        )
        assertEquals(
            WebSearchPlan(useNativeSearch = false, useWebSearchProvider = true),
            resolveWebSearchPlan(mode, hasWebSearchKey = true, nativeSearchSupported = false, nativeSearchRequested = true),
        )
    }

    /** The web search toggle stays visible for unsupported models, so it has to gate the web search provider. */
    @Test
    fun whenUnsupportedModeSkipsWebSearchProviderWhileTheToggleIsOff() {
        assertEquals(
            WebSearchPlan(useNativeSearch = false, useWebSearchProvider = false),
            resolveWebSearchPlan(
                WebSearchMode.WHEN_MODEL_UNSUPPORTED,
                hasWebSearchKey = true,
                nativeSearchSupported = false,
                nativeSearchRequested = false,
            ),
        )
    }

    @Test
    fun promptIncludesResultsBeforeQuestion() {
        val prompt =
            buildPromptWithWebResults(
                prompt = "Who won yesterday?",
                results = listOf(WebSearchResult("Match report", "https://example.com", "Team A won 2-1.")),
            )
        assertTrue(prompt.contains("[1] Match report\nhttps://example.com\nTeam A won 2-1."))
        assertTrue(prompt.endsWith("Question:\nWho won yesterday?"))
    }

    @Test
    fun unknownStoredModeFallsBackToDefault() {
        assertEquals(WebSearchMode.DEFAULT, WebSearchMode.fromStorageValue("bogus"))
    }

    @Test
    fun selectedProviderIsUsedWhileItHasAKey() {
        val both = setOf(WebSearchProviderId.TAVILY, WebSearchProviderId.KEENABLE)
        assertEquals(WebSearchProviderId.KEENABLE, resolveActiveWebSearchProvider(WebSearchProviderId.KEENABLE, both))
        assertEquals(WebSearchProviderId.TAVILY, resolveActiveWebSearchProvider(WebSearchProviderId.TAVILY, both))
    }

    @Test
    fun tavilyWinsWhenNothingIsSelectedAndBothHaveKeys() {
        val both = setOf(WebSearchProviderId.TAVILY, WebSearchProviderId.KEENABLE)
        assertEquals(WebSearchProviderId.TAVILY, resolveActiveWebSearchProvider(null, both))
    }

    @Test
    fun fallsBackToTheProviderWithAKeyWhenTheSelectedOneHasNone() {
        assertEquals(
            WebSearchProviderId.KEENABLE,
            resolveActiveWebSearchProvider(WebSearchProviderId.TAVILY, setOf(WebSearchProviderId.KEENABLE)),
        )
        assertEquals(null, resolveActiveWebSearchProvider(WebSearchProviderId.TAVILY, emptySet()))
    }

    @Test
    fun keenableResultsMapSnippetToContentAndSkipEmptyOnes() {
        val raw =
            """
            {"query":"q","mode":"pro","results":[
              {"title":" Match report ","url":"https://example.com","snippet":"Team A won 2-1."},
              {"title":"No text","url":"https://example.org"}
            ]}
            """.trimIndent()
        assertEquals(
            listOf(WebSearchResult("Match report", "https://example.com", "Team A won 2-1.")),
            parseKeenableResults(raw),
        )
    }
}
