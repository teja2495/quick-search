package com.tk.quicksearch.tools.extensions

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/** Movies and TV shows with IMDb ratings, from Cinemeta, Stremio's public catalog. */
internal class CinemetaSource : ExtensionSource {
    override suspend fun search(query: String): List<ExtensionResult> =
        coroutineScope {
            val encoded = ExtensionHttp.encode(query)
            val movies = async { attempt { fetch(MOVIE, encoded) } }
            val series = async { attempt { fetch(SERIES, encoded) } }
            val responses = listOf(movies.await(), series.await())
            // One list is still useful when the other request fails.
            if (responses.all { it.isFailure }) responses.first().getOrThrow()
            merge(query, responses[0].getOrDefault(emptyList()), responses[1].getOrDefault(emptyList()))
        }

    override val searchLacksRowInfo get() = true

    override suspend fun loadDetails(result: ExtensionResult): ExtensionResult =
        parseDetails(result, ExtensionHttp.getText("$BASE_URL/meta/${result.id}.json"))

    private suspend fun fetch(
        kind: String,
        encodedQuery: String,
    ) = parseSearch(kind, ExtensionHttp.getText("$BASE_URL/catalog/$kind/top/search=$encodedQuery.json"))

    companion object {
        private const val BASE_URL = "https://v3-cinemeta.strem.io"
        private val RuntimeHours = Regex("(\\d{1,4})\\s*h")
        private val RuntimeMinutes = Regex("(\\d{1,5})\\s*m")
        const val MOVIE = "movie"
        const val SERIES = "series"

        fun parseSearch(
            kind: String,
            json: String,
        ): List<ExtensionResult> =
            JSONObject(json).optJSONArray("metas").objects().mapNotNull { meta ->
                val imdbId = meta.text("id") ?: return@mapNotNull null
                val title = meta.text("name") ?: return@mapNotNull null
                ExtensionResult(
                    id = "$kind/$imdbId",
                    title = title,
                    pageUrl = "https://www.imdb.com/title/$imdbId",
                    subtitle = meta.text("releaseInfo"),
                    imageUrl = meta.text("poster"),
                    largeImageUrl = meta.text("poster")?.replace("/poster/small/", "/poster/medium/"),
                    hasDetails = false,
                )
            }

        /** Alternates the two lists, so neither kind buries the other, then ranks by title. */
        fun merge(
            query: String,
            movies: List<ExtensionResult>,
            series: List<ExtensionResult>,
        ): List<ExtensionResult> {
            val alternated =
                (0 until maxOf(movies.size, series.size)).flatMap { index ->
                    listOfNotNull(movies.getOrNull(index), series.getOrNull(index))
                }
            return rankByTitle(query, alternated) { it.title }.take(EXTENSION_RESULT_LIMIT)
        }

        /** Reads "170 min", and "2h 50min" in case an entry uses it. */
        fun parseRuntimeMinutes(text: String): Int? {
            val hours = RuntimeHours.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val minutes = RuntimeMinutes.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            return (hours * 60 + minutes).takeIf { it > 0 }
        }

        fun parseDetails(
            result: ExtensionResult,
            json: String,
        ): ExtensionResult {
            val meta = JSONObject(json).optJSONObject("meta") ?: return result.copy(hasDetails = true)
            return result.copy(
                subtitle = meta.text("releaseInfo") ?: result.subtitle,
                runtimeMinutes = meta.text("runtime")?.let(::parseRuntimeMinutes),
                category = subtitleOf(meta.optJSONArray("genres").strings().take(2).joinToString(", ")),
                description = meta.text("description")?.let(::plainText),
                rating = meta.positiveDouble("imdbRating")?.let(ExtensionRating::OutOfTen),
                hasDetails = true,
            )
        }
    }
}
