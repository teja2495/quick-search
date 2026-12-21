package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Answers [query] with the summary of its closest Wikipedia article, in the Quick Answer card. */
internal fun CoroutineScope.launchWikipediaAnswer(
    context: Context,
    state: MutableStateFlow<QuickAnswerState>,
    query: String,
): Job =
    launch {
        state.value = QuickAnswerState(status = QuickAnswerStatus.Loading, activeQuery = query, isWikipedia = true)
        val result = WikipediaClient.fetchSummary(query)
        val error = result.exceptionOrNull()
        if (error is CancellationException) return@launch
        val summary = result.getOrNull()
        state.value =
            if (summary != null) {
                QuickAnswerState(
                    status = QuickAnswerStatus.Success,
                    answer = summary.extract,
                    activeQuery = query,
                    isWikipedia = true,
                    wikipediaArticleUrl = summary.articleUrl,
                )
            } else {
                QuickAnswerState(
                    status = QuickAnswerStatus.Error,
                    errorMessage =
                        context.getString(
                            if (error != null) R.string.quick_answer_wikipedia_error else R.string.quick_answer_wikipedia_no_match,
                        ),
                    activeQuery = query,
                    isWikipedia = true,
                    isWikipediaNoMatch = error == null,
                    // Retrying can't find an article that doesn't exist.
                    canRetry = error != null,
                )
            }
    }
