package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.WeatherState
import com.tk.quicksearch.search.core.WeatherStatus
import com.tk.quicksearch.search.core.WorldClockState
import com.tk.quicksearch.search.models.ContactInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRoutingTest {
    @Test
    fun fullNameOrNicknameWinsOverPartOfAName() {
        val sam = contact(1, "Sam")
        val samantha = contact(2, "Sam Example")
        val people = listOf(samantha, sam)

        assertEquals(listOf(sam), VoiceContacts.named("sam", people) { null })
        assertEquals(listOf(samantha), VoiceContacts.named("boss", people) { if (it == samantha) "Boss" else null })
    }

    @Test
    fun aSharedNameKeepsEveryoneItCouldMean() {
        val people = listOf(contact(1, "Alex One"), contact(2, "Alex Two"), contact(3, "Robin"))

        assertEquals(people.take(2), VoiceContacts.named("alex", people) { null })
    }

    @Test
    fun contactsWithoutANumberAreNeverCalled() {
        assertTrue(VoiceContacts.named("sam", listOf(contact(1, "Sam", number = null))) { null }.isEmpty())
    }

    @Test
    fun onlyDigitsCountAsAPhoneNumber() {
        assertTrue(VoiceContacts.isPhoneNumber("+1 (555) 010-0199"))
        assertTrue(VoiceContacts.isPhoneNumber("911"))
        assertFalse(VoiceContacts.isPhoneNumber("42"))
        assertFalse(VoiceContacts.isPhoneNumber("studio 555"))
    }

    @Test
    fun toolProgressIgnoresTheAnswerToAnEarlierQuery() {
        val state = weather(WeatherStatus.Success, "weather in Paris")

        assertEquals(VoiceProgress.WAITING, state.toolProgress(VoiceTool.WEATHER, "weather in Rome"))
        assertEquals(VoiceProgress.SUCCEEDED, state.toolProgress(VoiceTool.WEATHER, "weather in Paris"))
    }

    @Test
    fun aFailedToolLetsTheNextOneTryUnlessItsCardSaysHowToFixIt() {
        val state = weather(WeatherStatus.Error, "weather")

        assertEquals(VoiceProgress.FAILED, state.toolProgress(VoiceTool.WEATHER, "weather"))
        assertEquals(VoiceProgress.SUCCEEDED, state.toolProgress(VoiceTool.WEATHER, "weather") { true })
    }

    @Test
    fun anUnknownWorldClockPlaceIsAFailure() {
        val state = SearchUiState(worldClockState = WorldClockState(activeQuery = "time in nowhere"))

        assertEquals(VoiceProgress.FAILED, state.toolProgress(VoiceTool.WORLD_CLOCK, "time in nowhere"))
    }

    private fun weather(status: WeatherStatus, query: String) =
        SearchUiState(weatherState = WeatherState(status = status, activeQuery = query))

    private fun contact(id: Long, name: String, number: String? = "555-010$id") =
        ContactInfo(contactId = id, lookupKey = "$id", displayName = name, phoneNumbers = listOfNotNull(number))
}
