package com.tk.quicksearch.tools.extensions

/** One online catalog. Calls throw on network failure and are cancellable. */
internal interface ExtensionSource {
    /** Best match first. */
    suspend fun search(query: String): List<ExtensionResult>

    /** [result] with whatever the search response left out, such as the description or rating. */
    suspend fun loadDetails(result: ExtensionResult): ExtensionResult = result.copy(hasDetails = true)
}

internal const val EXTENSION_RESULT_LIMIT = 8

internal fun ExtensionType.createSource(): ExtensionSource =
    when (this) {
        ExtensionType.BOOKS -> OpenLibrarySource()
        ExtensionType.MOVIES_TV -> CinemetaSource()
        ExtensionType.GITHUB -> GitHubSource()
        ExtensionType.GAMES -> SteamSource()
    }
