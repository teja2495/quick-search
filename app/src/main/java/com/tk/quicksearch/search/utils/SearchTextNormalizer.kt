package com.tk.quicksearch.search.utils

import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val NORMALIZE_WHITESPACE_REGEX = "[\\s\\u00A0]+".toRegex()
private const val TURKISH_DOTLESS_I = '\u0131'
private const val ASCII_I = 'i'

data class PreparedSearchText(
    val normalized: String,
    val compact: String,
    val words: List<String>,
    val fuzzyTokens: List<String>,
    val acronym: String,
)

/**
 * Content-keyed cache for catalog text that is searched repeatedly. Keeping this cache owned by
 * the catalog/handler avoids changing persisted models while making changed labels and nicknames
 * naturally use a different entry.
 */
class SearchTextCache {
    private val entries = ConcurrentHashMap<String, PreparedSearchText>()
    private val fuzzyEntries = ConcurrentHashMap<String, FuzzyMatcher.PreparedText>()

    fun prepare(text: String): PreparedSearchText =
        entries.computeIfAbsent(text, SearchTextNormalizer::prepareForSearch)

    fun prepareFuzzy(normalizedText: String): FuzzyMatcher.PreparedText =
        fuzzyEntries.computeIfAbsent(normalizedText, FuzzyMatcher::prepareText)

    fun clear() {
        entries.clear()
        fuzzyEntries.clear()
    }
}

object SearchTextNormalizer {
    /**
     * Normalizes text for search by removing diacritics, folding case, and unifying
     * Turkish dotless i with ascii i so both forms remain searchable.
     * Example: "háll" -> "hall"
     */
    fun normalizeForSearch(text: String): String {
        val length = text.length
        if (length == 0) return text
        var hasUpperAscii = false
        for (i in 0 until length) {
            val ch = text[i]
            if (ch >= '\u0080') {
                return normalizeNonAsciiForSearch(text)
            }
            if (ch in 'A'..'Z') hasUpperAscii = true
        }
        if (!hasUpperAscii) return text
        val chars = CharArray(length)
        for (i in 0 until length) {
            val ch = text[i]
            chars[i] = if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch
        }
        return String(chars)
    }

    private fun normalizeNonAsciiForSearch(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val stripped = StringBuilder(decomposed.length)
        for (i in 0 until decomposed.length) {
            val ch = decomposed[i]
            val type = Character.getType(ch)
            if (
                type != Character.NON_SPACING_MARK.toInt() &&
                type != Character.COMBINING_SPACING_MARK.toInt() &&
                type != Character.ENCLOSING_MARK.toInt()
            ) {
                stripped.append(ch)
            }
        }
        return stripped.toString().lowercase().replace(TURKISH_DOTLESS_I, ASCII_I)
    }

    fun prepareForSearch(text: String): PreparedSearchText =
        prepareNormalizedForSearch(normalizeForSearch(text))

    fun prepareNormalizedForSearch(normalizedText: String): PreparedSearchText {
        val length = normalizedText.length
        if (length == 0) {
            return PreparedSearchText(
                normalized = "",
                compact = "",
                words = listOf(""),
                fuzzyTokens = emptyList(),
                acronym = "",
            )
        }
        // Fast path for a single ASCII alphanumeric word (most queries and many app names).
        var isSingleAsciiToken = true
        for (i in 0 until length) {
            if (!isAsciiLetterOrDigit(normalizedText[i])) {
                isSingleAsciiToken = false
                break
            }
        }
        if (isSingleAsciiToken) {
            val single = listOf(normalizedText)
            return PreparedSearchText(
                normalized = normalizedText,
                compact = normalizedText,
                words = single,
                fuzzyTokens = single,
                acronym = normalizedText[0].lowercaseChar().toString(),
            )
        }
        return tokenizeNormalized(normalizedText)
    }

    /**
     * One pass that splits [text] into whitespace words, letter/number fuzzy tokens and a compact
     * letters-and-digits form. ASCII characters are classified inline; others by code point.
     */
    private fun tokenizeNormalized(text: String): PreparedSearchText {
        val length = text.length
        val words = ArrayList<String>(4)
        val fuzzyTokens = ArrayList<String>(4)
        val compact = StringBuilder(length)

        var wordStart = 0
        var inWhitespace = false
        var tokenStart = -1
        var i = 0
        while (i < length) {
            val ch = text[i]
            val charCount: Int
            val isLetterOrDecimalDigit: Boolean
            val isLetterOrNumber: Boolean
            if (ch < '\u0080') {
                charCount = 1
                isLetterOrDecimalDigit = isAsciiLetterOrDigit(ch)
                isLetterOrNumber = isLetterOrDecimalDigit
            } else {
                val codePoint = text.codePointAt(i)
                charCount = Character.charCount(codePoint)
                val isLetter = Character.isLetter(codePoint)
                val type = Character.getType(codePoint)
                isLetterOrDecimalDigit = isLetter || type == Character.DECIMAL_DIGIT_NUMBER.toInt()
                isLetterOrNumber =
                    isLetterOrDecimalDigit ||
                        type == Character.LETTER_NUMBER.toInt() ||
                        type == Character.OTHER_NUMBER.toInt()
            }

            if (charCount == 1 && isAsciiRegexWhitespace(ch)) {
                if (!inWhitespace) {
                    words.add(text.substring(wordStart, i))
                    inWhitespace = true
                }
            } else if (inWhitespace) {
                wordStart = i
                inWhitespace = false
            }

            if (isLetterOrDecimalDigit) {
                if (charCount == 1) compact.append(ch) else compact.append(text, i, i + charCount)
            }
            if (isLetterOrNumber) {
                if (tokenStart == -1) tokenStart = i
            } else if (tokenStart != -1) {
                fuzzyTokens.add(text.substring(tokenStart, i))
                tokenStart = -1
            }
            i += charCount
        }
        if (inWhitespace) {
            words.add("")
        } else {
            words.add(text.substring(wordStart, length))
        }
        if (tokenStart != -1) {
            fuzzyTokens.add(text.substring(tokenStart, length))
        }

        val acronym =
            buildString(fuzzyTokens.size) {
                for (token in fuzzyTokens) append(token[0].lowercaseChar())
            }

        return PreparedSearchText(
            normalized = text,
            compact = if (compact.length == length) text else compact.toString(),
            words = words,
            fuzzyTokens = fuzzyTokens,
            acronym = acronym,
        )
    }

    /**
     * Normalizes query whitespace so trailing, repeated, and non-breaking spaces
     * are treated consistently across search providers and ranking.
     */
    fun normalizeQueryWhitespace(text: String): String =
        text
            .replace('\u00A0', ' ')
            .replace(NORMALIZE_WHITESPACE_REGEX, " ")
            .trim()

    fun removeSearchWhitespace(text: String): String {
        val length = text.length
        var firstWhitespace = -1
        for (i in 0 until length) {
            val ch = text[i]
            if (isAsciiRegexWhitespace(ch) || ch == '\u00A0') {
                firstWhitespace = i
                break
            }
        }
        if (firstWhitespace == -1) return text
        val result = StringBuilder(length - 1)
        result.append(text, 0, firstWhitespace)
        for (i in firstWhitespace + 1 until length) {
            val ch = text[i]
            if (!isAsciiRegexWhitespace(ch) && ch != '\u00A0') {
                result.append(ch)
            }
        }
        return result.toString()
    }

    fun compactForSearch(text: String): String {
        val length = text.length
        if (length == 0) return text
        var firstSeparator = -1
        var i = 0
        while (i < length) {
            val ch = text[i]
            if (ch < '\u0080') {
                if (!isAsciiLetterOrDigit(ch)) {
                    firstSeparator = i
                    break
                }
                i += 1
            } else {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (!Character.isLetter(cp) && Character.getType(cp) != Character.DECIMAL_DIGIT_NUMBER.toInt()) {
                    firstSeparator = i
                    break
                }
                i += charCount
            }
        }
        if (firstSeparator == -1) return text
        val result = StringBuilder(length - 1)
        result.append(text, 0, firstSeparator)
        i = firstSeparator
        while (i < length) {
            val ch = text[i]
            if (ch < '\u0080') {
                if (isAsciiLetterOrDigit(ch)) result.append(ch)
                i += 1
            } else {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                if (Character.isLetter(cp) || Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER.toInt()) {
                    result.append(text, i, i + charCount)
                }
                i += charCount
            }
        }
        return result.toString()
    }

    private fun isAsciiLetterOrDigit(ch: Char): Boolean =
        ch in 'a'..'z' || ch in '0'..'9' || ch in 'A'..'Z'

    private fun isAsciiRegexWhitespace(ch: Char): Boolean =
        ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\u000B' || ch == '\u000C'
}

/**
 * Lowercases `this[start, end)` for alias and trigger lookups that run on every keystroke: ASCII
 * text skips [String.lowercase]'s locale lookup, and text that is already lowercase is returned
 * without a copy when it spans the whole string.
 */
internal fun String.lowercaseRange(
    start: Int = 0,
    end: Int = length,
): String {
    var hasUpperAscii = false
    for (i in start until end) {
        val ch = this[i]
        if (ch >= '\u0080') return substring(start, end).lowercase(Locale.getDefault())
        if (ch in 'A'..'Z') hasUpperAscii = true
    }
    if (!hasUpperAscii) return if (start == 0 && end == length) this else substring(start, end)
    val chars = CharArray(end - start) { i -> this[start + i].let { if (it in 'A'..'Z') it + 32 else it } }
    return String(chars)
}
