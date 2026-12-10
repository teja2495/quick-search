package com.tk.quicksearch.search.data.bookmarks

import java.net.URI
import java.util.Locale

/** URL helpers shared by bookmark editing, import, and search. Pure Kotlin so they can be unit tested. */
object BookmarkUrls {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostLikeRegex = Regex("^[^\\s/?#]+\\.[^\\s/?#]{2,}([/?#].*)?$")

    /**
     * Returns a browsable http(s) URL for what the user typed, adding https:// when the scheme is
     * missing, or null when it is not a web address.
     */
    fun normalize(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme =
            when {
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                // Another scheme (mailto:, javascript:, ftp://, ...) is not a website. "host:8080" is.
                hasNonPortScheme(trimmed) -> return null
                hostLikeRegex.matches(trimmed) -> "https://$trimmed"
                else -> return null
            }
        val host = hostOf(withScheme) ?: return null
        return if (host.isBlank()) null else withScheme
    }

    private fun hasNonPortScheme(text: String): Boolean {
        val match = schemeRegex.find(text) ?: return false
        return text.getOrNull(match.range.last + 1)?.isDigit() != true
    }

    fun isWebUrl(url: String): Boolean =
        (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) &&
            hostOf(url) != null

    fun hostOf(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        fastHostOf(trimmed)?.let { return it }
        return runCatching { URI(trimmed).host }
            .getOrNull()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * Fast path for standard ASCII http(s) URLs with DNS hostnames, avoiding [URI] allocation on
     * every bookmark index entry and Top Matches keystroke. Falls back to [URI] for anything
     * unusual (userinfo, IPv4/IPv6, percent-escapes, non-ASCII, or syntax edge cases).
     */
    private fun fastHostOf(trimmed: String): String? {
        val len = trimmed.length
        val hostStart =
            when {
                trimmed.regionMatches(0, "https://", 0, 8, ignoreCase = true) -> 8
                trimmed.regionMatches(0, "http://", 0, 7, ignoreCase = true) -> 7
                else -> return null
            }
        var authorityEnd = hostStart
        while (authorityEnd < len) {
            val ch = trimmed[authorityEnd]
            if (ch == '/' || ch == '?' || ch == '#') break
            authorityEnd++
        }
        if (authorityEnd == hostStart) return null

        var hostEnd = authorityEnd
        var colonIndex = -1
        for (i in hostStart until authorityEnd) {
            if (trimmed[i] == ':') {
                if (colonIndex >= 0) return null
                colonIndex = i
            }
        }
        if (colonIndex >= 0) {
            hostEnd = colonIndex
            val portDigits = authorityEnd - (colonIndex + 1)
            if (portDigits > 5) return null
            for (i in colonIndex + 1 until authorityEnd) {
                if (trimmed[i] !in '0'..'9') return null
            }
        }
        if (hostEnd == hostStart) return null

        // Validate DNS hostname labels matching RFC 2396 (no empty labels, no leading/trailing '-',
        // and final non-empty label starts with an ASCII letter so IPv4/numeric TLDs fall back).
        var labelStart = hostStart
        var topLabelStart = hostStart
        var hasUpper = false
        for (i in hostStart until hostEnd) {
            val ch = trimmed[i]
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> Unit
                ch in 'A'..'Z' -> hasUpper = true
                ch == '-' -> {
                    if (i == labelStart || i == hostEnd - 1) return null
                }
                ch == '.' -> {
                    if (i == labelStart || trimmed[i - 1] == '-') return null
                    if (i + 1 < hostEnd) {
                        topLabelStart = i + 1
                    }
                    labelStart = i + 1
                }
                else -> return null
            }
        }
        val topFirst = trimmed[topLabelStart]
        if (topFirst !in 'a'..'z' && topFirst !in 'A'..'Z') return null

        // Verify the remainder has only unconditionally valid RFC 2396 URI characters.
        var seenHash = false
        for (i in authorityEnd until len) {
            val ch = trimmed[i]
            if (ch == '#') {
                if (seenHash) return null
                seenHash = true
            } else if (!isSafeUriRemainderChar(ch)) {
                return null
            }
        }

        if (!hasUpper) return trimmed.substring(hostStart, hostEnd)
        val chars = CharArray(hostEnd - hostStart)
        for (i in chars.indices) {
            val ch = trimmed[hostStart + i]
            chars[i] = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
        }
        return String(chars)
    }

    private fun isSafeUriRemainderChar(ch: Char): Boolean =
        ch in 'a'..'z' ||
            ch in 'A'..'Z' ||
            ch in '0'..'9' ||
            when (ch) {
                '-', '.', '_', '~', ':', '/', '?', '@', '!', '$', '&', '\'', '(', ')', '*', '+', ',', ';', '=' -> true
                else -> false
            }

    /** Host without a leading "www.", for display and matching. */
    fun displayHost(url: String): String =
        hostOf(url)?.removePrefix("www.") ?: url.trim()

    /** Key that treats the same page with and without a trailing slash, "www." or http(s) as one. */
    fun dedupeKey(url: String): String {
        val trimmed = url.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed.lowercase(Locale.ROOT)
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return trimmed.lowercase(Locale.ROOT)
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$host$port$path$query"
    }

    /** "https://host" for [url], or null when it has no host. */
    fun originOf(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$port"
    }
}
