package com.tk.quicksearch.search.utils

object FileSearchTextNormalizer {
    /**
     * Treat punctuation and repeated separators as word boundaries for file-name search.
     * This lets "teja karlapudi" match "teja-karlapudi", "teja--karlapudi",
     * "teja_karlapudi", and similar file-name variants.
     */
    fun normalizeForFileSearch(text: String): String =
        normalizeAlreadyNormalizedForFileSearch(SearchTextNormalizer.normalizeForSearch(text))

    /**
     * Same as [normalizeForFileSearch] when [normalizedText] has already passed through
     * [SearchTextNormalizer.normalizeForSearch]. Single linear pass with zero regex overhead.
     */
    fun normalizeAlreadyNormalizedForFileSearch(normalizedText: String): String {
        val length = normalizedText.length
        if (length == 0) return ""

        // Fast scan: if ASCII and already clean (letters/digits separated by single spaces, trimmed),
        // return as-is with zero allocations.
        var isAlreadyClean = true
        var isAllAscii = true
        var prevWasSpace = true // also catches leading space
        for (i in 0 until length) {
            val ch = normalizedText[i]
            if (ch >= '\u0080') {
                isAllAscii = false
                isAlreadyClean = false
                break
            }
            if (isAsciiLetterOrDigit(ch)) {
                prevWasSpace = false
            } else if (ch == ' ' && !prevWasSpace) {
                prevWasSpace = true
            } else {
                isAlreadyClean = false
            }
        }
        if (isAlreadyClean && !prevWasSpace) return normalizedText

        return if (isAllAscii) {
            normalizeAsciiForFileSearch(normalizedText)
        } else {
            normalizeUnicodeForFileSearch(normalizedText)
        }
    }

    private fun normalizeAsciiForFileSearch(text: String): String {
        val length = text.length
        val out = StringBuilder(length)
        var pendingSpace = false
        for (i in 0 until length) {
            val ch = text[i]
            if (isAsciiLetterOrDigit(ch)) {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                out.append(ch)
                pendingSpace = false
            } else {
                pendingSpace = true
            }
        }
        return out.toString()
    }

    private fun normalizeUnicodeForFileSearch(text: String): String {
        val length = text.length
        val out = StringBuilder(length)
        var pendingSpace = false
        var i = 0
        while (i < length) {
            val ch = text[i]
            if (ch < '\u0080') {
                if (isAsciiLetterOrDigit(ch)) {
                    if (pendingSpace && out.isNotEmpty()) out.append(' ')
                    out.append(ch)
                    pendingSpace = false
                } else {
                    pendingSpace = true
                }
                i++
            } else {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (Character.isLetter(cp) || Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER.toInt()) {
                    if (pendingSpace && out.isNotEmpty()) out.append(' ')
                    out.append(text, i, i + charCount)
                    pendingSpace = false
                } else {
                    pendingSpace = true
                }
                i += charCount
            }
        }
        return out.toString()
    }

    fun queryTokens(text: String): List<String> =
        splitNormalizedFileTokens(normalizeForFileSearch(text))

    /** Splits output of [normalizeForFileSearch] / [normalizeAlreadyNormalizedForFileSearch] without regexes. */
    fun splitNormalizedFileTokens(normalizedFileText: String): List<String> {
        val length = normalizedFileText.length
        if (length == 0) return emptyList()
        val firstSpace = normalizedFileText.indexOf(' ')
        if (firstSpace < 0) return listOf(normalizedFileText)
        val tokens = ArrayList<String>(4)
        var start = 0
        var space = firstSpace
        while (space >= 0) {
            if (space > start) tokens.add(normalizedFileText.substring(start, space))
            start = space + 1
            space = normalizedFileText.indexOf(' ', start)
        }
        if (start < length) tokens.add(normalizedFileText.substring(start, length))
        return tokens
    }

    private fun isAsciiLetterOrDigit(ch: Char): Boolean =
        ch in 'a'..'z' || ch in '0'..'9' || ch in 'A'..'Z'

    /**
     * Builds a case- and accent-insensitive SQLite GLOB pattern for a normalized query token.
     * MediaStore names keep their accents and SQLite only folds ASCII case, so each letter
     * becomes a character class of its variants: "cagri" matches "Çağrı" and "çağrı".
     */
    fun containsGlobPattern(normalizedToken: String): String =
        buildString(normalizedToken.length * 6 + 2) {
            append('*')
            normalizedToken.forEach { char ->
                val variants = GLOB_LETTER_VARIANTS[char]
                when {
                    variants != null -> append('[').append(char).append(char.uppercaseChar()).append(variants).append(']')
                    char.isLetter() && char.uppercaseChar() != char ->
                        append('[').append(char).append(char.uppercaseChar()).append(']')
                    char == '*' || char == '?' || char == '[' -> append('[').append(char).append(']')
                    else -> append(char)
                }
            }
            append('*')
        }
}

/** Accented forms (both cases) that [SearchTextNormalizer.normalizeForSearch] folds to each letter. */
private val GLOB_LETTER_VARIANTS =
    mapOf(
        'a' to "àáâãäåāăąÀÁÂÃÄÅĀĂĄ",
        'c' to "çćčÇĆČ",
        'd' to "ďĎ",
        'e' to "èéêëēėęěÈÉÊËĒĖĘĚ",
        'g' to "ğĞ",
        'i' to "ìíîïīįıÌÍÎÏĪĮİ",
        'k' to "ķĶ",
        'l' to "ĺļľĹĻĽ",
        'n' to "ñńņňÑŃŅŇ",
        'o' to "òóôõöōőÒÓÔÕÖŌŐ",
        'r' to "ŕřŔŘ",
        's' to "śşšșŚŞŠȘ",
        't' to "ťţțŤŢȚ",
        'u' to "ùúûüūůűųÙÚÛÜŪŮŰŲ",
        'y' to "ýÿÝŸ",
        'z' to "źżžŹŻŽ",
    )
