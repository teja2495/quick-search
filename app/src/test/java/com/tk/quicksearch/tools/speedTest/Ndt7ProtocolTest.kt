package com.tk.quicksearch.tools.speedTest

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Ndt7ProtocolTest {
    @Test
    fun parsesServersInOrderAndSkipsIncompleteOnes() {
        val servers =
            Ndt7Protocol.parseServers(
                """
                {"results":[
                  {"location":{"city":"Paris","country":"FR"},"urls":{
                    "wss:///ndt/v7/download":"wss://a/download?token=1","wss:///ndt/v7/upload":"wss://a/upload?token=2"}},
                  {"urls":{"wss:///ndt/v7/download":"wss://b/download"}},
                  {"urls":{"wss:///ndt/v7/download":"ws://a/down","wss:///ndt/v7/upload":"wss://a/up"}},
                  {"urls":{"wss:///ndt/v7/download":"wss://b/down","wss:///ndt/v7/upload":"ws://b/up"}},
                  {"urls":{"wss:///ndt/v7/download":"wss://c/download","wss:///ndt/v7/upload":"wss://c/upload"}}
                ]}
                """,
            )

        assertEquals(
            listOf(
                Ndt7Server("wss://a/download?token=1", "wss://a/upload?token=2", "Paris, FR"),
                Ndt7Server("wss://c/download", "wss://c/upload", null),
            ),
            servers,
        )
    }

    @Test
    fun missingResultsMeanNoServersAndHtmlIsRejected() {
        assertTrue(Ndt7Protocol.parseServers("""{"error":{"status":429}}""").isEmpty())
        assertThrows(JSONException::class.java) { Ndt7Protocol.parseServers("<html></html>") }
    }

    @Test
    fun parsesServerMeasurements() {
        assertEquals(
            Ndt7ServerMeasurement(minRttMicros = 12_500, bytesReceived = 1_000, elapsedMicros = 80),
            Ndt7Protocol.parseMeasurement("""{"TCPInfo":{"MinRTT":12500,"BytesReceived":1000,"ElapsedTime":80}}"""),
        )
        assertEquals(
            Ndt7ServerMeasurement(minRttMicros = 5, bytesReceived = null, elapsedMicros = null),
            Ndt7Protocol.parseMeasurement("""{"TCPInfo":{"MinRTT":5,"BytesReceived":0}}"""),
        )
        assertNull(Ndt7Protocol.parseMeasurement("""{"AppInfo":{}}"""))
        assertNull(Ndt7Protocol.parseMeasurement("not json"))
    }

    @Test
    fun convertsBytesToMegabitsPerSecond() {
        assertEquals(100.0, Ndt7Protocol.mbps(bytes = 125_000_000, elapsedMicros = 10_000_000)!!, 0.001)
        assertNull(Ndt7Protocol.mbps(bytes = 0, elapsedMicros = 10))
        assertNull(Ndt7Protocol.mbps(bytes = 10, elapsedMicros = 0))
    }

    @Test
    fun messagesGrowWithBytesSentUpToTheLimit() {
        val initial = Ndt7Protocol.INITIAL_MESSAGE_BYTES
        assertEquals(initial, Ndt7Protocol.nextMessageSize(initial, bytesSent = initial * 16L))
        assertEquals(initial * 2, Ndt7Protocol.nextMessageSize(initial, bytesSent = initial * 17L))
        val max = Ndt7Protocol.MAX_MESSAGE_BYTES
        assertEquals(max, Ndt7Protocol.nextMessageSize(max, bytesSent = Long.MAX_VALUE))
    }
}
