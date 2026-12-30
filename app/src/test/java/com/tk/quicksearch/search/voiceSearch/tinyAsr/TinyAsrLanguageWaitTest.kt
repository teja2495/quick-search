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
        assertEquals(Next.DETECT, wait.next(speechSeconds = 1.5, at = 2.5))
    }

    @Test
    fun detectsAShortWordOnceTheUserPauses() {
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.4, at = 1.0))
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.4, at = 1.4))
        assertEquals(Next.DETECT, wait.next(speechSeconds = 0.4, at = 1.6))
    }

    @Test
    fun givesUpOnSilence() {
        assertEquals(Next.KEEP_LISTENING, wait.next(speechSeconds = 0.0, at = 5.8))
        assertEquals(Next.GIVE_UP, wait.next(speechSeconds = 0.0, at = 6.0))
    }
}
