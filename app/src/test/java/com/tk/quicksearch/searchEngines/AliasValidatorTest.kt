package com.tk.quicksearch.searchEngines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AliasValidatorTest {
    @Test
    fun normalizeKeepsEachCommaSeparatedAliasOnce() {
        assertEquals("yt,tube", AliasValidator.normalizeShortcutCodeInput(" YT , tube,,yt, "))
        assertEquals("g", AliasValidator.normalizeShortcutCodeInput("G"))
    }

    @Test
    fun unbrokenCommasAreItselfAnAlias() {
        assertEquals(listOf(","), AliasValidator.splitAliasCodes(" , "))
        assertEquals(listOf(",,"), AliasValidator.splitAliasCodes(",,"))
        assertEquals(",,,", AliasValidator.normalizeShortcutCodeInput(",,,"))
        assertTrue(AliasValidator.isValidGeneralAliasCode(","))
        assertTrue(AliasValidator.isValidGeneralAliasCode(",,"))
        assertTrue(AliasValidator.hasExactAliasConflict(",,", mapOf("google" to ",,")))
        assertFalse(AliasValidator.hasExactAliasConflict(",", mapOf("google" to ",,")))
    }

    @Test
    fun sanitizeKeepsTrailingCommaWhileTyping() {
        assertEquals("yt,", AliasValidator.sanitizeAliasInput("Yt, "))
    }

    @Test
    fun trailingCommaAfterAWordIsJustASeparator() {
        assertTrue(AliasValidator.isValidGeneralAliasCode("a,"))
        assertEquals("a", AliasValidator.normalizeShortcutCodeInput("a,"))
    }

    @Test
    fun exactConflictChecksEveryAliasOnBothSides() {
        val existing = mapOf("google" to "g,gg", "bing" to "b")
        assertTrue(AliasValidator.hasExactAliasConflict("x,gg", existing))
        assertTrue(AliasValidator.hasExactAliasConflict("b", existing))
        assertFalse(AliasValidator.hasExactAliasConflict("x,y", existing))
    }

    @Test
    fun triggerConflictChecksEveryWordOnBothSides() {
        assertTrue(AliasValidator.hasTriggerAliasConflict("x,Café", listOf("mail,cafe")))
        assertFalse(AliasValidator.hasTriggerAliasConflict("x,y", listOf("mail,cafe")))
    }

    @Test
    fun isValidGeneralAliasCodeMatchesSplitAliasCodesEdgeCases() {
        assertFalse(AliasValidator.isValidGeneralAliasCode(""))
        assertFalse(AliasValidator.isValidGeneralAliasCode("   "))
        assertFalse(AliasValidator.isValidGeneralAliasCode(", ,"))
        assertTrue(AliasValidator.isValidGeneralAliasCode(","))
        assertTrue(AliasValidator.isValidGeneralAliasCode(" , "))
        assertTrue(AliasValidator.isValidGeneralAliasCode(",,"))
        assertTrue(AliasValidator.isValidGeneralAliasCode("a,"))
        assertTrue(AliasValidator.isValidGeneralAliasCode("  Café  "))
        assertEquals(emptyList<String>(), AliasValidator.splitAliasCodes(", ,"))
        assertEquals(listOf("café", "tea"), AliasValidator.splitAliasCodes(" Café , tea , CAFÉ "))
    }
}
