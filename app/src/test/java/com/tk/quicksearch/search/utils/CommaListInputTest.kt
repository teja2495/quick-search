package com.tk.quicksearch.search.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class CommaListInputTest {
    private fun type(previous: String, next: String, cursor: Int = next.length, lowercase: Boolean = false) =
        CommaListInput.format(previous, next, cursor, lowercase)

    @Test
    fun spaceAfterAWordAddsASeparator() {
        assertEquals("tv, " to 4, type("tv", "tv "))
        assertEquals("living, room" to 12, type("living, roo", "living, room"))
    }

    @Test
    fun commaAfterAWordAddsASeparator() {
        assertEquals("tv, " to 4, type("tv", "tv,"))
    }

    @Test
    fun repeatedSeparatorKeysAreIgnored() {
        assertEquals("tv, " to 4, type("tv, ", "tv, ,"))
        assertEquals("tv, " to 4, type("tv, ", "tv,  "))
    }

    @Test
    fun spaceCannotStartTheInput() {
        assertEquals("" to 0, type("", " "))
    }

    @Test
    fun leadingCommasAreASingleCommaOnlyValue() {
        assertEquals("," to 1, type("", ","))
        assertEquals(",," to 2, type(",", ",,"))
        assertEquals(",," to 2, type(",,", ",, "))
        assertEquals(",," to 2, type(",,", ",,a"))
    }

    @Test
    fun backspaceOverASeparatorRemovesItWhole() {
        assertEquals("tv" to 2, type("tv, ", "tv,"))
        assertEquals("tvremote" to 2, type("tv, remote", "tv,remote", cursor = 3))
    }

    @Test
    fun deletingTheSeparatorCommaRemovesItWhole() {
        assertEquals("tvremote" to 2, type("tv, remote", "tv remote", cursor = 2))
    }

    @Test
    fun cursorStaysInPlaceWhenEditingMidText() {
        // Typing a comma between "tv" and "remote" in "tvremote".
        assertEquals("tv, remote" to 4, type("tvremote", "tv,remote", cursor = 3))
    }

    @Test
    fun lowercaseForAliases() {
        assertEquals("yt, tube" to 8, type("YT,TUB", "YT,TUBE", lowercase = true))
    }

    @Test
    fun storedTextIsFormattedForDisplay() {
        assertEquals("yt, tube", CommaListInput.formatStored("yt,tube"))
        assertEquals("living, room", CommaListInput.formatStored("living room"))
        assertEquals(",,", CommaListInput.formatStored(",,"))
    }
}
