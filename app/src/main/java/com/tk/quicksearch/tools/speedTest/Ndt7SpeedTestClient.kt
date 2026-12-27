package com.tk.quicksearch.tools.speedTest

import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** Measures download and upload speed against the nearest Measurement Lab server using ndt7. */
class Ndt7SpeedTestClient {
    private val client by lazy {
        OkHttpClient
            .Builder()
            .followSslRedirects(false)
            .connectTimeout(HANDSHAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(HANDSHAKE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    /**
     * Runs the download test and then the upload test, reporting progress to [onProgress]. An upload
     * that fails leaves its speed null. Throws [SpeedTestException] when nothing could be measured.
     */
    suspend fun run(onProgress: (SpeedTestProgress) -> Unit): SpeedTestMeasurement {
        for (server in locateServers()) {
            var result = SpeedTestMeasurement(serverLocation = server.location)
            onProgress(SpeedTestProgress(SpeedTestPhase.Connecting, 0f, result))
            measureDownload(server.downloadUrl) { fraction, mbps, latencyMs ->
                result = result.copy(downloadMbps = mbps, latencyMs = latencyMs)
                onProgress(SpeedTestProgress(SpeedTestPhase.Download, fraction / 2, result))
            }
            // A server can refuse a test when it is busy; M-Lab offers several to fall back to.
            if (result.downloadMbps == null) continue

            onProgress(SpeedTestProgress(SpeedTestPhase.Upload, 0.5f, result))
            measureUpload(server.uploadUrl) { fraction, mbps ->
                result = result.copy(uploadMbps = mbps)
                onProgress(SpeedTestProgress(SpeedTestPhase.Upload, 0.5f + fraction / 2, result))
            }
            return result
        }
        throw SpeedTestException(SpeedTestError.Connection)
    }

    private suspend fun locateServers(): List<Ndt7Server> {
        val servers =
            try {
                withCancellableHttp {
                    val connection = (URL(Ndt7Protocol.LOCATE_URL).openConnection() as HttpURLConnection).trackCancellation()
                    try {
                        connection.connectTimeout = HANDSHAKE_TIMEOUT_MS.toInt()
                        connection.readTimeout = HANDSHAKE_TIMEOUT_MS.toInt()
                        connection.setRequestProperty("User-Agent", USER_AGENT)
                        if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                            Ndt7Protocol.parseServers(connection.inputStream.bufferedReader().use { it.readText() })
                        } else {
                            emptyList()
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
            } catch (_: IOException) {
                throw SpeedTestException(SpeedTestError.Connection)
            } catch (_: JSONException) {
                // Likely a captive portal's sign-in page.
                throw SpeedTestException(SpeedTestError.Connection)
            }
        if (servers.isEmpty()) throw SpeedTestException(SpeedTestError.Unavailable)
        return servers
    }

    private suspend fun measureDownload(url: String, onSample: (fraction: Float, mbps: Double, latencyMs: Double?) -> Unit) {
        withSession(url) { session, _ ->
            fun sample() {
                val mbps = session.downloadMbps() ?: return
                onSample(session.fraction(), mbps, session.serverMeasurement?.minRttMicros?.let { it / 1_000.0 })
            }
            // The server ends the test after about ten seconds; the timeout covers one that doesn't.
            withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                while (!session.closed.isCompleted) {
                    delay(SAMPLE_INTERVAL_MS)
                    sample()
                }
            }
            sample()
        }
    }

    private suspend fun measureUpload(url: String, onSample: (fraction: Float, mbps: Double) -> Unit) {
        withSession(url) { session, webSocket ->
            var message = randomMessage(Ndt7Protocol.INITIAL_MESSAGE_BYTES)
            var queuedTotal = 0L
            var nextSampleMs = SAMPLE_INTERVAL_MS

            fun sample() {
                // The server's count is exact; ours also includes bytes still in the socket's buffer.
                val server = session.serverMeasurement
                val mbps =
                    if (server?.bytesReceived != null && server.elapsedMicros != null) {
                        Ndt7Protocol.mbps(server.bytesReceived, server.elapsedMicros)
                    } else {
                        Ndt7Protocol.mbps(queuedTotal - webSocket.queueSize(), session.elapsedMicros())
                    }
                if (mbps != null) onSample(session.fraction(), mbps)
            }

            while (!session.closed.isCompleted) {
                val elapsedMs = session.elapsedMicros() / 1_000
                if (elapsedMs >= TEST_DURATION_MS) break
                if (elapsedMs >= nextSampleMs) {
                    nextSampleMs = elapsedMs + SAMPLE_INTERVAL_MS
                    sample()
                }
                val queued = webSocket.queueSize()
                if (queued >= message.size.toLong() * MAX_QUEUED_MESSAGES) {
                    delay(QUEUE_POLL_MS)
                    continue
                }
                if (!webSocket.send(message)) break
                queuedTotal += message.size
                val nextSize = Ndt7Protocol.nextMessageSize(message.size, queuedTotal - queued)
                if (nextSize != message.size) message = randomMessage(nextSize)
                // Lets cancellation in even when the link drains the queue as fast as it fills.
                yield()
            }
            sample()
            webSocket.close(NORMAL_CLOSURE, null)
            withTimeoutOrNull(CLOSE_TIMEOUT_MS) { session.closed.await() }
        }
    }

    /** Runs [block] on an open connection, or not at all if the server can't be reached. */
    private suspend fun withSession(url: String, block: suspend (Session, WebSocket) -> Unit) {
        val session = Session()
        val request =
            Request
                .Builder()
                .url(url)
                .header("Sec-WebSocket-Protocol", Ndt7Protocol.WEB_SOCKET_PROTOCOL)
                .header("User-Agent", USER_AGENT)
                .build()
        val webSocket = client.newWebSocket(request, session)
        try {
            if (withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) { session.opened.await() } == true) {
                block(session, webSocket)
            }
        } finally {
            // Also stops the transfer at once when the test is cancelled.
            webSocket.cancel()
        }
    }

    /** Collects what one connection receives. Callbacks arrive on OkHttp's reader thread. */
    private class Session : WebSocketListener() {
        val opened = CompletableDeferred<Boolean>()
        val closed = CompletableDeferred<Unit>()

        @Volatile
        var serverMeasurement: Ndt7ServerMeasurement? = null
            private set

        @Volatile
        private var startNanos = 0L

        @Volatile
        private var lastMessageNanos = 0L
        private val bytesReceived = AtomicLong()

        fun elapsedMicros(): Long = (System.nanoTime() - startNanos) / 1_000

        fun fraction(): Float = (elapsedMicros() / 1_000f / TEST_DURATION_MS).coerceIn(0f, 1f)

        fun downloadMbps(): Double? {
            val now = System.nanoTime()
            // Bytes are counted per message, so time is taken from the last one unless data stalled.
            val end = if (now - lastMessageNanos > STALL_NANOS) now else lastMessageNanos
            return Ndt7Protocol.mbps(bytesReceived.get(), (end - startNanos) / 1_000)
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            startNanos = System.nanoTime()
            lastMessageNanos = startNanos
            opened.complete(true)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = count(bytes.size)

        override fun onMessage(webSocket: WebSocket, text: String) {
            count(text.length)
            Ndt7Protocol.parseMeasurement(text)?.let { serverMeasurement = it }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(NORMAL_CLOSURE, null)
            finish()
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = finish()

        /** Servers may drop the connection at the end of a test; what was measured still counts. */
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish()

        private fun count(size: Int) {
            bytesReceived.addAndGet(size.toLong())
            lastMessageNanos = System.nanoTime()
        }

        private fun finish() {
            opened.complete(false)
            closed.complete(Unit)
        }
    }

    private companion object {
        const val USER_AGENT = "QuickSearch/1.0"
        const val HANDSHAKE_TIMEOUT_MS = 10_000L
        const val DOWNLOAD_TIMEOUT_MS = 13_000L
        const val TEST_DURATION_MS = 10_000L
        const val CLOSE_TIMEOUT_MS = 1_000L
        const val SAMPLE_INTERVAL_MS = 250L
        const val QUEUE_POLL_MS = 5L
        const val STALL_NANOS = 1_000_000_000L
        const val MAX_QUEUED_MESSAGES = 4
        const val NORMAL_CLOSURE = 1000

        fun randomMessage(size: Int): ByteString = Random.nextBytes(size).toByteString()
    }
}
