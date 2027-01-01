package com.tk.quicksearch.search.voiceSearch.tinyAsr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrTranscriptTest {
    private val transcript = TinyAsrTranscript()

    private fun words(vararg words: String) = words.joinToString(",", "[", "]") { """{"text":"$it"}""" }

    @Test
    fun partialsReplaceEachOtherAndCommitsStay() {
        transcript.apply("""[{"type":"partial","open":${words("Weather")},"tail":${words("in")}}]""", 1.0)
        assertEquals("Weather in", transcript.text)
        transcript.apply(
            """[{"type":"commit","words":${words("Weather", "in")}},{"type":"partial","open":[],"tail":${words("Boston.")}}]""",
            1.5,
        )
        assertEquals("Weather in Boston", transcript.text)
        transcript.apply("""[{"type":"replace","words":${words("Whether")}},{"type":"partial"}]""", 2.0)
        assertEquals("Whether", transcript.text)
    }

    @Test
    fun joinedWordsHaveNoSpaceEvenAcrossCommits() {
        transcript.apply(
            """[{"type":"commit","words":[{"text":"天"},{"text":"气","join":true}]},""" +
                """{"type":"partial","open":[{"text":"预","join":true}],"tail":[{"text":"报。","join":true}]}]""",
            1.0,
        )
        assertEquals("天气预报", transcript.text)
    }

    @Test
    fun endingPunctuationIsDroppedButAbbreviationsStay() {
        assertEquals("What time is it", TinyAsrTranscript.toQuery("What time is it?"))
        assertEquals("you", TinyAsrTranscript.toQuery("you..."))
        assertEquals("Alarm at 5:30 p.m.", TinyAsrTranscript.toQuery("Alarm at 5:30 p.m."))
        assertEquals("3.5 miles in km", TinyAsrTranscript.toQuery("3.5 miles in km."))
    }

    @Test
    fun endsShortlyAfterAFinishedSentence() {
        transcript.apply("""[{"type":"partial","open":${words("Call", "Mom.")}}]""", 1.0)
        transcript.apply("""[{"type":"eou","at":1.2,"p":0.9}]""", 1.2)
        assertFalse(transcript.isFinished(1.5))
        assertTrue(transcript.isFinished(1.7))
    }

    @Test
    fun moreWordsAfterAPauseKeepListening() {
        transcript.apply("""[{"type":"partial","open":${words("Call", "Mom.")}}]""", 1.0)
        transcript.apply("""[{"type":"eou","at":1.2,"p":0.9}]""", 1.2)
        transcript.apply("""[{"type":"partial","open":${words("Call", "Mom", "tomorrow")}}]""", 1.5)
        assertFalse(transcript.isFinished(2.2))
        assertTrue(transcript.isFinished(3.4))
    }

    @Test
    fun silenceAndUnsureSentencesEndOnTheirOwn() {
        assertFalse(transcript.isFinished(5.0))
        assertTrue(transcript.isFinished(6.1))
        transcript.apply("""[{"type":"partial","tail":${words("youtube")}},{"type":"eou","at":2,"p":0.3}]""", 2.0)
        assertFalse(transcript.isFinished(3.0))
        assertTrue(transcript.isFinished(3.9))
    }

    @Test
    fun firstWordsGetTheFullWaitAfterTheLanguageIsKnown() {
        transcript.waitForWordsFrom(5.0)
        assertFalse(transcript.isFinished(10.0))
        assertTrue(transcript.isFinished(11.0))
    }

    @Test
    fun dictationKeepsPunctuationAndWaitsLongerAfterASentence() {
        val dictation = TinyAsrTranscript(isDictation = true)
        dictation.apply("""[{"type":"partial","open":${words("Call", "Mom.")}}]""", 1.0)
        dictation.apply("""[{"type":"eou","at":1.2,"p":0.9}]""", 1.2)
        assertEquals("Call Mom.", dictation.text)
        assertFalse(dictation.isFinished(2.1))
        assertTrue(dictation.isFinished(2.3))
    }
}
