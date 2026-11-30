package com.tk.quicksearch.tools.aiTools

import android.icu.util.TimeZone
import com.tk.quicksearch.widgets.worldClockWidget.WorldClockZone
import com.tk.quicksearch.widgets.worldClockWidget.WorldClockZoneSearch
import com.tk.quicksearch.widgets.worldClockWidget.WorldClockZones
import java.util.Locale
import kotlin.math.abs

/** Punctuation people type around places ("Tokyo, Japan?"); keeps the + - : of "utc+5:30". */
private val placePunctuation = Regex("""[^\p{L}\p{N}+\-:]+""")

/**
 * Finds the place a world clock query names on the device, with the World Clock widget's place
 * search, so it needs no network or API key.
 */
class WorldClockHandler {
    /** The place [confirmed] names, or null when no city, country or time zone matches. Slow on first call. */
    fun resolve(confirmed: ConfirmedWorldClockQuery): WorldClockPlace? = resolve(confirmed, WorldClockZones.all())

    /** Loads the places in the background so later lookups, and [isUnknownPlace], are fast. */
    fun preload() {
        WorldClockZones.all()
    }

    /** True only when the places are loaded and none matches; false while still unknown. */
    fun isUnknownPlace(confirmed: ConfirmedWorldClockQuery): Boolean {
        val zones = WorldClockZones.allIfLoaded() ?: return false
        return resolve(confirmed, zones) == null
    }

    /** True only when the places are loaded and one matches; false while still unknown. */
    fun isKnownPlace(confirmed: ConfirmedWorldClockQuery): Boolean {
        val zones = WorldClockZones.allIfLoaded() ?: return false
        return resolve(confirmed, zones) != null
    }

    private fun resolve(
        confirmed: ConfirmedWorldClockQuery,
        zones: List<WorldClockZone>,
    ): WorldClockPlace? {
        val query = confirmed.timeExpression.replace(placePunctuation, " ").trim()
        if (query.isEmpty()) return null
        val results =
            WorldClockZoneSearch.search(query, zones).let { matches ->
                if (confirmed.exactPlaceOnly) {
                    val normalized = WorldClockZones.normalize(query)
                    matches.filter { normalized in it.searchTerms }
                } else {
                    matches
                }
            }
        val zone = pickZone(query, results) ?: return null
        val city = WorldClockZoneSearch.matchedCity(query, zone) ?: zone.city
        return WorldClockPlace(
            zoneId = zone.zoneId,
            placeText = listOf(city, zone.country).filter { it.isNotBlank() }.distinct().joinToString(", "),
            timeZoneText = timeZoneLabel(zone.zoneId),
        )
    }

    /**
     * The best match, except that a country with several clocks ("usa") shows the one with the most
     * well-known cities (Eastern Time) rather than whichever sorts first (Alaska).
     */
    private fun pickZone(
        query: String,
        results: List<WorldClockZone>,
    ): WorldClockZone? {
        val top = results.firstOrNull() ?: return null
        val normalized = WorldClockZones.normalize(query)
        if (normalized !in top.countryTerms) return top
        return results
            .filter { it.country == top.country && normalized in it.countryTerms }
            .maxByOrNull { it.otherCities.size } ?: top
    }

    /** E.g. "India Standard Time (IST)", or "Japan Standard Time (UTC+9)" where there's no abbreviation. */
    private fun timeZoneLabel(zoneId: String): String {
        val locale = Locale.getDefault()
        val zone = TimeZone.getTimeZone(zoneId)
        val now = System.currentTimeMillis()
        val daylight = zone.inDaylightTime(java.util.Date(now))
        val longName = zone.getDisplayName(daylight, TimeZone.LONG, locale)
        val shortName = zone.getDisplayName(daylight, TimeZone.SHORT, locale)
        val suffix =
            shortName.takeUnless { it.startsWith("GMT") || it.startsWith("UTC") }
                ?: utcOffset(zone.getOffset(now))
        return if (longName.isBlank() || longName == suffix) suffix else "$longName ($suffix)"
    }

    private fun utcOffset(offsetMillis: Int): String {
        val minutes = abs(offsetMillis) / 60_000
        if (minutes == 0) return "UTC"
        val sign = if (offsetMillis > 0) "+" else "-"
        return if (minutes % 60 == 0) {
            "UTC$sign${minutes / 60}"
        } else {
            String.format(Locale.ROOT, "UTC%s%d:%02d", sign, minutes / 60, minutes % 60)
        }
    }
}

data class WorldClockPlace(
    val zoneId: String,
    val placeText: String,
    val timeZoneText: String,
)
