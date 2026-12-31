package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import com.tk.quicksearch.tools.aiTools.CurrencyConversionIntentParser
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.notificationSummary.NotificationSummaryIntentParser
import com.tk.quicksearch.tools.setAlarm.SetAlarmHandler
import com.tk.quicksearch.tools.speedTest.SpeedTestIntentParser
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Understands clearly phrased requests on the device. Anything else comes back as [VoiceIntent.Question] or
 * [VoiceIntent.Unclear], for the AI models or the plain search to handle.
 */
internal object VoiceIntentRules {
    private fun pattern(regex: String) = Regex(regex, RegexOption.IGNORE_CASE)

    private const val WHAT_IS = """(?:what(?:'s|s| is| are| was)|tell me|show me|give me|check|get)"""

    private val politePrefix =
        pattern(
            """^(?:(?:hey|hi|ok|okay|please|so|um|uh|can you|could you|would you|will you|can i|i want to|""" +
                """i want you to|i need to|i need you to|i'd like to|i would like to|let's)[,\s]+)+""",
        )
    private val politeSuffix = pattern("""[,\s]+(?:please|for me|thanks|thank you)$""")
    private val endPunctuation = Regex("""[\s.?!,;:]+$""")
    private val whitespace = Regex("""\s+""")
    private val leadingArticle = pattern("""^(?:the|my|a|an)\s+""")

    private val questionStart =
        pattern(
            """^(?:what|what's|whats|who|who's|whos|whose|whom|when|when's|where|where's|why|how|how's|which|is|are|""" +
                """am|was|were|do|does|did|can|could|should|would|will|has|have|had|tell me|explain|describe|""" +
                """compare|recommend|suggest|translate|write)\b""",
        )

    /** The words without greetings, politeness, or the punctuation speech recognition adds. */
    fun clean(transcript: String): String {
        val text = transcript.replace('’', '\'').trim().replace(whitespace, " ").replace(endPunctuation, "")
        val trimmed = text.replace(politePrefix, "").replace(politeSuffix, "").replace(endPunctuation, "")
        return trimmed.ifBlank { text }
    }

    fun isQuestion(transcript: String): Boolean =
        transcript.trimEnd().endsWith('?') || questionStart.containsMatchIn(clean(transcript))

    fun match(
        transcript: String,
        now: ZonedDateTime = ZonedDateTime.now(),
        engines: List<VoiceEngine> = emptyList(),
    ): VoiceIntent {
        val text = clean(transcript)
        VoiceContactRules.match(text)?.let { return it }
        val action = deviceAction(text, now)
        // "open cat videos on YouTube" names an engine, but a reminder to check one doesn't search it.
        if (action == null || action is VoiceIntent.Open) VoiceEngineRules.match(text, engines)?.let { return it }
        return action
            ?: tool(text, now)
            ?: extension(text)
            ?: placeFinder(text)
            ?: find(text)
            ?: if (isQuestion(transcript)) VoiceIntent.Question else VoiceIntent.Unclear
    }

    // Actions

    private const val TIMER = """(?:timer|countdown)"""
    private val timerPatterns =
        listOf(
            pattern("""^(?:(?:set|start|create|make|begin) )?(?:an? |the )?$TIMER (?:for|of) (.+)$"""),
            pattern("""^(?:(?:set|start|create|make|begin) )?(?:an? |the )?(.+?) $TIMER$"""),
            pattern("""^(?:count ?down) (?:from )?(.+)$"""),
        )
    private val alarmPattern =
        pattern("""^(?:(?:set|create|add|make) )?(?:an? |my |the )?alarm (?:(?:for|at|to) )?(.+)$""")
    private val wakePattern = pattern("""^wake me(?: up)?(?: at)? (.+)$""")
    private val remindMePattern = pattern("""^remind me (.+)$""")
    private val remindMeFiller = pattern("""^(?:to|about|that|of)\s+""")
    private val reminderPattern =
        pattern("""^(?:set|create|add|make)(?: an?)?(?: new)? reminder (?:(?:to|for|about|that) )?(.+)$""")
    private val notePatterns =
        listOf(
            pattern(
                """^(?:take|make|create|write|add|save)(?: down)?(?: an?)?(?: new| quick)? note""" +
                    """(?: that says| saying| that| about| to)? (.+)$""",
            ),
            pattern("""^note (?:down |that )(.+)$"""),
            pattern("""^(?:jot|write) down (?:that )?(.+)$"""),
        )
    private val callPatterns =
        listOf(
            pattern("""^(?:make|place) a(?: phone)? call to (.+)$"""),
            pattern("""^give (.+?) a(?: phone)? (?:call|ring)$"""),
            pattern("""^(?:call|phone|dial|ring) (?:up )?(.+)$"""),
        )
    private const val BODY = """(?: (?:saying|that says) (.+))?"""
    private val messagePatterns =
        listOf(
            pattern("""^send an? (?:text|message|sms|text message)(?: to)? (.+?)$BODY$"""),
            pattern("""^(?:text|message|sms) (.+?)$BODY$"""),
        )
    private val turnPrefixPattern = pattern("""^(?:turn|switch) (on|off) (.+)$""")
    private val turnSuffixPattern = pattern("""^(?:turn|switch) (.+) (on|off)$""")
    private val enablePattern = pattern("""^(enable|disable|activate|deactivate) (.+)$""")
    private val openPattern = pattern("""^(?:open|launch|start|run|go to)(?: up)? (.+)$""")
    private val appSuffix = pattern("""\s+(?:app|application)$""")

    private fun deviceAction(text: String, now: ZonedDateTime): VoiceIntent? {
        if (isSpeedTest(text)) return VoiceIntent.Tool(VoiceTool.SPEED_TEST, SPEED_TEST_QUERY)
        timerPatterns.firstNotNullOfOrNull { rule -> rule.group(text)?.let(SpokenNumbers::durationSeconds) }
            ?.let { return VoiceIntent.StartTimer(it) }
        (alarmPattern.group(text) ?: wakePattern.group(text))?.let { time -> alarm(time, now) }?.let { return it }
        remindMePattern.group(text)?.let { return VoiceIntent.CreateReminder(it.replace(remindMeFiller, "")) }
        reminderPattern.group(text)?.let { return VoiceIntent.CreateReminder(it) }
        notePatterns.firstNotNullOfOrNull { it.group(text) }?.let { return VoiceIntent.CreateNote(it) }
        callPatterns.firstNotNullOfOrNull { it.group(text) }?.let { return VoiceIntent.Call(it.withoutArticle()) }
        messagePatterns.firstNotNullOfOrNull { it.find(text) }?.let { match ->
            return VoiceIntent.Message(
                name = match.groupValues[1].withoutArticle(),
                body = match.groupValues[2].takeIf(String::isNotBlank),
            )
        }
        turnPrefixPattern.find(text)?.let { match ->
            return VoiceIntent.Toggle(match.groupValues[2].withoutArticle(), match.groupValues[1].isOn())
        }
        turnSuffixPattern.find(text)?.let { match ->
            return VoiceIntent.Toggle(match.groupValues[1].withoutArticle(), match.groupValues[2].isOn())
        }
        enablePattern.find(text)?.let { match ->
            return VoiceIntent.Toggle(match.groupValues[2].withoutArticle(), match.groupValues[1].isOn())
        }
        return openPattern.group(text)?.let { name ->
            VoiceIntent.Open(name.withoutArticle().replace(appSuffix, ""))
        }
    }

    private fun String.isOn() = lowercase() in setOf("on", "enable", "activate")

    private fun String.withoutArticle() = replace(leadingArticle, "")

    private fun Regex.group(text: String): String? = find(text)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty)

    private val relativeTime = pattern("""^(?:in|after) (.+)$""")
    private val spokenClock = Regex("""^(\d{1,2})(?: (\d{2}))?(?: ?(am|pm|a\.m\.?|p\.m\.?))?$""")
    private val spokenDayPart = pattern("""\s+(?:in the (morning|afternoon|evening)|at (night))$""")
    private val onTheHour = pattern("""\s+o'? ?clock\b""")

    private fun alarm(phrase: String, now: ZonedDateTime): VoiceIntent.SetAlarm? {
        relativeTime.group(phrase)?.let(SpokenNumbers::durationSeconds)?.let { seconds ->
            return VoiceIntent.SetAlarm(now.toLocalTime().plusSeconds(seconds.toLong()).withSecond(0).withNano(0))
        }
        val spoken = SpokenNumbers.digitize(phrase).replace(onTheHour, "")
        clockTime(spoken)?.let { return VoiceIntent.SetAlarm(it) }
        val schedule = ReminderNaturalLanguageParser.parse(spoken, now.toInstant(), now.zone) ?: return null
        val time = schedule.time ?: return null
        // The clock app rings at the next such time, which is only right when nothing else was asked for.
        val next = now.toLocalDate().plusDays(if (time.isAfter(now.toLocalTime())) 0 else 1)
        val isNext = schedule.repeat == null && schedule.date == next
        return VoiceIntent.SetAlarm(time, needsReview = !isNext)
    }

    private fun clockTime(spoken: String): LocalTime? {
        val dayPart = spokenDayPart.find(spoken)
        val bare = if (dayPart == null) spoken else spoken.removeRange(dayPart.range)
        val meridiem =
            when {
                dayPart == null -> null
                dayPart.groupValues[1].equals("morning", ignoreCase = true) -> "am"
                else -> "pm"
            }
        when (bare) {
            "noon", "midday" -> return LocalTime.NOON
            "midnight" -> return LocalTime.MIDNIGHT
        }
        val match = spokenClock.find(bare.replace(':', ' ')) ?: return SetAlarmHandler.detectAlarmTime(spoken)
        val hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        val half = match.groupValues[3].take(1).ifEmpty { meridiem?.take(1).orEmpty() }
        if (minute > 59) return null
        return when {
            half.isEmpty() -> if (hour <= 23) LocalTime.of(hour, minute) else null
            hour !in 1..12 -> null
            else -> LocalTime.of(hour % 12 + if (half == "p") 12 else 0, minute)
        }
    }

    // Tools

    internal const val SPEED_TEST_QUERY = "speed test"
    internal const val NOTIFICATION_SUMMARY_QUERY = NotificationSummaryIntentParser.DEFAULT_QUERY

    private val speedTestPattern =
        pattern(
            """^(?:(?:run|do|start|check|test|perform|$WHAT_IS)(?: an?| my| the)? )?""" +
                """(?:(?:internet|network|connection|wi-?fi) speed(?: ?test)?|speed ?test)$|""" +
                """^how fast is (?:my|the) (?:internet|network|connection|wi-?fi)(?: connection)?$""",
        )
    private val notificationPattern =
        pattern(
            """^(?:summari[sz]e|read|check|$WHAT_IS)(?: me)?(?: all)?(?: of)?(?: my| the)?""" +
                """(?: new| unread| recent| latest)? notifications$|^what did i miss$|""" +
                """^(?:do i have|are there)(?: any)?(?: new| unread)? notifications$""",
        )

    private const val WHEN =
        """(?:right now|now|today|tonight|tomorrow|currently|outside|later|this (?:week|weekend|morning|""" +
            """afternoon|evening)|next week|like)"""
    private const val WEATHER_WORD = """(?:weather(?: forecast)?|temperature|forecast)"""
    private val weatherPattern =
        pattern(
            """^(?:(?:$WHAT_IS|how(?:'s| is)|what(?:'s| is) the|what will|how will)(?: me)? )?(?:the )?(?:current )?""" +
                """$WEATHER_WORD(?: be| going to be)?(?: $WHEN)*(?: (?:in|for|at) (.+?))?(?: $WHEN)*$""",
        )
    private val rainPattern =
        pattern(
            """^(?:is it|will it|is it going to|will there be|do i need|should i (?:take|bring|carry))""" +
                """(?: be)?(?: an?)? (?:rain(?:ing|y)?|snow(?:ing|y)?|sunny|cloudy|windy|hot|cold|warm|umbrella|""" +
                """jacket)(?: $WHEN)*(?: (?:in|at) (.+?))?(?: $WHEN)*$""",
        )
    private val hotPattern =
        pattern("""^how (?:hot|cold|warm) (?:is it|will it be)(?: $WHEN)*(?: (?:in|at) (.+?))?(?: $WHEN)*$""")
    private val onlyWhen = pattern("""^(?:the )?$WHEN$""")

    private val clockPattern =
        pattern(
            """^(?:(?:what time is it|what(?:'s| is) the(?: current| local)? time|(?:current |local )?time|""" +
                """(?:tell|give) me the time)(?: right now| now)?) in (.+?)(?: right now| now)?$""",
        )

    private val dictionaryPatterns =
        listOf(
            pattern("""^what (?:does|do|is)(?: the word)? (.+?) mean$"""),
            pattern("""^(?:$WHAT_IS )?(?:the )?(?:definition|meaning) of (?:the word )?(.+)$"""),
            pattern("""^define (?:the word )?(.+)$"""),
        )
    private val notDictionary = pattern("""^(?:life|this|that|it|my .+)$""")

    private val currencyLead = pattern("""^(?:how much (?:is|are)|$WHAT_IS|convert|change|exchange)\s+""")
    private val howManyPattern =
        pattern("""^how (?:many|much) (.+?) (?:are there in|is in|are in|is|are|in|makes?|equals?) (.+)$""")

    private val oneUnit = pattern("""^(?:an?|one)\s+""")

    private fun isSpeedTest(text: String) = SpeedTestIntentParser.matches(text) || speedTestPattern.matches(text)

    private fun tool(text: String, now: ZonedDateTime): VoiceIntent.Tool? {
        if (NotificationSummaryIntentParser.matches(text) || notificationPattern.matches(text)) {
            return VoiceIntent.Tool(VoiceTool.NOTIFICATION_SUMMARY, NOTIFICATION_SUMMARY_QUERY)
        }
        weather(text)?.let { return it }
        clockPattern.group(text)?.let { return VoiceIntent.Tool(VoiceTool.WORLD_CLOCK, "time in $it") }
        dictionaryPatterns.firstNotNullOfOrNull { it.group(text) }
            ?.takeIf { word -> word.split(' ').size <= MAX_DICTIONARY_WORDS && !notDictionary.matches(word) }
            ?.let { return VoiceIntent.Tool(VoiceTool.DICTIONARY, "define $it") }
        return conversions(text)
            .firstOrNull { CurrencyConversionIntentParser.parseConfirmed(it) != null }
            ?.let { VoiceIntent.Tool(VoiceTool.CURRENCY, it) }
    }

    private const val MAX_DICTIONARY_WORDS = 3

    private fun weather(text: String): VoiceIntent.Tool? {
        val match =
            listOf(weatherPattern, rainPattern, hotPattern).firstNotNullOfOrNull { it.matchEntire(text) } ?: return null
        val place = match.groupValues[1].trim().takeIf { it.isNotEmpty() && !onlyWhen.matches(it) }
        return VoiceIntent.Tool(VoiceTool.WEATHER, if (place == null) "weather" else "weather in $place")
    }

    /** "how many miles are in 10 km" and "convert ten dollars to euros" as "10 km to miles", "10 dollars to euros". */
    private fun conversions(text: String): List<String> =
        buildList {
            howManyPattern.find(text)?.let { match ->
                val amount = match.groupValues[2].replace(oneUnit, "1 ")
                add("${SpokenNumbers.digitize(amount)} to ${match.groupValues[1].lowercase()}")
            }
            add(SpokenNumbers.digitize(text.replace(currencyLead, "").replace(oneUnit, "1 ")))
        }

    private val inlineLead =
        pattern("""^(?:how much (?:is|are)|how many(?= days| weeks| months| years)|$WHAT_IS|calculate|compute|convert|solve)\s*""")

    /** The forms of [transcript] a calculator, unit converter, or date tool may be able to read, best first. */
    fun inlineToolQueries(transcript: String): List<String> {
        val text = clean(transcript)
        val bare = text.replace(inlineLead, "").trim()
        return (listOf(SpokenNumbers.mathExpression(bare)) + conversions(text) + bare)
            .filter(String::isNotBlank)
            .distinct()
    }

    // Extensions and places

    private val extensionPatterns =
        listOf(
            ExtensionType.BOOKS to
                pattern("""^(?:who wrote|who(?:'s| is) the author of) (?:the (?:book|novel) )?(.+)$"""),
            ExtensionType.BOOKS to
                pattern(
                    """^(?:(?:find|search for|search|look up|show me|tell me about) )?(?:the |a )?(?:book|novel)s? """ +
                        """(?:called |named |titled |about |by )?(.+)$""",
                ),
            ExtensionType.BOOKS to pattern("""^(?:find |search for |show me )?books (?:by|about) (.+)$"""),
            ExtensionType.MOVIES_TV to
                pattern(
                    """^(?:who (?:directed|starred in|stars in|acted in|is in the cast of)|(?:$WHAT_IS )?(?:the )?cast of|""" +
                        """$WHAT_IS the (?:imdb )?rating of) (?:the (?:movie|film|show|series) )?(.+)$""",
                ),
            ExtensionType.MOVIES_TV to
                pattern(
                    """^(?:(?:find|search for|search|look up|show me|tell me about) )?(?:the |a )?""" +
                        """(?:movie|film|tv show|tv series|web series) (?!theat|times|tickets)(?:called |named |titled |about )?(.+)$""",
                ),
            ExtensionType.GITHUB to
                pattern(
                    """^(?:(?:find|search for|search|look up|show me|look for) )?(?:the )?""" +
                        """(?:git ?hub(?: (?:repo|repository|project)s?)?|repo|repository)(?: for| called| named)? (.+)$""",
                ),
            ExtensionType.GITHUB to
                pattern("""^(?:(?:find|search for|search|look up|show me|look for) )?(.+?) on git ?hub$"""),
            ExtensionType.GAMES to
                pattern(
                    """^(?:(?:find|search for|search|look up|show me|tell me about) )?(?:the |a )?""" +
                        """(?:video game|pc game|steam game)s? (?:called |named |titled |about )?(.+)$""",
                ),
            ExtensionType.GAMES to
                pattern("""^(?:(?:find|search for|search|look up|show me|look for) )?(.+?) on steam$"""),
        )
    private val bookAsVerb = pattern("""^book (?:an?|the|me|my|some|tickets?|\d+)\b""")

    private fun extension(text: String): VoiceIntent.Extension? {
        if (bookAsVerb.containsMatchIn(text) || nearbyPattern.containsMatchIn(text)) return null
        return extensionPatterns.firstNotNullOfOrNull { (type, rule) ->
            rule.group(text)?.let { VoiceIntent.Extension(type, it) }
        }
    }

    private val nearbyPattern =
        pattern("""\b(?:near me|nearby|near here|around here|around me|close by|(?:the |my )?(?:nearest|closest) \w+)\b""")
    private val placeLead = pattern("""^(?:where(?:'s| is| are)|find(?: me)?|show me|search for|look for|$WHAT_IS)\s+""")

    private fun placeFinder(text: String): VoiceIntent.Tool? {
        if (!nearbyPattern.containsMatchIn(text)) return null
        return VoiceIntent.Tool(VoiceTool.PLACE_FINDER, text.replace(placeLead, ""))
    }

    private val findPattern =
        pattern("""^(?:find|search(?: for)?|look(?: up| for)|show(?: me)?|where(?:'s| is) my)(?: my| the)? (.+)$""")

    private fun find(text: String): VoiceIntent.Find? = findPattern.group(text)?.let { VoiceIntent.Find(it) }
}
