package com.tk.quicksearch.searchEngines

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.util.Base64
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.CustomSearchEngine
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.net.ssl.HttpsURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

const val CUSTOM_QUERY_PLACEHOLDER = "{{query}}"
const val CUSTOM_ID_PREFIX = "custom:"

/** Corner of a picked icon image or downloaded engine favicon, relative to its shorter side. Matches `AppShapes.faviconScaled`. */
private const val ICON_CORNER_FRACTION = 0.2f

sealed class CustomSearchTemplateValidation {
    data class Valid(
        val normalizedTemplate: String,
    ) : CustomSearchTemplateValidation()

    data class Invalid(
        val reason: Reason,
    ) : CustomSearchTemplateValidation()

    enum class Reason {
        EMPTY,
        MISSING_QUERY_PLACEHOLDER,
        MULTIPLE_QUERY_PLACEHOLDERS,
    }
}

fun validateCustomSearchTemplate(input: String): CustomSearchTemplateValidation {
    val candidate = input.trim()
    if (candidate.isEmpty()) {
        return CustomSearchTemplateValidation.Invalid(CustomSearchTemplateValidation.Reason.EMPTY)
    }

    val occurrences =
        "(\\{\\{query\\}\\})".toRegex(RegexOption.IGNORE_CASE).findAll(candidate).count()
    if (occurrences == 0) {
        return CustomSearchTemplateValidation.Invalid(
            CustomSearchTemplateValidation.Reason.MISSING_QUERY_PLACEHOLDER,
        )
    }
    if (occurrences > 1) {
        return CustomSearchTemplateValidation.Invalid(
            CustomSearchTemplateValidation.Reason.MULTIPLE_QUERY_PLACEHOLDERS,
        )
    }

    val normalizedTemplate =
        candidate.replace(
            "(\\{\\{query\\}\\})".toRegex(RegexOption.IGNORE_CASE),
            CUSTOM_QUERY_PLACEHOLDER,
        )
    return CustomSearchTemplateValidation.Valid(normalizedTemplate)
}

fun buildCustomSearchUrl(
    query: String,
    urlTemplate: String,
): String {
    val trimmedQuery = query.trim()
    if (trimmedQuery.isBlank()) {
        val parts = urlTemplate.split("?", limit = 2)
        if (parts.size == 1) {
            return parts[0].replace(CUSTOM_QUERY_PLACEHOLDER, "")
        }

        val baseUrl = parts[0].replace(CUSTOM_QUERY_PLACEHOLDER, "")
        val queryString = parts[1]
        val params =
            queryString
                .split("&")
                .filter { !it.contains(CUSTOM_QUERY_PLACEHOLDER) && it.isNotBlank() }

        return if (params.isEmpty()) {
            baseUrl
        } else {
            "$baseUrl?${params.joinToString("&")}"
        }
    }

    return urlTemplate.replace(CUSTOM_QUERY_PLACEHOLDER, Uri.encode(trimmedQuery))
}

fun createCustomSearchEngine(
    context: Context,
    name: String?,
    normalizedTemplate: String,
    faviconBase64: String?,
): CustomSearchEngine? {
    val validated = validateCustomSearchTemplate(normalizedTemplate)
    if (validated !is CustomSearchTemplateValidation.Valid) {
        return null
    }

    val inferredName = inferCustomSearchEngineName(validated.normalizedTemplate) ?: context.getString(R.string.search_engine_custom)
    val resolvedName = name?.trim().takeUnless { it.isNullOrBlank() } ?: inferredName
    val id = "custom_${sha256Hex(validated.normalizedTemplate).take(12)}"

    return CustomSearchEngine(
        id = id,
        name = resolvedName,
        urlTemplate = validated.normalizedTemplate,
        faviconBase64 = faviconBase64,
    )
}

fun inferCustomSearchEngineName(normalizedTemplate: String): String? {
    val validated = validateCustomSearchTemplate(normalizedTemplate)
    if (validated !is CustomSearchTemplateValidation.Valid) {
        return null
    }

    val host = extractHostForTemplate(validated.normalizedTemplate) ?: return null
    return formatHostNameForDisplay(host)
}

fun fetchFaviconAsBase64(normalizedTemplate: String): String? {
    val validated = validateCustomSearchTemplate(normalizedTemplate)
    if (validated !is CustomSearchTemplateValidation.Valid) {
        return null
    }

    val updatedHost = extractHostForTemplate(validated.normalizedTemplate) ?: return null
    val googleFaviconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$updatedHost"
    val googleBytes = downloadImageBytes(googleFaviconUrl)
    if (googleBytes != null) {
        val normalizedBytes = normalizeImage(googleBytes, roundCorners = true)
        if (normalizedBytes != null) {
            return Base64.encodeToString(normalizedBytes, Base64.NO_WRAP)
        }
    }

    return null
}

internal fun downloadImageBytes(url: String): ByteArray? {
    val connection = (URL(url).openConnection() as? HttpsURLConnection) ?: return null
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.instanceFollowRedirects = false
    connection.requestMethod = "GET"
    connection.setRequestProperty("User-Agent", "QuickSearch/1.0")

    return try {
        val responseCode = connection.responseCode
        if (responseCode !in 200..299) {
            null
        } else {
            val contentType = connection.contentType.orEmpty().lowercase(Locale.getDefault())
            if (contentType.isNotEmpty() &&
                !contentType.startsWith("image/") &&
                contentType != "application/octet-stream"
            ) {
                null
            } else {
                connection.inputStream.use { input ->
                    val bytes = input.readBytesUpTo(maxBytes = 200 * 1024)
                    if (bytes.isEmpty()) {
                        null
                    } else {
                        bytes
                    }
                }
            }
        }
    } catch (e: Exception) {
        null
    } finally {
        connection.disconnect()
    }
}

internal fun normalizeImage(
    input: ByteArray,
    maxSizePx: Int? = null,
    roundCorners: Boolean = false,
): ByteArray? {
    val decoded =
        if (maxSizePx != null) {
            // Decode bounds first to compute an efficient inSampleSize.
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(input, 0, input.size, boundsOpts)
            val larger = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
            val sampleSize = Integer.highestOneBit(larger / maxSizePx).coerceAtLeast(1)

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val sampled =
                BitmapFactory.decodeByteArray(input, 0, input.size, decodeOpts)
                    ?: return null

            // Precise scale-down if still over the limit after inSampleSize.
            val scale = maxSizePx.toFloat() / maxOf(sampled.width, sampled.height).coerceAtLeast(1)
            if (scale < 1f) {
                val scaled =
                    Bitmap.createScaledBitmap(
                        sampled,
                        (sampled.width * scale).toInt().coerceAtLeast(1),
                        (sampled.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                sampled.recycle()
                scaled
            } else {
                sampled
            }
        } else {
            BitmapFactory.decodeByteArray(input, 0, input.size) ?: return null
        }
    val bitmap = if (roundCorners) decoded.withRoundedCorners().also { decoded.recycle() } else decoded

    return ByteArrayOutputStream().use { out ->
        val compressed = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        if (!compressed) {
            null
        } else {
            out.toByteArray()
        }
    }
}

private fun Bitmap.withRoundedCorners(): Bitmap {
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(this@withRoundedCorners, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
    val radius = minOf(width, height) * ICON_CORNER_FRACTION
    Canvas(output).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
    return output
}

/** Loads an image the user picked as an icon, with its corners rounded. */
fun loadCustomIconAsBase64(
    context: Context,
    uri: Uri,
    maxSizePx: Int? = null,
): String? {
    val bytes =
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytesUpTo(maxBytes = 2 * 1024 * 1024)
            }
        }.getOrNull()
            ?: return null

    val normalizedBytes = normalizeImage(bytes, maxSizePx, roundCorners = true) ?: return null

    return Base64.encodeToString(normalizedBytes, Base64.NO_WRAP)
}

internal fun InputStream.readBytesUpTo(maxBytes: Int): ByteArray {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0

    while (true) {
        val read = read(chunk)
        if (read <= 0) break
        total += read
        if (total > maxBytes) break
        buffer.write(chunk, 0, read)
    }

    return buffer.toByteArray()
}

private fun sha256Hex(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
    return bytes.joinToString(separator = "") { byte -> "%02x".format(byte) }
}

private fun extractHostForTemplate(template: String): String? {
    val candidate = template.replace(CUSTOM_QUERY_PLACEHOLDER, "test")
    val parsedUri = Uri.parse(candidate)
    val scheme = parsedUri.scheme?.lowercase(Locale.getDefault())
    if (!scheme.isNullOrBlank() && scheme != "http" && scheme != "https") {
        return scheme.removePrefix("www.")
    }
    if (!parsedUri.host.isNullOrBlank()) {
        return parsedUri.host?.removePrefix("www.")
    }

    return Uri.parse("https://$candidate").host?.removePrefix("www.")
}

private fun formatHostNameForDisplay(host: String): String {
    val primary = host.substringBefore(".").ifBlank { host }
    return primary
        .replace("-", " ")
        .split(" ")
        .filter { it.isNotBlank() }
        .joinToString(" ") { part ->
            part.replaceFirstChar { first ->
                if (first.isLowerCase()) first.titlecase(Locale.getDefault()) else first.toString()
            }
        }.ifBlank { host }
}
