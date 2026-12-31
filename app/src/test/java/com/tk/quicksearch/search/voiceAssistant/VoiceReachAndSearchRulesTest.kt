package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.EMAIL
import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.MEET
import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.SIGNAL
import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.TELEGRAM
import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.WHATSAPP
import com.tk.quicksearch.search.voiceAssistant.VoiceContactApp.WHATSAPP_BUSINESS
import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.Reach
import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.Reach.Kind.CALL
import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.Reach.Kind.MESSAGE
import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.Reach.Kind.VIDEO_CALL
import com.tk.quicksearch.search.voiceAssistant.VoiceIntent.SearchOn
import com.tk.quicksearch.tools.extensions.ExtensionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceReachAndSearchRulesTest {
    private val engines =
        listOf(
            VoiceEngine("GOOGLE", "Google"),
            VoiceEngine("GOOGLE_MAPS", "Google Maps"),
            VoiceEngine("GOOGLE_PLAY", "Google Play"),
            VoiceEngine("CHATGPT", "ChatGPT"),
            VoiceEngine("YOUTUBE", "YouTube"),
            VoiceEngine("YOUTUBE_MUSIC", "YouTube Music"),
            VoiceEngine("X", "X"),
            VoiceEngine("WAZE", "Waze"),
            VoiceEngine("custom:1", "Recipe Box"),
        )

    private fun match(spoken: String) = VoiceIntentRules.match(spoken, engines = engines)

    private fun check(vararg cases: Pair<String, VoiceIntent>) =
        cases.forEach { (spoken, intent) -> assertEquals(spoken, intent, match(spoken)) }

    @Test
    fun callsInAnApp() =
        check(
            "Call Sam on WhatsApp." to Reach(CALL, WHATSAPP, "Sam"),
            "can you call my mom on telegram" to Reach(CALL, TELEGRAM, "mom"),
            "call Sam Lee on what's app" to Reach(CALL, WHATSAPP, "Sam Lee"),
            "call Sam on WhatsApp Business" to Reach(CALL, WHATSAPP_BUSINESS, "Sam"),
            "video call Sam on Signal" to Reach(VIDEO_CALL, SIGNAL, "Sam"),
            "video call Sam" to Reach(VIDEO_CALL, null, "Sam"),
            "make a WhatsApp video call to Sam" to Reach(VIDEO_CALL, WHATSAPP, "Sam"),
            "give Sam a call on Telegram" to Reach(CALL, TELEGRAM, "Sam"),
            "WhatsApp call Sam" to Reach(CALL, WHATSAPP, "Sam"),
            "call Sam on Google Meet" to Reach(CALL, MEET, "Sam"),
            "call Sam" to VoiceIntent.Call("Sam"),
        )

    @Test
    fun messagesInAnApp() =
        check(
            "message Sam on Telegram saying I'm running late" to Reach(MESSAGE, TELEGRAM, "Sam", "I'm running late"),
            "text Sam saying hello there on WhatsApp" to Reach(MESSAGE, WHATSAPP, "Sam", "hello there"),
            "send a WhatsApp message to Sam" to Reach(MESSAGE, WHATSAPP, "Sam"),
            "send Sam a message on Signal" to Reach(MESSAGE, SIGNAL, "Sam"),
            "open Sam's chat on WhatsApp" to Reach(MESSAGE, WHATSAPP, "Sam"),
            "open Sam on Telegram" to Reach(MESSAGE, TELEGRAM, "Sam"),
            "WhatsApp Sam" to Reach(MESSAGE, WHATSAPP, "Sam", isCertain = false),
            "open WhatsApp" to VoiceIntent.Open("WhatsApp"),
        )

    @Test
    fun emails() =
        check(
            "send an email to Sam" to Reach(MESSAGE, EMAIL, "Sam"),
            "send Sam an email saying see you soon" to Reach(MESSAGE, EMAIL, "Sam", "see you soon"),
            "email Sam" to Reach(MESSAGE, EMAIL, "Sam", isCertain = false),
        )

    @Test
    fun searchesOnAnEngine() =
        check(
            "Search for this on Google, why is the sky blue?" to SearchOn("GOOGLE", "why is the sky blue"),
            "search for this on google why is the sky blue" to SearchOn("GOOGLE", "why is the sky blue"),
            "Why is the sky blue? Check on Google." to SearchOn("GOOGLE", "Why is the sky blue"),
            "why is the sky blue check on google" to SearchOn("GOOGLE", "why is the sky blue"),
            "why is the sky blue, ask Chat GPT" to SearchOn("CHATGPT", "why is the sky blue"),
            "ask ChatGPT to write a poem" to SearchOn("CHATGPT", "write a poem"),
            "google why is the sky blue" to SearchOn("GOOGLE", "why is the sky blue"),
            "search YouTube for lofi beats" to SearchOn("YOUTUBE", "lofi beats"),
            "play lofi beats on YouTube Music" to SearchOn("YOUTUBE_MUSIC", "lofi beats"),
            "search for coffee on Google Maps" to SearchOn("GOOGLE_MAPS", "coffee"),
            "search for a chess app on the Play Store" to SearchOn("GOOGLE_PLAY", "a chess app"),
            "directions to the airport on Waze" to SearchOn("WAZE", "the airport"),
            "search for space news on Twitter" to SearchOn("X", "space news"),
            "find pancakes on recipe box" to SearchOn("custom:1", "pancakes"),
        )

    @Test
    fun namingAnEngineIsNotAlwaysASearch() {
        listOf("open YouTube", "how do I search on google", "how do I find google", "google calendar", "search for it on google")
            .forEach { spoken -> assertFalse(spoken, match(spoken) is SearchOn) }
        check(
            "remind me to check the price on google" to VoiceIntent.CreateReminder("check the price on google"),
            "find the kotlin repo on github" to
                VoiceIntentRules.match("find the kotlin repo on github"),
        )
        assertEquals(ExtensionType.GITHUB, (match("find the kotlin repo on github") as VoiceIntent.Extension).type)
    }

    @Test
    fun readsWhatTheTextModelReplies() {
        assertEquals(Reach(CALL, WHATSAPP, "Sam"), VoiceContactRules.parse("call | WhatsApp | Sam |"))
        assertEquals(Reach(MESSAGE, EMAIL, "Sam", "hello"), VoiceContactRules.parse("email | | Sam | hello"))
        assertEquals(VoiceIntent.Call("Sam"), VoiceContactRules.parse("call | | Sam |"))
        assertEquals(VoiceIntent.Message("Sam", "hi"), VoiceContactRules.parse("message||Sam|hi"))
        assertNull(VoiceContactRules.parse("call"))
        assertEquals(SearchOn("GOOGLE", "sky"), VoiceEngineRules.parse("Google | sky", engines))
        assertNull(VoiceEngineRules.parse("Unknown | sky", engines))
    }

    @Test
    fun theAiKnowsEveryEngine() {
        val choices = VoiceAiChoices.available(emptySet(), emptySet(), engines)
        val description = choices.first { it.option.id == "search_engine" }.option.description
        engines.forEach { assertEquals(it.name, true, it.name in description) }
        assertEquals(true, choices.any { it.option.id == "contact_person" })
    }
}
