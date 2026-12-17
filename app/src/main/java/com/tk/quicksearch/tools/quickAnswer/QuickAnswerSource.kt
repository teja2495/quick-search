package com.tk.quicksearch.tools.quickAnswer

/** Where Quick Answer (the built-in DIRECT_SEARCH engine) gets its answers from. */
enum class QuickAnswerSource(
    val storageValue: String,
) {
    /** Free article summaries from the Wikipedia API; needs no API key. */
    WIKIPEDIA("wikipedia"),

    /** The configured AI provider, as AI Search worked before Quick Answer. */
    AI_PROVIDER("ai_provider"),
    ;

    companion object {
        fun fromStorageValue(value: String?): QuickAnswerSource? = entries.firstOrNull { it.storageValue == value }

        /**
         * Source for a user who never chose one: anyone who already set up an AI provider keeps AI
         * answers, everyone else starts on Wikipedia.
         */
        fun defaultFor(hasApiKey: Boolean): QuickAnswerSource = if (hasApiKey) AI_PROVIDER else WIKIPEDIA

        /**
         * The source Quick Answer uses. A source the user picked stays, unless it is the AI provider
         * and no API key is set. Without a pick it follows the key: adding one switches to AI answers.
         */
        fun resolve(
            chosen: QuickAnswerSource?,
            hasApiKey: Boolean,
        ): QuickAnswerSource = chosen?.takeIf { it.isAvailable(hasApiKey) } ?: defaultFor(hasApiKey)
    }
}

/** Quick Answer works with Wikipedia, or with the AI provider once an API key is set. */
fun QuickAnswerSource.isAvailable(hasApiKey: Boolean): Boolean = this == QuickAnswerSource.WIKIPEDIA || hasApiKey
