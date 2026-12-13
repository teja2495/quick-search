package com.tk.quicksearch.search.glance

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateUtils
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.Calendar
import java.util.Locale

/**
 * A turn-by-turn navigation title split into its instruction and a turn icon for it. Maps titles
 * read "250 ft · Turn right to stay on Cypress Cove Cir", where the distance already shows in the
 * row's pill. [icon] is null when the text names no turn, as when going straight. [action] is [title] up to a trailing
 * "toward …" phrase, which is [toward]; without one, [action] is the whole title.
 */
internal data class NavigationInstruction(
    val title: String,
    val icon: ImageVector?,
    val action: String = title,
    val toward: String? = null,
)

/** The space before the last "toward"/"towards" in an instruction. */
private val TOWARD_BREAK = Regex("""\s+(?=towards?\s)""", RegexOption.IGNORE_CASE)

private val LEADING_DISTANCE =
    Regex("""^\s*\d+(?:[.,]\d+)?\s*(?:ft|feet|mi|miles?|yd|yards?|km|m|meters?|metres?)\s*[·•\-–—:]\s*""", RegexOption.IGNORE_CASE)

// Whole words, so a road such as "Wright St" isn't read as a turn.
private val LEFT = Regex("""\bleft\b""")
private val RIGHT = Regex("""\bright\b""")

internal fun parseNavigationInstruction(title: String): NavigationInstruction {
    val stripped = title.replace(LEADING_DISTANCE, "").trim().ifEmpty { title }
    val text = stripped.lowercase()
    val left = LEFT.containsMatchIn(text)
    val right = RIGHT.containsMatchIn(text)
    val icon =
        when {
            "u-turn" in text || "u turn" in text -> if (left) NavigationArrows.UTurnLeft else NavigationArrows.UTurnRight
            !left && !right -> null
            "sharp" in text -> if (right) NavigationArrows.SharpRight else NavigationArrows.SharpLeft
            "slight" in text || "bear" in text || "keep" in text ->
                if (right) NavigationArrows.SlightRight else NavigationArrows.SlightLeft
            else -> if (right) NavigationArrows.TurnRight else NavigationArrows.TurnLeft
        }
    val towardBreak = TOWARD_BREAK.findAll(stripped).lastOrNull()?.range
    val action = towardBreak?.let { stripped.substring(0, it.first).trimEnd(',', ' ') }
    return if (towardBreak == null || action.isNullOrEmpty()) {
        NavigationInstruction(title = stripped, icon = icon)
    } else {
        NavigationInstruction(title = stripped, icon = icon, action = action, toward = stripped.substring(towardBreak.last + 1))
    }
}

private val ARRIVAL_PREFIX = Regex("""^\s*Arriv(?:e|es|ing|al)\b[:\s]*""", RegexOption.IGNORE_CASE)

/** Maps' "Arrive 5:03 PM" line as "ETA 5:03 PM"; other text and languages pass through unchanged. */
internal fun String.asEtaText(now: Long = System.currentTimeMillis()): String {
    val eta = replace(ARRIVAL_PREFIX, "ETA ")
    val relative = relativeArrival(eta, now) ?: return eta
    return "$eta · $relative"
}

private val CLOCK_TIME = Regex("""(\d{1,2}):(\d{2})(?:\s*([AaPp])\.?[Mm]\.?)?""")
private const val MAX_RELATIVE_MINUTES = 12 * 60

/** "in 3 min" for the clock time in [text], in the device language, or null when none parses or it is over 12 hours out. */
private fun relativeArrival(
    text: String,
    now: Long,
): String? {
    val target = arrivalMillis(text, now)?.second ?: return null
    return DateUtils
        .getRelativeTimeSpanString(target, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
        .toString()
        .trimEnd('.')
}

/** A navigation's arrival time as the app wrote it ("5:16 PM") and the time left until then ("23m", "5h 30m"). */
internal data class NavigationEta(
    val arrival: String,
    val timeLeft: String,
)

/** The arrival in Maps' "Arrive 5:16 PM" line, or null when it has no clock time or it is over 12 hours out. */
internal fun parseNavigationEta(
    text: String,
    now: Long = System.currentTimeMillis(),
): NavigationEta? {
    val (clock, target) = arrivalMillis(text, now) ?: return null
    val minutes = ((target - now + DateUtils.MINUTE_IN_MILLIS - 1) / DateUtils.MINUTE_IN_MILLIS).coerceAtLeast(0)
    return NavigationEta(arrival = clock, timeLeft = formatTimeLeft(minutes))
}

/** "23m", "2h" or "5h 30m" in the device language's narrow units. */
private fun formatTimeLeft(minutes: Long): String {
    val format = MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.NARROW)
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0L -> format.format(Measure(rest, MeasureUnit.MINUTE))
        rest == 0L -> format.format(Measure(hours, MeasureUnit.HOUR))
        else -> format.formatMeasures(Measure(hours, MeasureUnit.HOUR), Measure(rest, MeasureUnit.MINUTE))
    }
}

/** The clock time in [text] as written and when it next comes, or null when none parses or it is over 12 hours out. */
private fun arrivalMillis(
    text: String,
    now: Long,
): Pair<String, Long>? {
    val match = CLOCK_TIME.find(text) ?: return null
    var hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    val meridiem = match.groupValues[3].lowercase()
    if (meridiem.isNotEmpty()) {
        if (hour !in 1..12) return null
        hour = hour % 12 + if (meridiem == "p") 12 else 0
    }
    if (hour > 23 || minute > 59) return null
    val target =
        Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            // A time already behind us means tomorrow, as when arriving after midnight.
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
    if (target - now > MAX_RELATIVE_MINUTES * DateUtils.MINUTE_IN_MILLIS) return null
    return match.value.trim() to target
}
