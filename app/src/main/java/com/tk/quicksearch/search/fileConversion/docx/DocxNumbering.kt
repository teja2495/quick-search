package com.tk.quicksearch.search.fileConversion.docx

import org.w3c.dom.Element

/** Counts the document's lists, and writes out each item's bullet or number. */
internal class DocxNumbering(
    numbering: Element?,
    private val styles: DocxStyles,
) {
    class Level(
        val format: String,
        val text: String,
        val start: Int,
        /** Whether earlier levels' numbers are written as plain digits. */
        val plainDigits: Boolean,
        val suffix: String,
        val styleId: String?,
        val paragraph: ParagraphProps,
        val run: RunProps,
    )

    private class Definition(
        val abstractId: String?,
        val levels: Map<Int, Level>,
        /** Levels that restart the first time this list is used. */
        val restarts: Map<Int, Int>,
    )

    private val elements = numbering?.children().orEmpty()
    private val abstractLevels =
        elements.filter { it.simpleName == "abstractNum" }.associate { it.attr("abstractNumId") to levels(it) }
    private val definitions =
        elements.filter { it.simpleName == "num" }.associate { num ->
            val abstractId = num.childVal("abstractNumId")
            val overrides = num.children().filter { it.simpleName == "lvlOverride" }
            val restarts =
                overrides.mapNotNull { override ->
                    val start = override.childVal("startOverride")?.toIntOrNull() ?: return@mapNotNull null
                    override.attr("ilvl")?.toIntOrNull()?.let { it to start }
                }.toMap()
            num.attr("numId") to
                Definition(
                    abstractId,
                    abstractLevels[abstractId].orEmpty() + overrides.fold(emptyMap()) { all, override -> all + levels(override) },
                    restarts,
                )
        }

    /** The last number used at each level. Lists that share a definition count on from each other. */
    private val counters = HashMap<String?, IntArray>()
    private val usedLists = HashSet<String>()

    private fun levels(parent: Element): Map<Int, Level> =
        parent.children().filter { it.simpleName == "lvl" }.mapNotNull { element ->
            val index = element.attr("ilvl")?.toIntOrNull()?.takeIf { it in 0 until LEVELS } ?: return@mapNotNull null
            index to
                Level(
                    format = element.childVal("numFmt") ?: "decimal",
                    text = element.childVal("lvlText").orEmpty(),
                    start = element.childVal("start")?.toIntOrNull() ?: 1,
                    plainDigits = element.toggle("isLgl") == true,
                    suffix = element.childVal("suff") ?: "tab",
                    styleId = element.childVal("pStyle"),
                    paragraph = styles.paragraphProps(element.child("pPr")),
                    run = styles.runProps(element.child("rPr")),
                )
        }.toMap()

    /** A list set by a style doesn't always say which of its levels the style is for. */
    fun levelIndex(
        numId: String?,
        level: Int?,
        styleId: String?,
    ): Int =
        level ?: definitions[numId]?.levels?.entries?.firstOrNull { styleId != null && it.value.styleId == styleId }?.key ?: 0

    fun level(
        numId: String?,
        index: Int,
    ): Level? = definitions[numId]?.levels?.get(index)

    /** Counts one item, and returns its bullet or number. */
    fun next(
        numId: String,
        index: Int,
    ): String {
        val definition = definitions[numId] ?: return ""
        val level = definition.levels[index] ?: return ""
        val counter = counters.getOrPut(definition.abstractId) { IntArray(LEVELS) { UNUSED } }
        if (usedLists.add(numId)) definition.restarts.forEach { (at, start) -> if (at in 0 until LEVELS) counter[at] = start - 1 }
        counter[index] = if (counter[index] == UNUSED) level.start else counter[index] + 1
        for (deeper in index + 1 until LEVELS) counter[deeper] = UNUSED
        if (level.format == "none") return ""
        if (level.format == "bullet") return DocxSymbols.map(level.text, level.run.font)
        return placeholder.replace(level.text) { match ->
            val at = match.groupValues[1].toInt() - 1
            val source = definition.levels[at]
            val value = counter.getOrElse(at) { UNUSED }.takeIf { it != UNUSED } ?: source?.start ?: 1
            formatNumber(value, if (level.plainDigits) "decimal" else source?.format ?: "decimal")
        }
    }

    companion object {
        private const val LEVELS = 9
        private const val UNUSED = Int.MIN_VALUE
        private val placeholder = Regex("%(\\d)")

        fun formatNumber(
            value: Int,
            format: String,
        ): String =
            when (format) {
                "lowerLetter" -> letters(value).lowercase(java.util.Locale.ROOT)
                "upperLetter" -> letters(value)
                "lowerRoman" -> roman(value).lowercase(java.util.Locale.ROOT)
                "upperRoman" -> roman(value)
                "decimalZero" -> value.toString().padStart(2, '0')
                "ordinal" ->
                    value.toString() +
                        when {
                            value % 100 in 11..13 -> "th"
                            value % 10 == 1 -> "st"
                            value % 10 == 2 -> "nd"
                            value % 10 == 3 -> "rd"
                            else -> "th"
                        }
                "none" -> ""
                else -> value.toString()
            }

        /** After Z comes AA, then BB. */
        private fun letters(value: Int): String =
            if (value < 1) value.toString() else ('A' + (value - 1) % 26).toString().repeat(((value - 1) / 26 + 1).coerceAtMost(20))

        private fun roman(value: Int): String {
            if (value !in 1..3999) return value.toString()
            var rest = value
            return buildString {
                romanDigits.forEach { (amount, digit) ->
                    while (rest >= amount) {
                        append(digit)
                        rest -= amount
                    }
                }
            }
        }

        private val romanDigits =
            listOf(
                1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
                50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
            )
    }
}

/** Replaces characters of Word's symbol fonts, which phones don't have, with Unicode ones. */
internal object DocxSymbols {
    private val symbol =
        mapOf(
            0xB7 to '\u2022', 0xA7 to '\u25AA', 0xA8 to '\u25C6', 0xAE to '\u2192', 0xAC to '\u2190', 0xB0 to '\u00B0',
            0xB1 to '\u00B1', 0xB4 to '\u00D7', 0xB8 to '\u00F7', 0xB9 to '\u2260', 0xA3 to '\u2264', 0xB3 to '\u2265',
            0xA5 to '\u221E', 0xD6 to '\u221A', 0x61 to '\u03B1', 0x62 to '\u03B2', 0x67 to '\u03B3', 0x64 to '\u03B4',
            0x6D to '\u03BC', 0x70 to '\u03C0', 0x73 to '\u03C3', 0x71 to '\u03B8', 0x6C to '\u03BB', 0x57 to '\u03A9',
            0x44 to '\u0394', 0x53 to '\u03A3', 0xD2 to '\u00AE', 0xD3 to '\u00A9', 0xD4 to '\u2122',
        )
    private val wingdings =
        mapOf(
            0xA7 to '\u25AA', 0x6E to '\u25A0', 0x6F to '\u25A1', 0x71 to '\u2751', 0x75 to '\u25C6', 0x76 to '\u2756',
            0x6C to '\u25CF', 0xA1 to '\u25CB', 0xA8 to '\u25FB', 0xD8 to '\u27A2', 0xE0 to '\u2192', 0xDF to '\u2190',
            0xE8 to '\u2794', 0xF0 to '\u21E8', 0xFB to '\u2717', 0xFC to '\u2713', 0xFD to '\u2612', 0xFE to '\u2611',
            0x28 to '\u260E', 0x2A to '\u2709', 0x4A to '\u263A', 0xAB to '\u2605',
        )

    fun map(
        text: String,
        font: String?,
    ): String {
        val isWingdings = font?.startsWith("Wingdings", ignoreCase = true) == true
        val isSymbol = font.equals("Symbol", ignoreCase = true)
        // Other fonts' private characters come from Symbol, by far the most common source of bullets.
        if (!isWingdings && !isSymbol && text.none { it in '\uF000'..'\uF0FF' }) return text
        return text.map { char ->
            val code = if (char in '\uF000'..'\uF0FF') char.code - 0xF000 else char.code
            when {
                char.isWhitespace() -> char
                isWingdings -> wingdings[code] ?: '\u25AA'
                isSymbol || char.code != code -> symbol[code] ?: if (code in 0x20..0x7E) code.toChar() else '\u2022'
                else -> char
            }
        }.joinToString("")
    }
}
