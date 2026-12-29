package com.tk.quicksearch.tools.placeFinder

import com.tk.quicksearch.tools.quickAnswer.LlmResponseText
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private const val MAX_RATING = 5.0
private const val MIN_PHONE_DIGITS = 3

private val FirstNumber = Regex("""\d+(?:[.,]\d+)?""")
private val MarkdownLink = Regex("""\[([^\]]+)]\([^)]*\)""")
private val CitationMarker = Regex("""\s*(?:\[\d+(?:\s*,\s*\d+)*]|【[^】]*】|\[cite:[^\]]*])""")
private val PhoneExtension = Regex("""(?:ext\.?|x|#|,|;|/).*$""", RegexOption.IGNORE_CASE)
private val WebUrl = Regex("""https?://[^\s<>"')\]]+""", RegexOption.IGNORE_CASE)
private val BareDomain = Regex("""(?:[a-z0-9-]+\.)+[a-z]{2,}(?:/\S*)?""", RegexOption.IGNORE_CASE)
private val HoursRange = Regex("""(\d{1,2}):(\d{2})\s*[-–—]\s*(\d{1,2}):(\d{2})""")
private val DateAndTime = Regex("""(\d{4}-\d{2}-\d{2})[T\s]+(\d{2}:\d{2})""")
private const val CLOSED = "closed"
private const val MINUTES_PER_DAY = 24 * 60
private val MissingValues = setOf("null", "none", "n/a", "unknown", "not available")

/** Reads the model's JSON answer. Null when it isn't JSON or no place was found. */
internal fun parsePlaceDetails(
    raw: String,
    today: LocalDate = LocalDate.now(),
): PlaceDetails? {
    val json =
        try {
            JSONObject(LlmResponseText.extractJsonObjectPayload(raw))
        } catch (_: JSONException) {
            return null
        }
    val name = json.text("name") ?: return null
    val hoursToday = parseHours(json.opt("hours_today"))
    return PlaceDetails(
        name = name,
        address = json.text("address"),
        tagline = json.text("tagline")?.trimEnd('.'),
        rating = json.text("rating")?.let(::parseRating),
        phone = json.text("phone")?.let(::parsePhone),
        hoursToday = hoursToday,
        nextOpen = if (hoursToday?.isEmpty() == true) json.text("next_open")?.let { parseNextOpen(it, today) } else null,
        websiteUrl = json.optString("website").let(::parseWebUrl),
    )
}

/** Empty when closed. Null when any part is unreadable, since partial hours would mislead. */
private fun parseHours(value: Any?): List<OpenHours>? {
    val entries =
        when (value) {
            is JSONArray -> List(value.length()) { value.optString(it).trim() }
            is String -> value.split(',').map(String::trim)
            else -> return null
        }
    if (entries.isEmpty()) return null
    if (entries.all { it.equals(CLOSED, ignoreCase = true) }) return emptyList()
    return entries.map { parseRange(it) ?: return null }
}

private fun parseRange(text: String): OpenHours? {
    val (openHour, openMinute, closeHour, closeMinute) =
        HoursRange.matchEntire(text)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
    if (openMinute > 59 || closeMinute > 59) return null
    val open = openHour * 60 + openMinute
    val close = closeHour * 60 + closeMinute
    if (open >= MINUTES_PER_DAY || close > MINUTES_PER_DAY) return null
    // Around the clock is written as 00:00-24:00, or often 00:00-23:59.
    if (open == 0 && close >= MINUTES_PER_DAY - 1) return OpenHours(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT)
    if (open == close) return null
    return OpenHours(minuteOfDay(open), minuteOfDay(close))
}

/** Null unless it is a full date and time after [today], since the place is closed all of today. */
private fun parseNextOpen(
    text: String,
    today: LocalDate,
): LocalDateTime? {
    val (date, time) = DateAndTime.find(text)?.destructured ?: return null
    return runCatching { LocalDateTime.parse("${date}T$time") }
        .getOrNull()
        ?.takeIf { it.toLocalDate() > today }
}

private fun minuteOfDay(minute: Int): LocalTime = LocalTime.of(minute / 60 % 24, minute % 60)

private fun parseWebUrl(text: String): String? {
    val url = WebUrl.find(text)?.value ?: BareDomain.matchEntire(text.trim())?.let { "https://${it.value}" }
    return url?.takeIf { runCatching { URI(it).host }.getOrNull()?.contains('.') == true }
}

private fun JSONObject.text(key: String): String? {
    if (isNull(key)) return null
    return optString(key)
        .replace(MarkdownLink, "$1")
        .replace(CitationMarker, "")
        .replace("**", "")
        .trim()
        .takeIf { it.isNotEmpty() && it.lowercase() !in MissingValues }
}

private fun parseRating(text: String): Double? =
    FirstNumber
        .find(text)
        ?.value
        ?.replace(',', '.')
        ?.toDoubleOrNull()
        ?.takeIf { it > 0.0 && it <= MAX_RATING }

private fun parsePhone(text: String): String? {
    // "+44 (0)20 …": the 0 is only dialed inside the country.
    val number = text.replace(PhoneExtension, "").let { if (it.trim().startsWith("+")) it.replace("(0)", "") else it }
    val digits = number.filter { it in '0'..'9' }
    if (digits.length < MIN_PHONE_DIGITS) return null
    return if (number.trim().startsWith("+")) "+$digits" else digits
}
