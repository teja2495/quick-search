package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.contacts.models.ContactButtonAction

/** An app, or email, a person can be reached with. The actions are null when it can't do that. */
internal enum class VoiceContactApp(
    val spokenName: String,
    val message: ContactButtonAction?,
    val call: ContactButtonAction?,
    val videoCall: ContactButtonAction?,
) {
    // The order is also the one tried for a video call that names no app.
    WHATSAPP(
        "WhatsApp",
        ContactButtonAction.WHATSAPP_MESSAGE,
        ContactButtonAction.WHATSAPP_CALL,
        ContactButtonAction.WHATSAPP_VIDEO_CALL,
    ),
    MEET("Google Meet", null, ContactButtonAction.GOOGLE_MEET, ContactButtonAction.GOOGLE_MEET),
    TELEGRAM(
        "Telegram",
        ContactButtonAction.TELEGRAM_MESSAGE,
        ContactButtonAction.TELEGRAM_CALL,
        ContactButtonAction.TELEGRAM_VIDEO_CALL,
    ),
    SIGNAL(
        "Signal",
        ContactButtonAction.SIGNAL_MESSAGE,
        ContactButtonAction.SIGNAL_CALL,
        ContactButtonAction.SIGNAL_VIDEO_CALL,
    ),
    WHATSAPP_BUSINESS(
        "WhatsApp Business",
        ContactButtonAction.WHATSAPP_BUSINESS_MESSAGE,
        ContactButtonAction.WHATSAPP_BUSINESS_CALL,
        ContactButtonAction.WHATSAPP_BUSINESS_VIDEO_CALL,
    ),
    EMAIL("email", ContactButtonAction.EMAIL, null, null),
    ;

    fun action(kind: VoiceIntent.Reach.Kind): ContactButtonAction? =
        when (kind) {
            VoiceIntent.Reach.Kind.MESSAGE -> message
            VoiceIntent.Reach.Kind.CALL -> call
            VoiceIntent.Reach.Kind.VIDEO_CALL -> videoCall
        }
}

/** Understands reaching someone in an app: "call Sam on WhatsApp", "email Sam saying hello". */
internal object VoiceContactRules {
    private fun pattern(regex: String) = Regex(regex, RegexOption.IGNORE_CASE)

    private const val APP = """(what'?s ?app business|what'?s ?app|telegram|signal|google meet|meet)"""
    private const val ON = """(?:on|in|via|through|using|over|with)(?: my)?"""
    private const val VERB =
        """(video ?call|video ?chat with|voice ?call|audio ?call|call|phone|ring|message|text|msg|dm|open|chat with)"""
    private const val NOUN = """(video ?call|video ?chat|voice ?call|audio ?call|phone call|call|message|text|chat|conversation)"""
    private const val START = """(?:send|make|place|start|begin|open)(?: an?| the)?"""
    private const val BODY = """(?: (?:saying|that says) (.+))?"""

    /** Each pattern with its groups for the kind, the person, the app, and the text. */
    private class Rule(regex: String, val kind: Int?, val name: Int, val app: Int?, val body: Int? = null) {
        val pattern = pattern(regex)
    }

    private val rules =
        listOf(
            Rule("""^$VERB (.+?) $ON $APP$BODY$""", kind = 1, name = 2, app = 3, body = 4),
            Rule("""^$VERB $ON $APP (?:to |with )?(.+?)$BODY$""", kind = 1, name = 3, app = 2, body = 4),
            Rule("""^$START $NOUN (?:to|with) (.+?) $ON $APP$BODY$""", kind = 1, name = 2, app = 3, body = 4),
            Rule("""^$START $NOUN $ON $APP (?:to|with) (.+?)$BODY$""", kind = 1, name = 3, app = 2, body = 4),
            Rule("""^$START $APP $NOUN (?:to|with) (.+?)$BODY$""", kind = 2, name = 3, app = 1, body = 4),
            Rule("""^(?:send|give) (.+?) an? $NOUN $ON $APP$BODY$""", kind = 2, name = 1, app = 3, body = 4),
            Rule("""^(?:send|give) (.+?) an? $APP $NOUN$BODY$""", kind = 3, name = 1, app = 2, body = 4),
            Rule("""^send (?:an? )?$APP to (.+?)$BODY$""", kind = null, name = 2, app = 1, body = 3),
            Rule("""^$APP $VERB (.+?)$BODY$""", kind = 2, name = 3, app = 1, body = 4),
            Rule("""^(video ?call|video ?chat with) (.+)$""", kind = 1, name = 2, app = null),
            Rule("""^$START (video ?call|video ?chat) (?:to|with) (.+)$""", kind = 1, name = 2, app = null),
        )

    /** "whatsapp Sam". Not for names that are also words, as in "signal strength". */
    private val appAsVerb = pattern("""^(what'?s ?app|telegram) (.+?)$BODY$""")

    private const val EMAIL_BODY = """(?: (?:on|in|via|with|using|from) g ?mail)?(?: (?:saying|that says|about) (.+))?"""
    private val emailPatterns =
        listOf(
            pattern("""^(?:send|write|compose|draft|start)(?: an?)?(?: new)? e-?mail to (.+?)$EMAIL_BODY$"""),
            pattern("""^(?:send|write) (.+?) an e-?mail$EMAIL_BODY$"""),
        )
    private val emailAsVerb = pattern("""^e-?mail (?:to )?(.+?)$EMAIL_BODY$""")

    private val spokenBody = pattern("""^(.+?) (?:saying|that says) (.+)$""")
    private val chatSuffix = pattern("""(?:'s)? (?:chat|conversation|messages?)$""")
    private val leadingArticle = pattern("""^(?:the|my)\s+""")

    fun match(text: String): VoiceIntent.Reach? {
        rules.forEach { rule ->
            val groups = rule.pattern.find(text)?.groupValues ?: return@forEach
            return reach(
                kind = rule.kind?.let { kindOf(groups[it]) } ?: VoiceIntent.Reach.Kind.MESSAGE,
                app = rule.app?.let { appOf(groups[it]) },
                name = groups[rule.name],
                body = rule.body?.let { groups[it] },
            )
        }
        appAsVerb.find(text)?.groupValues?.let { (_, app, name, body) ->
            return reach(VoiceIntent.Reach.Kind.MESSAGE, appOf(app), name, body, isCertain = body.isNotBlank())
        }
        emailPatterns.firstNotNullOfOrNull { it.find(text) }?.groupValues?.let { (_, name, body) ->
            return reach(VoiceIntent.Reach.Kind.MESSAGE, VoiceContactApp.EMAIL, name, body)
        }
        return emailAsVerb.find(text)?.groupValues?.let { (_, name, body) ->
            reach(VoiceIntent.Reach.Kind.MESSAGE, VoiceContactApp.EMAIL, name, body, isCertain = body.isNotBlank())
        }
    }

    private fun reach(
        kind: VoiceIntent.Reach.Kind,
        app: VoiceContactApp?,
        name: String,
        body: String?,
        isCertain: Boolean = true,
    ): VoiceIntent.Reach {
        // The text can also come before the app: "message Sam saying hi on WhatsApp".
        val said = spokenBody.find(name)
        val person = (said?.groupValues?.get(1) ?: name).trim().replace(chatSuffix, "").replace(leadingArticle, "")
        return VoiceIntent.Reach(
            kind = kind,
            app = app,
            name = person,
            body = said?.groupValues?.get(2) ?: body?.takeIf(String::isNotBlank),
            isCertain = isCertain,
        )
    }

    private fun kindOf(spoken: String): VoiceIntent.Reach.Kind {
        val word = spoken.lowercase()
        return when {
            word.startsWith("video") -> VoiceIntent.Reach.Kind.VIDEO_CALL
            word.contains("call") || word == "phone" || word == "ring" -> VoiceIntent.Reach.Kind.CALL
            else -> VoiceIntent.Reach.Kind.MESSAGE
        }
    }

    private fun appOf(spoken: String): VoiceContactApp? {
        val name = spoken.lowercase().filter(Char::isLetter)
        return when (name) {
            "meet" -> VoiceContactApp.MEET
            "gmail", "mail" -> VoiceContactApp.EMAIL
            else -> VoiceContactApp.entries.firstOrNull { it.spokenName.lowercase().replace(" ", "") == name }
        }
    }

    /** Reads "call | WhatsApp | Sam | the text", the form the text model is asked for. */
    fun parse(detail: String): VoiceIntent? {
        val parts = detail.split('|').map(String::trim)
        val name = parts.getOrNull(2)?.takeIf(String::isNotEmpty) ?: return null
        val body = parts.drop(3).joinToString("|").takeIf(String::isNotBlank)
        val action = parts[0].lowercase()
        val app = if (action == "email") VoiceContactApp.EMAIL else appOf(parts[1])
        val kind = kindOf(action)
        return when {
            app != null || kind == VoiceIntent.Reach.Kind.VIDEO_CALL -> VoiceIntent.Reach(kind, app, name, body)
            kind == VoiceIntent.Reach.Kind.CALL -> VoiceIntent.Call(name)
            else -> VoiceIntent.Message(name, body)
        }
    }
}
