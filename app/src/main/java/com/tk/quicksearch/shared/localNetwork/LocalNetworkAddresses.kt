package com.tk.quicksearch.shared.localNetwork

import java.util.Locale

/** Recognizes addresses that Android 17 guards behind [LocalNetworkAccess]. */
internal object LocalNetworkAddresses {
    private const val BLOCKED_ERROR = "ERR_LOCAL_NETWORK_PERMISSION_MISSING"
    private val LocalSuffixes = listOf(".local", ".lan", ".home.arpa")

    /** True for the WebView error of a host that only turned out to be local once it resolved. */
    fun isBlockedError(description: CharSequence?): Boolean = description?.contains(BLOCKED_ERROR) == true

    /** Loopback isn't local network: Android doesn't restrict it. */
    fun isLocalHost(host: String): Boolean {
        val name = host.lowercase(Locale.ROOT).removeSurrounding("[", "]").trimEnd('.')
        if (name.isEmpty() || name == "localhost") return false
        if (':' in name) return isLocalIpv6(name)
        val octets = name.split('.').map { it.toIntOrNull() }
        if (octets.size == 4 && octets.all { it != null && it in 0..255 }) {
            return isLocalIpv4(octets[0]!!, octets[1]!!)
        }
        // A name without a dot ("homeassistant") only resolves on the local network.
        return '.' !in name || LocalSuffixes.any(name::endsWith)
    }

    private fun isLocalIpv4(
        first: Int,
        second: Int,
    ): Boolean =
        first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254)

    /** Unique local (fc00::/7) and link-local (fe80::/10) addresses. */
    private fun isLocalIpv6(address: String): Boolean {
        val firstGroup = address.substringBefore(':').toIntOrNull(16) ?: return false
        return firstGroup and 0xfe00 == 0xfc00 || firstGroup and 0xffc0 == 0xfe80
    }
}
