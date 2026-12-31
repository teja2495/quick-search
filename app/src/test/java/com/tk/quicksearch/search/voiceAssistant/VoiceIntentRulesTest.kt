package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.Tool
import com.tk.quicksearch.tools.extensions.ExtensionType
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceIntentRulesTest {
    private val now = ZonedDateTime.of(2026, 3, 10, 9, 0, 0, 0, ZoneId.of("America/Chicago"))

    private fun check(vararg cases: Pair<String, VoiceIntent>) =
        cases.forEach { (spoken, intent) -> assertEquals(spoken, intent, VoiceIntentRules.match(spoken, now)) }

    @Test
    fun timersAndAlarms() =
        check(
            "Set a timer for ten minutes." to VoiceIntent.StartTimer(600),
            "set a 5 minute timer" to VoiceIntent.StartTimer(300),
            "Start a timer for an hour and a half" to VoiceIntent.StartTimer(5400),
            "timer for 1 hour and twenty five minutes" to VoiceIntent.StartTimer(5100),
            "set a timer for half an hour" to VoiceIntent.StartTimer(1800),
            "timer for 90 seconds please" to VoiceIntent.StartTimer(90),
            "Set an alarm for 7:30 AM" to VoiceIntent.SetAlarm(LocalTime.of(7, 30)),
            "set an alarm for seven thirty pm" to VoiceIntent.SetAlarm(LocalTime.of(19, 30)),
            "wake me up at 6" to VoiceIntent.SetAlarm(LocalTime.of(6, 0)),
            "wake me up in 30 minutes" to VoiceIntent.SetAlarm(LocalTime.of(9, 30)),
            "set alarm for 8 in the evening" to VoiceIntent.SetAlarm(LocalTime.of(20, 0)),
        )

    @Test
    fun alarmForAnotherDayNeedsReview() =
        check(
            "set an alarm for tomorrow at 7 am" to VoiceIntent.SetAlarm(LocalTime.of(7, 0)),
            "set an alarm for tomorrow at 11 am" to VoiceIntent.SetAlarm(LocalTime.of(11, 0), needsReview = true),
            "set an alarm every day at 7 am" to VoiceIntent.SetAlarm(LocalTime.of(7, 0), needsReview = true),
        )

    @Test
    fun actions() =
        check(
            "Hey, can you call my mom?" to VoiceIntent.Call("mom"),
            "give John Smith a call" to VoiceIntent.Call("John Smith"),
            "text Priya saying I'm on my way" to VoiceIntent.Message("Priya", "I'm on my way"),
            "send a message to Dad" to VoiceIntent.Message("Dad"),
            "open the camera app" to VoiceIntent.Open("camera"),
            "turn on dark mode" to VoiceIntent.Toggle("dark mode", true),
            "turn the flashlight off" to VoiceIntent.Toggle("flashlight", false),
            "remind me to buy milk tomorrow at 5" to VoiceIntent.CreateReminder("buy milk tomorrow at 5"),
            "take a note that the gate code changed" to VoiceIntent.CreateNote("the gate code changed"),
        )

    @Test
    fun tools() =
        check(
            "What's the weather like today?" to Tool(VoiceTool.WEATHER, "weather"),
            "What’s the weather in New York tomorrow" to Tool(VoiceTool.WEATHER, "weather in New York"),
            "Will it rain tomorrow in Seattle?" to Tool(VoiceTool.WEATHER, "weather in Seattle"),
            "do I need an umbrella today" to Tool(VoiceTool.WEATHER, "weather"),
            "What time is it in Tokyo right now?" to Tool(VoiceTool.WORLD_CLOCK, "time in Tokyo"),
            "What does ephemeral mean?" to Tool(VoiceTool.DICTIONARY, "define ephemeral"),
            "How much is ten dollars in euros?" to Tool(VoiceTool.CURRENCY, "10 dollars in euros"),
            "how many rupees is 20 dollars" to Tool(VoiceTool.CURRENCY, "20 dollars to rupees"),
            "How fast is my wifi?" to Tool(VoiceTool.SPEED_TEST, "speed test"),
            "run a speed test" to Tool(VoiceTool.SPEED_TEST, "speed test"),
            "summarize my notifications" to
                Tool(VoiceTool.NOTIFICATION_SUMMARY, VoiceIntentRules.NOTIFICATION_SUMMARY_QUERY),
            "find coffee shops near me" to Tool(VoiceTool.PLACE_FINDER, "coffee shops near me"),
        )

    @Test
    fun extensions() =
        check(
            "Who wrote Pride and Prejudice?" to
                VoiceIntent.Extension(ExtensionType.BOOKS, "Pride and Prejudice"),
            "who directed Inception" to VoiceIntent.Extension(ExtensionType.MOVIES_TV, "Inception"),
            "find the kotlin repo on github" to VoiceIntent.Extension(ExtensionType.GITHUB, "the kotlin repo"),
            "search github for jetpack compose" to VoiceIntent.Extension(ExtensionType.GITHUB, "jetpack compose"),
        )

    @Test
    fun everythingElseIsLeftToTheOtherSteps() =
        check(
            "Who is the president of France?" to VoiceIntent.Question,
            "why is the sky blue" to VoiceIntent.Question,
            "what's the meaning of life" to VoiceIntent.Question,
            "what temperature should I cook chicken at" to VoiceIntent.Question,
            "vacation photos" to VoiceIntent.Unclear,
            "book a table for two" to VoiceIntent.Unclear,
            "find my resume" to VoiceIntent.Find("resume"),
        )

    @Test
    fun inlineToolQueriesReadSpokenMathAndUnits() {
        mapOf(
            "What's five times three?" to "5*3",
            "twenty percent of fifty" to "20% of 50",
            "what is one hundred and five divided by 5" to "105/5",
            "three point one four plus 2" to "3.14+2",
            "how many miles are in 10 km" to "10 km to miles",
            "convert five feet to meters" to "5 feet to meters",
        ).forEach { (spoken, expected) ->
            assertTrue(
                "$spoken -> ${VoiceIntentRules.inlineToolQueries(spoken)}",
                expected in VoiceIntentRules.inlineToolQueries(spoken),
            )
        }
    }

    @Test
    fun localMatchesHaveToNameTheResult() {
        assertTrue(VoiceMatching.isStrong("when is my dentist appointment", "Dentist appointment"))
        assertTrue(VoiceMatching.isStrong("you tube", "YouTube"))
        assertFalse(VoiceMatching.isStrong("who is the president of France", "France"))
        assertFalse(VoiceMatching.isStrong("sky", "Sky blue paint order receipt"))
        assertTrue(VoiceMatching.isNamed("john", "John Smith"))
        assertFalse(VoiceMatching.isNamed("john", "Johnny Cash"))
        assertTrue(VoiceMatching.isExact("josé", "Jose"))
    }
}
