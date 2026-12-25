package com.tk.quicksearch.search.data.preferences

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/**
 * Window width ranges with their own Apps Per Row choices. An app tile needs about 76dp (64dp icon
 * and 12dp gap), so wider windows offer more columns. [keySuffix] is appended to the preference key;
 * [NARROW] has none because it keeps the values saved before the other ranges existed.
 */
enum class AppColumnsRange(
    val minWidthDp: Int,
    val options: List<Int>,
    val defaultColumns: Int,
    val keySuffix: String,
) {
    NARROW(minWidthDp = 0, options = listOf(4, 5), defaultColumns = 4, keySuffix = ""),
    WIDE(minWidthDp = 480, options = listOf(5, 6), defaultColumns = 5, keySuffix = "_480"),
    MEDIUM(minWidthDp = 600, options = listOf(6, 7, 8), defaultColumns = 7, keySuffix = "_600"),
    EXPANDED(minWidthDp = 840, options = listOf(8, 9, 10), defaultColumns = 9, keySuffix = "_840"),
    ;

    companion object {
        /** Phones in landscape keep their portrait range, so only 600dp+ devices use the full width. */
        fun forWindow(widthDp: Int, smallestWidthDp: Int): AppColumnsRange {
            val effectiveWidthDp = if (smallestWidthDp >= MEDIUM.minWidthDp) widthDp else smallestWidthDp
            return entries.last { effectiveWidthDp >= it.minWidthDp || it == NARROW }
        }
    }
}

/** Apps per row for each [AppColumnsRange]. Ranges the user hasn't changed are left out of [saved]. */
@Immutable
data class AppColumns(private val saved: Map<AppColumnsRange, Int> = emptyMap()) {
    operator fun get(range: AppColumnsRange): Int =
        saved[range]?.coerceIn(range.options.first(), range.options.last()) ?: range.defaultColumns

    fun with(range: AppColumnsRange, columns: Int): AppColumns = AppColumns(saved + (range to columns))

    /** Undoes [Densest]: ranges still at their highest option go back to [prior]. */
    fun restoredFromDensest(prior: AppColumns): AppColumns =
        AppColumnsRange.entries.fold(this) { result, range ->
            if (this[range] == Densest[range]) result.with(range, prior[range]) else result
        }

    /** Passes each saved range to [put] under its own key, built from [keyPrefix]. */
    fun write(keyPrefix: String, put: (key: String, columns: Int) -> Unit) {
        saved.keys.forEach { range -> put(keyPrefix + range.keySuffix, this[range]) }
    }

    companion object {
        val Default = AppColumns()

        /** The highest option in every range, applied when Compact Layout is turned on. */
        val Densest = AppColumns(AppColumnsRange.entries.associateWith { it.options.last() })

        /** Reads what [write] stored; [read] returns null for a missing key. */
        fun read(keyPrefix: String, read: (key: String) -> Int?): AppColumns =
            AppColumns(
                buildMap {
                    AppColumnsRange.entries.forEach { range ->
                        read(keyPrefix + range.keySuffix)?.let { put(range, it) }
                    }
                },
            )
    }
}

internal fun SharedPreferences.getAppColumns(keyPrefix: String): AppColumns =
    AppColumns.read(keyPrefix) { key -> if (contains(key)) getInt(key, 0) else null }

internal fun SharedPreferences.Editor.putAppColumns(
    keyPrefix: String,
    columns: AppColumns,
): SharedPreferences.Editor = apply { columns.write(keyPrefix) { key, value -> putInt(key, value) } }

internal fun SharedPreferences.Editor.removeAppColumns(keyPrefix: String): SharedPreferences.Editor =
    apply { AppColumnsRange.entries.forEach { remove(keyPrefix + it.keySuffix) } }
