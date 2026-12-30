package com.tk.quicksearch.tools.quickAnswer

private const val REDACTED = "[REDACTED_API_KEY]"

/** From the opening tag to the last closing one, whose slash JSON may escape. */
private val notificationsInPayload =
    Regex("""<notifications>.*<\\?/notifications>""", RegexOption.DOT_MATCHES_ALL)

/**
 * Removes the user's API key from strings before debug logging (e.g. if it appears in the body
 * or is embedded in an error message), and the notifications in a summary request, which can hold
 * private messages and one-time codes.
 */
internal fun redactApiKeyForLogging(text: String, apiKey: String): String {
    val withoutNotifications = text.replace(notificationsInPayload, "<notifications>$REDACTED")
    if (apiKey.isBlank()) return withoutNotifications
    var result = withoutNotifications.replace(apiKey, REDACTED)
    val trimmed = apiKey.trim()
    if (trimmed.isNotBlank() && trimmed != apiKey) {
        result = result.replace(trimmed, REDACTED)
    }
    return result
}
