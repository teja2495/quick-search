package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEndpointTest {
    @Test
    fun rejectsInsecureOrAmbiguousEndpointsBeforeOpeningAConnection() {
        listOf(
            "http://example.org/v1",
            "http://127.0.0.1:8080",
            "http://192.168.1.100",
            "https:///v1",
            "https://user@example.org",
            "https://example.org?host=other",
            "https://example.org/#fragment",
            "file:///v1",
        ).forEach { base ->
            assertFalse(base, isAllowedAiEndpoint(base, allowHttp = false))
            for (path in listOf("models", "chat/completions")) {
                assertTrue(base, runCatching { aiRequestUrl(base, path, allowHttp = false) }.exceptionOrNull() is IllegalArgumentException)
            }
        }
    }

    @Test
    fun allowsHttpOnlyWhereTheBuildDoes() {
        val base = "http://192.168.1.100:11434/v1"
        assertFalse(isAllowedAiEndpoint(base, allowHttp = false))
        assertTrue(isAllowedAiEndpoint(base, allowHttp = true))
        assertEquals("$base/models", aiRequestUrl(base, "models", allowHttp = true).toString())
        listOf("http:///v1", "http://user@example.org", "ftp://example.org", "example.org/v1").forEach {
            assertFalse(it, isAllowedAiEndpoint(it, allowHttp = true))
        }
    }

    @Test
    fun preservesLocalHttpsPortAndPath() {
        assertEquals(
            "https://server.local:8443/api/v1/chat/completions",
            aiRequestUrl(" https://server.local:8443/api/v1/ ", "chat/completions").toString(),
        )
    }
}
