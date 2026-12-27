package com.tk.quicksearch.tools.speedTest

import org.json.JSONException
import org.json.JSONObject

/** A test server from M-Lab's Locate API. Its URLs carry access tokens and are used as given. */
data class Ndt7Server(
    val downloadUrl: String,
    val uploadUrl: String,
    val location: String?,
)

/** The parts of an ndt7 measurement message this app uses. Any of them can be missing. */
data class Ndt7ServerMeasurement(
    val minRttMicros: Long?,
    val bytesReceived: Long?,
    val elapsedMicros: Long?,
)

/**
 * Wire format and arithmetic of ndt7, Measurement Lab's speed test protocol:
 * https://github.com/m-lab/ndt-server/blob/main/spec/ndt7-protocol.md
 */
internal object Ndt7Protocol {
    const val LOCATE_URL = "https://locate.measurementlab.net/v2/nearest/ndt/ndt7"
    const val WEB_SOCKET_PROTOCOL = "net.measurementlab.ndt.v7"
    const val INITIAL_MESSAGE_BYTES = 1 shl 13
    const val MAX_MESSAGE_BYTES = 1 shl 20

    private const val DOWNLOAD_KEY = "wss:///ndt/v7/download"
    private const val UPLOAD_KEY = "wss:///ndt/v7/upload"
    private const val SCALING_FRACTION = 16

    /** Servers nearest first. Throws [JSONException] when [json] is not a Locate response. */
    fun parseServers(json: String): List<Ndt7Server> {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val result = results.optJSONObject(index) ?: return@mapNotNull null
            val urls = result.optJSONObject("urls") ?: return@mapNotNull null
            val location = result.optJSONObject("location")
            Ndt7Server(
                downloadUrl = urls.optString(DOWNLOAD_KEY).takeIf { it.startsWith("wss://") } ?: return@mapNotNull null,
                uploadUrl = urls.optString(UPLOAD_KEY).takeIf { it.startsWith("wss://") } ?: return@mapNotNull null,
                location =
                    listOf(location?.optString("city"), location?.optString("country"))
                        .filterNot { it.isNullOrBlank() }
                        .joinToString(", ")
                        .ifEmpty { null },
            )
        }
    }

    fun parseMeasurement(json: String): Ndt7ServerMeasurement? {
        val tcpInfo =
            try {
                JSONObject(json).optJSONObject("TCPInfo")
            } catch (_: JSONException) {
                null
            } ?: return null
        return Ndt7ServerMeasurement(
            minRttMicros = tcpInfo.positiveLong("MinRTT"),
            bytesReceived = tcpInfo.positiveLong("BytesReceived"),
            elapsedMicros = tcpInfo.positiveLong("ElapsedTime"),
        )
    }

    /** Bits per microsecond is the same as megabits per second. */
    fun mbps(bytes: Long, elapsedMicros: Long): Double? =
        if (bytes <= 0 || elapsedMicros <= 0) null else bytes * 8.0 / elapsedMicros

    /** Upload messages start small for slow links and grow with what has been sent. */
    fun nextMessageSize(current: Int, bytesSent: Long): Int =
        if (current < MAX_MESSAGE_BYTES && current < bytesSent / SCALING_FRACTION) current * 2 else current

    private fun JSONObject.positiveLong(key: String): Long? = optLong(key, 0L).takeIf { it > 0 }
}
