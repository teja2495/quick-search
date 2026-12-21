package com.tk.quicksearch.settings.searchEngineSettings

/**
 * One-shot request to open Quick Answer's Source card when Search Engines settings next shows it,
 * set by the Quick Answer button's long-press Settings item. Process-wide, so it also survives the
 * overlay handing off to the main activity.
 */
object QuickAnswerSourceExpandRequest {
    @Volatile private var pending = false

    fun request() {
        pending = true
    }

    fun consume(): Boolean {
        val value = pending
        pending = false
        return value
    }
}
