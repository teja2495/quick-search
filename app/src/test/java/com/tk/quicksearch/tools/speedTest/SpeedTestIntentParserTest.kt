package com.tk.quicksearch.tools.speedTest

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTestIntentParserTest {
    @Test
    fun matchesSpeedTestQueries() {
        listOf("speed test", "test", "internet speed", "wifi speed", " Speed  Test ", "Wi-Fi speed", "wi fi speed", "speed-test")
            .forEach { assertTrue(it, SpeedTestIntentParser.matches(it)) }
    }

    @Test
    fun ignoresQueriesThatOnlyContainThePhrase() {
        listOf("", "tes", "tests", "test drive", "speed", "wifi", "best internet speed for gaming")
            .forEach { assertFalse(it, SpeedTestIntentParser.matches(it)) }
    }
}
