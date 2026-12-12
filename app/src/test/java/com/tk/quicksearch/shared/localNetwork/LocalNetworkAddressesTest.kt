package com.tk.quicksearch.shared.localNetwork

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkAddressesTest {
    @Test
    fun `local hosts are recognized`() {
        listOf(
            "192.168.1.20",
            "10.0.0.5",
            "172.16.0.1",
            "172.31.255.254",
            "169.254.1.1",
            "homeassistant",
            "HomeAssistant.local",
            "homeassistant.local.",
            "nas.lan",
            "nas.home.arpa",
            "[fd12:3456::1]",
            "[fe80::1]",
        ).forEach { assertTrue(it, LocalNetworkAddresses.isLocalHost(it)) }
    }

    @Test
    fun `public and loopback hosts are not local`() {
        listOf(
            "",
            "google.com",
            "local.example.com",
            "10.example.com",
            "8.8.8.8",
            "172.15.0.1",
            "172.32.0.1",
            "192.169.1.1",
            "localhost",
            "127.0.0.1",
            "[::1]",
            "[2001:4860:4860::8888]",
        ).forEach { assertFalse(it, LocalNetworkAddresses.isLocalHost(it)) }
    }

    @Test
    fun `only the local network error counts as blocked`() {
        assertTrue(LocalNetworkAddresses.isBlockedError("net::ERR_LOCAL_NETWORK_PERMISSION_MISSING"))
        assertFalse(LocalNetworkAddresses.isBlockedError("net::ERR_CONNECTION_REFUSED"))
        assertFalse(LocalNetworkAddresses.isBlockedError(null))
    }
}
