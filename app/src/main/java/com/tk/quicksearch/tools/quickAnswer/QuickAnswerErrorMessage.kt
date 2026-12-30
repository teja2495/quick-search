package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.R

/** The message to show for a failed provider request. */
internal fun quickAnswerErrorMessage(
    context: Context,
    error: Throwable,
): String? {
    val message = error.message
    return when {
        message?.startsWith("Request failed") == true -> {
            val code = message.substringAfter("Request failed (").substringBefore(")").toIntOrNull()
            if (code != null) context.getString(R.string.error_gemini_request_failed, code) else message
        }
        message == "Unable to load Gemini models" -> context.getString(R.string.error_gemini_load_models_failed)
        message == "Empty response from Gemini" -> context.getString(R.string.error_gemini_empty_response)
        else -> message ?: context.getString(R.string.quick_answer_error_generic)
    }
}
