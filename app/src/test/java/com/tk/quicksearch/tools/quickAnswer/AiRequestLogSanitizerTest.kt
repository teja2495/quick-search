package com.tk.quicksearch.tools.quickAnswer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRequestLogSanitizerTest {
    @Test
    fun removesNotificationTextWithPlainOrEscapedClosingTag() {
        listOf("</notifications>", "<\\/notifications>").forEach { close ->
            val payload = """{"system":"between <notifications> tags.","query":"<notifications>\nText: Example message$close"}"""

            val logged = redactApiKeyForLogging(payload, "test-key")

            assertFalse(logged, logged.contains("Example message"))
            assertTrue(logged, logged.endsWith("\"}"))
        }
    }

    @Test
    fun leavesOtherRequestsAloneExceptForTheKey() {
        val payload = """{"query":"weather today"}"""

        assertEquals(payload, redactApiKeyForLogging(payload, "test-key"))
        assertFalse(redactApiKeyForLogging("$payload test-key", "test-key").contains("test-key"))
    }
}
