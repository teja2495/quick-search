package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.searchEngines.SearchEngine

/** A search engine, browser, or custom engine that can be named. [id] is its search target's. */
internal data class VoiceEngine(val id: String, val name: String) {
    /** Everything it answers to, as letters and digits only. */
    val spokenNames: Set<String> =
        (listOf(name) + otherNames[id].orEmpty()).map(::compact).filterTo(mutableSetOf(), String::isNotEmpty)

    companion object {
        fun compact(name: String): String = name.lowercase().filter(Char::isLetterOrDigit)

        /** Common short names, English names where the label is translated, and how speech recognition hears some. */
        private val otherNames =
            mapOf(
                SearchEngine.X to listOf("twitter", "x.com"),
                SearchEngine.GOOGLE_PLAY to listOf("play store", "google play store"),
                SearchEngine.GOOGLE_MAPS to listOf("google maps", "maps"),
                SearchEngine.GOOGLE_DRIVE to listOf("google drive"),
                SearchEngine.GOOGLE_PHOTOS to listOf("google photos"),
                SearchEngine.GOOGLE_TRANSLATE to listOf("google translate"),
                SearchEngine.AI_MODE to listOf("ai mode", "google ai mode"),
                SearchEngine.BRAVE to listOf("brave", "brave search"),
                SearchEngine.CLAUDE to listOf("cloud"),
                SearchEngine.WIKIPEDIA to listOf("wikipedia"),
                SearchEngine.YOU_COM to listOf("you dot com"),
                SearchEngine.FACEBOOK_MARKETPLACE to listOf("marketplace"),
                SearchEngine.KAGI_ASSISTANT to listOf("kagi assistant"),
            ).mapKeys { it.key.name }
    }
}

/** Understands searches that name where to look: "search on Google for …", "…, check on YouTube". */
internal object VoiceEngineRules {
    private fun pattern(regex: String) = Regex(regex, RegexOption.IGNORE_CASE)

    private const val ON = """(?:on|in|using|via|with)(?: the)?"""
    private const val IT = """(?:(?:for )?(?:it|this|that)|up)"""
    private val leadingVerb = pattern("""^(?:search(?: for)?|look up|look for)\s+""")
    private val justAPronoun = pattern("""^(?:$IT ?)+$""")

    /** What is left of a question about the engine itself, as in "how do I search on Google". */
    private val unfinished = pattern("""(?:^|\s)(?:i|you|we|they|people|to|can|do|does|should|the|my|me|on)$""")
    private val separators = charArrayOf(' ', ',', '.', '?', '!', ';', ':')

    /** Shortest "google …" taken as a search, so "google calendar" still finds the app. */
    private const val MIN_GOOGLED_WORDS = 3

    fun match(text: String, engines: List<VoiceEngine>): VoiceIntent.SearchOn? {
        val byName = engines.flatMap { engine -> engine.spokenNames.map { it to engine } }.toMap()
        if (byName.isEmpty()) return null
        // Longest first and never given back, so "google maps" isn't read as Google.
        val names =
            byName.keys.sortedByDescending(String::length).joinToString("|") { name ->
                name.map { Regex.escape(it.toString()) }.joinToString("""[ .\-]?""")
            }
        val engine = """((?>$names))(?![\p{L}\p{N}])"""

        fun search(match: MatchResult?, engineGroup: Int, queryGroup: Int): VoiceIntent.SearchOn? {
            val named = byName[VoiceEngine.compact(match?.groupValues?.get(engineGroup) ?: return null)] ?: return null
            val query = match.groupValues[queryGroup].trim(*separators).replace(leadingVerb, "")
            return if (query.isEmpty() || justAPronoun.matches(query) || unfinished.containsMatchIn(query)) null else VoiceIntent.SearchOn(named.id, query)
        }

        // "search for this on google why is the sky blue", "look up on youtube how to tie a tie"
        search(
            pattern("""^(?:search|look|check|find|ask)(?: $IT)* $ON $engine[\s,.:;?]+(?:(?:for|about) )?(.+)$""").find(text),
            engineGroup = 1,
            queryGroup = 2,
        )?.let { return it }
        // "search google for …", "ask chatgpt …"
        search(pattern("""^(?:search|check) $engine (?:for|about) (.+)$""").find(text), 1, 2)?.let { return it }
        search(pattern("""^ask $engine[\s,]+(?:(?:to|about|for) )?(.+)$""").find(text), 1, 2)?.let { return it }
        // "why is the sky blue, check on google", "…, ask chatgpt"
        search(
            pattern(
                """^(.+?)[\s,.?!;:]+(?:and |then )?(?:please |can you |could you )?""" +
                    """(?:check|search|look|find|ask|google)(?: $IT)*(?: $ON)? $engine$""",
            ).find(text),
            engineGroup = 2,
            queryGroup = 1,
        )?.let { return it }
        // "find lofi beats on youtube", "directions to the airport on waze"
        search(
            pattern(
                """^(?:search(?: for)?|find(?: me)?|look (?:up|for)|check|show(?: me)?|play|watch|listen to|open|buy|""" +
                    """google|translate|navigate to|take me to|(?:get )?directions to|get) (.+) $ON $engine$""",
            ).find(text),
            engineGroup = 2,
            queryGroup = 1,
        )?.let { return it }
        return googled(text, pattern("""^$engine (?:for )?(.+)$"""), byName)
    }

    /** "google why is the sky blue" */
    private fun googled(text: String, rule: Regex, byName: Map<String, VoiceEngine>): VoiceIntent.SearchOn? {
        val (_, name, query) = rule.find(text)?.groupValues ?: return null
        val engine = byName[VoiceEngine.compact(name)]?.takeIf { it.id == SearchEngine.GOOGLE.name } ?: return null
        val isSearch = query.split(' ').size >= MIN_GOOGLED_WORDS || VoiceIntentRules.isQuestion(query)
        return if (isSearch) VoiceIntent.SearchOn(engine.id, query) else null
    }

    /** Reads "Google | why is the sky blue", the form the text model is asked for. */
    fun parse(detail: String, engines: List<VoiceEngine>): VoiceIntent.SearchOn? {
        val name = VoiceEngine.compact(detail.substringBefore('|'))
        val query = detail.substringAfter('|', "").trim().takeIf(String::isNotEmpty) ?: return null
        return engines.firstOrNull { name in it.spokenNames }?.let { VoiceIntent.SearchOn(it.id, query) }
    }
}
