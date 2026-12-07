package com.tk.quicksearch.tools.aiSearch

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/** Sends recorded speech (16-bit mono WAV) to the chosen provider and returns the text heard. */
object VoiceTranscriptionClient {
    private const val OPENAI_URL = "https://api.openai.com/v1/audio/transcriptions"
    private const val GROQ_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val GEMINI_PROMPT =
        "Transcribe this audio word for word. Reply with only the transcript, with no quotes, " +
            "labels, or commentary. If nothing is said, reply with an empty message."
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /**
     * Cancelling the calling coroutine disconnects the request. [languageCode] is an ISO-639-1
     * hint ("es"); null lets the model detect the language.
     */
    suspend fun transcribe(
        providerId: AiSearchLlmProviderId,
        modelId: String,
        apiKey: String,
        wavAudio: ByteArray,
        languageCode: String?,
    ): Result<String> =
        withCancellableHttp {
            try {
                val text = when (providerId) {
                    AiSearchLlmProviderId.OPENAI ->
                        transcribeOpenAiCompatible(OPENAI_URL, modelId, apiKey, wavAudio, languageCode)
                    AiSearchLlmProviderId.GROQ ->
                        transcribeOpenAiCompatible(GROQ_URL, modelId, apiKey, wavAudio, languageCode)
                    AiSearchLlmProviderId.GEMINI -> transcribeGemini(modelId, apiKey, wavAudio)
                    else -> throw IOException("Voice typing isn't supported for ${providerId.storageValue}")
                }
                Result.success(text.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun transcribeOpenAiCompatible(
        endpoint: String,
        modelId: String,
        apiKey: String,
        wavAudio: ByteArray,
        languageCode: String?,
    ): String {
        val boundary = "QuickSearch-${UUID.randomUUID()}"
        val body =
            ByteArrayOutputStream(wavAudio.size + 1024).apply {
                writeField(boundary, "model", modelId)
                writeField(boundary, "response_format", "json")
                languageCode?.let { writeField(boundary, "language", it) }
                write(
                    (
                        "--$boundary\r\n" +
                            "Content-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n" +
                            "Content-Type: audio/wav\r\n\r\n"
                    ).toByteArray(),
                )
                write(wavAudio)
                write("\r\n--$boundary--\r\n".toByteArray())
            }.toByteArray()
        val raw =
            post(
                url = endpoint,
                contentType = "multipart/form-data; boundary=$boundary",
                body = body,
                headers = mapOf("Authorization" to "Bearer $apiKey"),
            )
        return JSONObject(raw).optString("text")
    }

    private fun transcribeGemini(
        modelId: String,
        apiKey: String,
        wavAudio: ByteArray,
    ): String {
        val audioPart =
            JSONObject().put(
                "inline_data",
                JSONObject()
                    .put("mime_type", "audio/wav")
                    .put("data", Base64.encodeToString(wavAudio, Base64.NO_WRAP)),
            )
        val payload =
            JSONObject().put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", GEMINI_PROMPT)).put(audioPart),
                    ),
                ),
            )
        val raw =
            post(
                url = "$GEMINI_BASE_URL/${modelId.trim()}:generateContent",
                contentType = "application/json",
                body = payload.toString().toByteArray(Charsets.UTF_8),
                headers = mapOf("x-goog-api-key" to apiKey),
            )
        val parts =
            JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return ""
        return (0 until parts.length())
            .mapNotNull { parts.optJSONObject(it) }
            .filterNot { it.optBoolean("thought", false) }
            .joinToString("") { it.optString("text") }
    }

    private fun post(
        url: String,
        contentType: String,
        body: ByteArray,
        headers: Map<String, String>,
    ): String {
        val connection =
            (URL(url).openConnection() as HttpURLConnection).trackCancellation().apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", contentType)
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
                setFixedLengthStreamingMode(body.size)
            }
        try {
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("Transcription failed with HTTP $code")
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun ByteArrayOutputStream.writeField(
        boundary: String,
        name: String,
        value: String,
    ) {
        write(
            (
                "--$boundary\r\n" +
                    "Content-Disposition: form-data; name=\"$name\"\r\n\r\n" +
                    "$value\r\n"
            ).toByteArray(),
        )
    }
}
