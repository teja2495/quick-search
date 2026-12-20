package com.tk.quicksearch.search.pm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PMSessionTest {
    @Test
    fun expiryInvalidatesPendingResultsEvenAfterAnotherUnlock() {
        val session = PMSession()
        val first = session.generation
        val key = byteArrayOf(1, 2, 3)
        session.start(key, 60_000)
        assertFalse(session.expired(59_999))
        assertTrue(session.expired(60_000))
        session.lock()
        assertNull(session.key)
        assertArrayEquals(ByteArray(3), key)
        session.start(byteArrayOf(4), 120_000)
        assertNotEquals(first, session.generation)
    }

    @Test
    fun lockingDuringAuthenticationInvalidatesTheAttempt() {
        val session = PMSession()
        val pending = session.generation
        session.lock()
        assertNotEquals(pending, session.generation)
    }

    @Test
    fun deletionInvalidatesOldIndexesEvenAfterResync() {
        assertFalse(PMVaultState(true, "").invalidates(""))
        assertTrue(PMVaultState(false, "").invalidates(""))
        assertTrue(PMVaultState(false, "new").invalidates(null))
        assertTrue(PMVaultState(true, "new").invalidates(""))
        assertFalse(PMVaultState(true, "new").invalidates("new"))
    }
}
