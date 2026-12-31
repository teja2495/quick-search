package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.TopMatchItem
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAssistantResultsTest {
    @Test
    fun appGridBecomesRowsWithinTheLimit() {
        val grid = TopMatchItem.AppGrid(apps = List(4) { app("grid$it") }, priority = 0, sectionOrder = 0, secondaryScore = 0L, index = 0)
        val others = List(3) { TopMatchItem.App(app("single$it"), priority = 1, sectionOrder = 0, secondaryScore = 0L, index = it) }

        val rows = (listOf(grid) + others).toVoiceAssistantRows()

        assertEquals(
            listOf("grid0", "grid1", "grid2", "grid3", "single0"),
            rows.map { (it as TopMatchItem.App).app.packageName },
        )
    }

    @Test
    fun answerWaitsUntilSpeechAndSearchFindNothing() {
        assertTrue(needsAnswer())
        assertFalse(needsAnswer(isListening = true))
        assertFalse(needsAnswer(isSettled = false))
        assertFalse(needsAnswer(hasMatches = true))
        assertFalse(needsAnswer(transcript = "", query = ""))
        assertFalse(needsAnswer(query = "older words"))
        assertFalse(needsAnswer(status = QuickAnswerStatus.Loading))
    }

    @Test
    fun answerUsesWikipediaOnlyWithoutAnAiKey() {
        assertEquals(QuickAnswerSource.WIKIPEDIA, voiceAssistantAnswerSource(QuickAnswerSource.AI_PROVIDER, hasApiKey = false))
        assertEquals(QuickAnswerSource.AI_PROVIDER, voiceAssistantAnswerSource(QuickAnswerSource.AI_PROVIDER, hasApiKey = true))
    }

    @Test
    fun approachReachesItsTargetWithoutOvershooting() {
        var value = 0f
        repeat(200) {
            val next = approach(value, 1f, seconds = 0.016f, timeConstant = 0.1f)
            assertTrue(next in value..1f)
            value = next
        }
        assertEquals(1f, value, 0f)
    }

    private fun needsAnswer(
        transcript: String = "tallest mountain",
        query: String = transcript,
        isListening: Boolean = false,
        isSettled: Boolean = true,
        hasMatches: Boolean = false,
        status: QuickAnswerStatus = QuickAnswerStatus.Idle,
    ) = needsVoiceAssistantAnswer(transcript, query, isListening, isSettled, hasMatches, status)

    private fun app(id: String) =
        AppInfo(
            appName = id,
            packageName = id,
            lastUsedTime = 0L,
            totalTimeInForeground = 0L,
            firstInstallTime = 0L,
            isSystemApp = false,
        )
}
