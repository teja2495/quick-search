package com.tk.quicksearch.search.voiceAssistant

/** Turns spoken numbers, durations, and math into the form the tools read. */
internal object SpokenNumbers {
    private val units =
        listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
            "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        ).withIndex().associate { (value, word) -> word to value.toLong() }
    private val tens =
        listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
            .withIndex()
            .associate { (index, word) -> word to (index + 2) * 10L }
    private val scales = mapOf("thousand" to 1_000L, "million" to 1_000_000L, "billion" to 1_000_000_000L)

    private val whitespace = Regex("""\s+""")
    private val tensHyphen = Regex("""\b(${tens.keys.joinToString("|")})-(?=[a-z])""")

    /** Replaces number words with digits: "twenty five minutes" becomes "25 minutes". */
    fun digitize(text: String): String {
        val words = text.trim().lowercase().replace(tensHyphen, "$1 ").split(whitespace)
        val output = mutableListOf<String>()
        var index = 0
        while (index < words.size) {
            val number = readNumber(words, index)
            if (number == null) {
                output += words[index++]
            } else {
                output += number.first
                index = number.second
            }
        }
        return output.joinToString(" ")
    }

    /** The number starting at [start] as digits, and the index after it. Digits followed by a scale count too. */
    private fun readNumber(words: List<String>, start: Int): Pair<String, Int>? {
        var index = start
        var total = 0L
        var group = 0L
        var last = Last.NONE
        while (index < words.size) {
            val word = words[index]
            val unit = units[word]
            val ten = tens[word]
            val scale = scales[word]
            when {
                unit != null && (last == Last.NONE || last == Last.SCALE || (last == Last.TENS && unit in 1..9)) -> {
                    group += unit
                    last = Last.UNIT
                }
                ten != null && (last == Last.NONE || last == Last.SCALE) -> {
                    group += ten
                    last = Last.TENS
                }
                word == "hundred" && group in 1..99 && last != Last.SCALE -> {
                    group *= 100
                    last = Last.SCALE
                }
                scale != null && group > 0 -> {
                    total += group * scale
                    group = 0
                    last = Last.SCALE
                }
                last == Last.NONE && index + 1 < words.size && word.toLongOrNull()?.takeIf { it in 1..999_999 } != null &&
                    (words[index + 1] in scales || words[index + 1] == "hundred") -> {
                    group = word.toLong()
                    last = Last.UNIT
                }
                word == "and" && last == Last.SCALE && words.getOrNull(index + 1).let { it in units || it in tens } -> Unit
                else -> break
            }
            index++
        }
        if (last == Last.NONE) return null
        val whole = (total + group).toString()
        val decimals = mutableListOf<String>()
        if (words.getOrNull(index) == "point") {
            var next = index + 1
            while (next < words.size) {
                val digit = units[words[next]]?.takeIf { it <= 9 } ?: break
                decimals += digit.toString()
                next++
            }
            if (decimals.isNotEmpty()) index = next
        }
        return (if (decimals.isEmpty()) whole else "$whole.${decimals.joinToString("")}") to index
    }

    private enum class Last { NONE, UNIT, TENS, SCALE }

    private const val MAX_TIMER_SECONDS = 24 * 60 * 60L
    private const val AMOUNT = """(\d+(?:\.\d+)?)"""
    private val halfHour = Regex("""\b(?:a )?half (?:an |a )?hour\b""")
    private val halfMinute = Regex("""\b(?:a )?half (?:a )?minute\b""")
    private val andAHalf = Regex("""\b(\d+) (hour|minute)s? and a half\b""")
    private val amountAndAHalf = Regex("""\b(\d+) and a half (hour|minute)s?\b""")
    private val article = Regex("""\ban? (?=hour|minute|second)""")
    private val durationPart = Regex("""$AMOUNT\s*-?\s*(hours?|hrs?|h|minutes?|mins?|seconds?|secs?)\b""")
    private val durationJoiners = Regex("""[\s,]+|\band\b""")

    /** The length of a spoken duration such as "an hour and twenty minutes", or null when [text] is anything else. */
    fun durationSeconds(text: String): Int? {
        val normalized =
            digitize(text.replace(halfHour, "30 minutes").replace(halfMinute, "30 seconds"))
                .replace(article, "1 ")
                .replace(andAHalf, "$1.5 $2")
                .replace(amountAndAHalf, "$1.5 $2")
        val parts = durationPart.findAll(normalized).toList()
        if (parts.isEmpty()) return null
        if (normalized.replace(durationPart, "").replace(durationJoiners, "").isNotEmpty()) return null
        val seconds =
            parts.sumOf { part ->
                val unitSeconds =
                    when (part.groupValues[2].first()) {
                        'h' -> 3600.0
                        'm' -> 60.0
                        else -> 1.0
                    }
                part.groupValues[1].toDouble() * unitSeconds
            }.toLong()
        return seconds.takeIf { it in 1..MAX_TIMER_SECONDS }?.toInt()
    }

    private const val OPERAND = """(?<=[\d)%])"""
    private val mathReplacements =
        listOf(
            Regex("""$OPERAND\s*(?:multiplied by|times|x)\s*(?=[\d(])""") to "*",
            Regex("""$OPERAND\s*(?:divided by|over)\s*(?=[\d(])""") to "/",
            Regex("""$OPERAND\s*plus\s*(?=[\d(])""") to "+",
            Regex("""$OPERAND\s*minus\s*(?=[\d(])""") to "-",
            Regex("""$OPERAND\s*(?:to the power of|raised to)\s*(?=[\d(])""") to "^",
            Regex("""$OPERAND\s*squared\b""") to "^2",
            Regex("""$OPERAND\s*cubed\b""") to "^3",
            Regex("""$OPERAND\s*per ?cent\b""") to "%",
        )
    private val thousandsSeparator = Regex("""(?<=\d),(?=\d{3}\b)""")

    /** Replaces spoken operators between numbers: "five times three" becomes "5*3". */
    fun mathExpression(text: String): String =
        mathReplacements.fold(digitize(text).replace(thousandsSeparator, "")) { expression, (pattern, symbol) ->
            expression.replace(pattern, symbol)
        }
}
