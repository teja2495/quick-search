package com.tk.quicksearch.tools.extensions

import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal class ExtensionHttpException(
    val statusCode: Int,
) : IOException("HTTP $statusCode") {
    /** GitHub answers 403 as well as 429 when its hourly or per-minute limit is used up. */
    val isRateLimited: Boolean get() = statusCode == 429 || statusCode == 403
}

internal object ExtensionHttp {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val MAX_RESPONSE_BYTES = 6 * 1024 * 1024
    private const val USER_AGENT = "QuickSearch/1.0"

    suspend fun getText(url: String): String = getBytes(url).toString(Charsets.UTF_8)

    suspend fun getBytes(url: String): ByteArray =
        withCancellableHttp {
            val connection = (URL(url).openConnection() as HttpURLConnection).trackCancellation()
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.setRequestProperty("User-Agent", USER_AGENT)
                val code = connection.responseCode
                if (code !in 200..299) throw ExtensionHttpException(code)
                connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (output.size() + read > MAX_RESPONSE_BYTES) throw IOException("Response too large")
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
            } finally {
                connection.disconnect()
            }
        }

    /** Percent-encodes [value] so it works both in a path and in a query string. */
    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
