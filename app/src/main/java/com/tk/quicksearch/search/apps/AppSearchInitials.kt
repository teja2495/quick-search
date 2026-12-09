package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.models.AppInfo
import java.util.Locale

object AppSearchInitials {
    fun initialsFor(app: AppInfo): List<String> {
        if (app.searchAliases.isEmpty()) {
            return computeInitials(app.appName)?.let(::listOf) ?: emptyList()
        }
        return sequenceOf(app.appName)
            .plus(app.searchAliases.asSequence())
            .mapNotNull(::computeInitials)
            .distinct()
            .toList()
    }

    private fun computeInitials(appName: String): String? {
        if (appName.isBlank()) return null
        val len = appName.length
        var start = 0
        var end = len
        while (start < end && appName[start].isWhitespace()) start++
        while (end > start && appName[end - 1].isWhitespace()) end--
        if (start >= end) return null

        var firstChar = '\u0000'
        var count = 0
        var builder: StringBuilder? = null
        var hasNonAscii = false
        var previousIsLetterOrDigit = false
        var previousIsLowerLetter = false

        for (index in start until end) {
            val current = appName[index]
            val currentIsLetterOrDigit = current.isLetterOrDigit()
            if (!currentIsLetterOrDigit) {
                previousIsLetterOrDigit = false
                previousIsLowerLetter = false
                continue
            }

            val currentIsLetter = current.isLetter()
            val startsWord = !previousIsLetterOrDigit
            val startsCamelWord =
                previousIsLowerLetter &&
                    currentIsLetter &&
                    current.isUpperCase()

            if (startsWord || startsCamelWord) {
                val lower =
                    if (current in 'A'..'Z') {
                        (current.code + 32).toChar()
                    } else if (current.code < 128) {
                        current
                    } else {
                        hasNonAscii = true
                        current.lowercaseChar()
                    }
                if (count == 0) {
                    firstChar = lower
                    count = 1
                } else {
                    if (builder == null) {
                        builder = StringBuilder(4).append(firstChar)
                    }
                    builder.append(lower)
                    count++
                }
            }

            previousIsLetterOrDigit = true
            previousIsLowerLetter = currentIsLetter && current.isLowerCase()
        }

        if (count < 2) return null
        val raw = builder!!.toString()
        return if (hasNonAscii) raw.lowercase(Locale.getDefault()) else raw
    }
}
