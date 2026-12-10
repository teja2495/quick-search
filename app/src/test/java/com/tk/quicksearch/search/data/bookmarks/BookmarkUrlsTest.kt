package com.tk.quicksearch.search.data.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarkUrlsTest {
    @Test
    fun normalize_addsHttpsToBareHosts() {
        assertEquals("https://example.com", BookmarkUrls.normalize("example.com"))
        assertEquals("https://example.com/path?q=1", BookmarkUrls.normalize("  example.com/path?q=1 "))
        assertEquals("https://localhost.dev:8080", BookmarkUrls.normalize("localhost.dev:8080"))
    }

    @Test
    fun normalize_keepsHttpAndHttps() {
        assertEquals("http://example.com", BookmarkUrls.normalize("http://example.com"))
        assertEquals("HTTPS://Example.com", BookmarkUrls.normalize("HTTPS://Example.com"))
    }

    @Test
    fun normalize_rejectsNonWebInput() {
        assertNull(BookmarkUrls.normalize(""))
        assertNull(BookmarkUrls.normalize("not a url"))
        assertNull(BookmarkUrls.normalize("mailto:me@example.com"))
        assertNull(BookmarkUrls.normalize("javascript:alert(1)"))
        assertNull(BookmarkUrls.normalize("ftp://example.com"))
        assertNull(BookmarkUrls.normalize("hello"))
    }

    @Test
    fun displayHost_dropsWww() {
        assertEquals("example.com", BookmarkUrls.displayHost("https://www.Example.com/a"))
    }

    @Test
    fun dedupeKey_ignoresSchemeWwwAndTrailingSlash() {
        val key = BookmarkUrls.dedupeKey("https://www.example.com/docs/")
        assertEquals(key, BookmarkUrls.dedupeKey("http://example.com/docs"))
        assertEquals("example.com/docs?x=1", BookmarkUrls.dedupeKey("https://example.com/docs/?x=1"))
    }

    @Test
    fun originOf_returnsSchemeHostAndPort() {
        assertEquals("https://example.com:8443", BookmarkUrls.originOf("https://example.com:8443/a/b"))
        assertNull(BookmarkUrls.originOf("example"))
    }

    @Test
    fun hostOf_matchesJavaUriAcrossStandardAndEdgeUrls() {
        val urls =
            listOf(
                "",
                "   ",
                "https://example.com",
                "http://Example.COM/path?a=1&b=2#frag",
                "  HTTPS://WWW.GitHub.com:443/user/repo-1_2~3  ",
                "https://sub-1.domain-2.co.uk/docs/index.html",
                "https://localhost:8080/test",
                "https://example.com:/empty-port",
                "https://example.com./trailing-dot",
                "https://127.0.0.1:8080/local",
                "https://123.456/invalid-ipv4",
                "https://[::1]:8080/ipv6",
                "https://user:pass@Example.com/auth",
                "https://example.com/a%20b?q=%2F",
                "https://example.com/bad%ZZescape",
                "https://example.com/path#first#second",
                "https://example.com/has space",
                "https://example.com/[bracket]",
                "https://-bad.example.com",
                "https://bad-.example.com",
                "https://bad..example.com",
                "https://bad_host.example.com",
                "https://example.123/numeric-tld",
                "https://example.com:99999999999/overflow-port",
                "https://example.com:abc/bad-port",
                "https:///empty-host",
                "ftp://example.com/file",
                "mailto:user@example.com",
                "https://münchen.de/path",
                "not a url",
            )

        for (url in urls) {
            val expected =
                runCatching { java.net.URI(url.trim()).host }
                    .getOrNull()
                    ?.lowercase(java.util.Locale.ROOT)
                    ?.takeIf { it.isNotBlank() }
            assertEquals("hostOf($url)", expected, BookmarkUrls.hostOf(url))
        }
    }
}
