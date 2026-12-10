package com.tk.quicksearch.search.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NicknameUtilsTest {
    @Test
    fun commaSeparatesMultipleNicknames() {
        assertTrue(NicknameUtils.hasMultiple("tv, remote"))
        assertEquals(listOf("tv", "remote"), NicknameUtils.split(" tv , remote,,tv "))
        assertEquals("tv, remote", NicknameUtils.normalizeInput("tv,remote"))
    }

    @Test
    fun onlyCommasIsItselfANickname() {
        assertFalse(NicknameUtils.hasMultiple(" , "))
        assertFalse(NicknameUtils.hasMultiple(",,"))
        assertEquals(listOf(","), NicknameUtils.split(" , "))
        assertEquals(listOf(",,,"), NicknameUtils.split(" ,,, "))
        assertEquals(",,", NicknameUtils.normalizeInput(",,"))
    }

    @Test
    fun commasSplitBySpacesAreJustSeparators() {
        assertTrue(NicknameUtils.hasMultiple(", ,"))
        assertNull(NicknameUtils.normalizeInput(", ,"))
        assertNull(NicknameUtils.normalizeInput("  "))
    }

    @Test
    fun searchTextReplacesCommaSeparatorsWithSpaces() {
        assertEquals("tv", NicknameUtils.searchText("tv"))
        assertEquals("tv", NicknameUtils.searchText(" tv "))
        assertEquals("tv remote", NicknameUtils.searchText(" tv , remote , tv "))
        assertEquals(",", NicknameUtils.searchText(" , "))
        assertNull(NicknameUtils.searchText(", ,"))
        assertNull(NicknameUtils.searchText("   "))
        assertNull(NicknameUtils.searchText(null))
    }
}
