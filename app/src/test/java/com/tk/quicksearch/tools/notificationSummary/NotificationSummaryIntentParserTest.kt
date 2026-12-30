package com.tk.quicksearch.tools.notificationSummary

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSummaryIntentParserTest {
    @Test
    fun matchesSummaryPhrasesInAnyCaseAndSpacing() {
        listOf(
            "Notification summary",
            " notification   SUMMARY ",
            "notifications summary",
            "Summarize notifications",
            "summarise my notifications",
        ).forEach { assertTrue(it, NotificationSummaryIntentParser.matches(it)) }
    }

    @Test
    fun ignoresOtherQueries() {
        listOf("", "notification", "notifications", "summary", "notification summary app", "notification settings")
            .forEach { assertFalse(it, NotificationSummaryIntentParser.matches(it)) }
    }
}
