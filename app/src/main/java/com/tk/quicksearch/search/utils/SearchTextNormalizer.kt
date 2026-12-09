package com.tk.quicksearch.search.utils

import java.text.Normalizer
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

    fun prepare(text: String): PreparedSearchText =
        entries.computeIfAbsent(text, SearchTextNormalizer::prepareForSearch)

    fun clear() {
        entries.clear()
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
        // Fast path for single lowercase ASCII alphanumeric word (most queries and many app names).
        var isSingleAsciiToken = true
        var isAllAscii = true
        for (i in 0 until length) {
            val ch = normalizedText[i]
            if (ch >= '\u0080') {
                isAllAscii = false
                isSingleAsciiToken = false
                break
            }
            if (!isAsciiLetterOrDigit(ch)) {
                isSingleAsciiToken = false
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
        return if (isAllAscii) {
            prepareAsciiNormalized(normalizedText)
        } else {
            prepareUnicodeNormalized(normalizedText)
        }
    }

    private fun prepareAsciiNormalized(text: String): PreparedSearchText {
        val length = text.length
        val words = ArrayList<String>(4)
        val fuzzyTokens = ArrayList<String>(4)
        val compact = StringBuilder(length)

        var wordStart = 0
        var inWhitespace = false
        var tokenStart = -1

        for (i in 0 until length) {
            val ch = text[i]
            if (isAsciiRegexWhitespace(ch)) {
                if (!inWhitespace) {
                    words.add(text.substring(wordStart, i))
                    inWhitespace = true
                }
            } else if (inWhitespace) {
                wordStart = i
                inWhitespace = false
            }

            if (isAsciiLetterOrDigit(ch)) {
                compact.append(ch)
                if (tokenStart == -1) tokenStart = i
            } else if (tokenStart != -1) {
                fuzzyTokens.add(text.substring(tokenStart, i))
                tokenStart = -1
            }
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
            if (fuzzyTokens.isEmpty()) {
                ""
            } else {
                buildString(fuzzyTokens.size) {
                    for (token in fuzzyTokens) append(token[0].lowercaseChar())
                }
            }

        return PreparedSearchText(
            normalized = text,
            compact = if (compact.length == length) text else compact.toString(),
            words = words,
            fuzzyTokens = fuzzyTokens,
            acronym = acronym,
        )
    }

    private fun prepareUnicodeNormalized(text: String): PreparedSearchText {
        val length = text.length
        val words = ArrayList<String>(4)
        val fuzzyTokens = ArrayList<String>(4)
        val compact = StringBuilder(length)

        var wordStart = 0
        var inWhitespace = false
        var tokenStart = -1
        var i = 0
        while (i < length) {
            val codePoint = text.codePointAt(i)
            val charCount = Character.charCount(codePoint)
            if (charCount == 1 && isAsciiRegexWhitespace(text[i])) {
                if (!inWhitespace) {
                    words.add(text.substring(wordStart, i))
                    inWhitespace = true
                }
            } else if (inWhitespace) {
                wordStart = i
                inWhitespace = false
            }

            val isLetter = Character.isLetter(codePoint)
            val type = Character.getType(codePoint)
            val isDecimalDigit = type == Character.DECIMAL_DIGIT_NUMBER.toInt()
            val isNumber =
                isDecimalDigit ||
                    type == Character.LETTER_NUMBER.toInt() ||
                    type == Character.OTHER_NUMBER.toInt()

            if (isLetter || isDecimalDigit) {
                compact.append(text, i, i + charCount)
            }
            if (isLetter || isNumber) {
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
            if (fuzzyTokens.isEmpty()) {
                ""
            } else {
                buildString(fuzzyTokens.size) {
                    for (token in fuzzyTokens) append(token[0].lowercaseChar())
                }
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
