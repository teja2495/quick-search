package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickAnswerSourceTest {
    @Test
    fun unpickedSourceFollowsTheApiKey() {
        assertEquals(QuickAnswerSource.WIKIPEDIA, QuickAnswerSource.resolve(chosen = null, hasApiKey = false))
        assertEquals(QuickAnswerSource.AI_PROVIDER, QuickAnswerSource.resolve(chosen = null, hasApiKey = true))
    }

    @Test
    fun pickedWikipediaStaysWhenAKeyIsAdded() {
        assertEquals(
            QuickAnswerSource.WIKIPEDIA,
            QuickAnswerSource.resolve(chosen = QuickAnswerSource.WIKIPEDIA, hasApiKey = true),
        )
    }

    @Test
    fun pickedAiProviderFallsBackToWikipediaOnlyWhileThereIsNoKey() {
        assertEquals(
            QuickAnswerSource.WIKIPEDIA,
            QuickAnswerSource.resolve(chosen = QuickAnswerSource.AI_PROVIDER, hasApiKey = false),
        )
        assertEquals(
            QuickAnswerSource.AI_PROVIDER,
            QuickAnswerSource.resolve(chosen = QuickAnswerSource.AI_PROVIDER, hasApiKey = true),
        )
    }
}
