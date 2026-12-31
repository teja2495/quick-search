package com.tk.quicksearch.search.voiceSearch.tinyAsr

import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrLanguageWait.Next
import org.junit.Assert.assertEquals
import org.junit.Test

class TinyAsrLanguageWaitTest {
    private val wait = TinyAsrLanguageWait()

    @Test
    fun detectsAfterEnoughSpeech() {
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.0, at = 1.0))
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 1.0, at = 2.0))
        assertEquals(Next.TRY_DETECTING, wait.next(speechSeconds = 1.5, at = 2.5))
        assertEquals(Next.DECIDE, wait.next(speechSeconds = 3.0, at = 4.0))
    }

    @Test
    fun detectsAShortWordOnceTheUserPauses() {
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.4, at = 1.0))
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.4, at = 1.4))
        assertEquals(Next.DECIDE, wait.next(speechSeconds = 0.4, at = 1.6))
    }

    @Test
    fun givesUpOnSilence() {
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.0, at = 5.8))
        assertEquals(Next.GIVE_UP, wait.next(speechSeconds = 0.0, at = 6.0))
    }

    @Test
    fun anotherLanguageHasToBeHeardClearly() {
        assertEquals("te", choose("te", 0.8f, mustDecide = false))
        assertEquals("en", choose("en", 0.05f, mustDecide = false))
        assertEquals(null, choose("te", 0.1f, mustDecide = false))
        assertEquals("en", choose("te", 0.1f, mustDecide = true))
        assertEquals("en", chooseSpokenLanguage(null, listOf("en", "te"), mustDecide = true))
    }

    private fun choose(code: String, confidence: Float, mustDecide: Boolean) =
        chooseSpokenLanguage(TinyAsrDetectedLanguage(code, confidence), listOf("en", "te"), mustDecide)
}
