package com.tk.quicksearch.tools.extensions

import kotlinx.coroutines.CancellationException

/** One online catalog. Calls throw on network failure and are cancellable. */
internal interface ExtensionSource {
    /** Best match first. */
    suspend fun search(query: String): List<ExtensionResult>

    /** [result] with whatever the search response left out, such as the description or rating. */
    suspend fun loadDetails(result: ExtensionResult): ExtensionResult = result.copy(hasDetails = true)

    /** True when the search leaves out the year and genre that list rows show, so each needs its own request. */
    val searchLacksRowInfo: Boolean get() = false

    /** [result] with the year and genre for its list row, in as few requests as possible. */
    suspend fun loadRowInfo(result: ExtensionResult): ExtensionResult = loadDetails(result)
}

internal const val EXTENSION_RESULT_LIMIT = 8

/** For one of several requests whose failure shouldn't lose the others. Still cancellable. */
internal suspend fun <T> attempt(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

internal fun ExtensionType.createSource(): ExtensionSource =
    when (this) {
        ExtensionType.BOOKS -> OpenLibrarySource()
        ExtensionType.MOVIES_TV -> CinemetaSource()
        ExtensionType.GITHUB -> GitHubSource()
        ExtensionType.GAMES -> SteamSource()
    }
