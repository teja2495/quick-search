package com.tk.quicksearch.tools.extensions

import org.json.JSONArray
import org.json.JSONObject

/** Blank and JSON null both count as missing. */
internal fun JSONObject.text(key: String): String? =
    if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

internal fun JSONObject.positiveDouble(key: String): Double? =
    if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() && it > 0.0 }

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it).trim() }.filter { it.isNotEmpty() }

/** Joins the parts that exist, e.g. "2008–2013 · Crime, Drama". */
internal fun subtitleOf(vararg parts: String?): String? =
    parts.filterNot { it.isNullOrBlank() }.joinToString(" · ").takeIf { it.isNotEmpty() }

private val HtmlTag = Regex("<[^>]+>")
private val NumericEntity = Regex("&#(\\d{1,7});")

/** Plain text from the light HTML some sources put in descriptions. */
internal fun plainText(html: String): String =
    html
        .replace(HtmlTag, " ")
        .replace(NumericEntity) { match ->
            match.groupValues[1].toInt().takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) }.orEmpty()
        }.replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace(Regex("[ \\t]+"), " ")
        .trim()

private val NonWord = Regex("[^\\p{L}\\p{N}]+")

internal fun matchKey(text: String): String =
    text.lowercase().replace(NonWord, " ").trim().removePrefix("the ")

/**
 * Puts titles equal to [query] first, then titles containing it. Results that match equally well
 * keep the order the source returned them in.
 */
internal fun <T> rankByTitle(
    query: String,
    results: List<T>,
    title: (T) -> String,
): List<T> {
    val key = matchKey(query)
    if (key.isEmpty()) return results
    return results.sortedBy { result ->
        val candidate = matchKey(title(result))
        when {
            candidate == key -> 0
            key in candidate -> 1
            else -> 2
        }
    }
}
