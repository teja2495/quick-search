package com.tk.quicksearch.tools.extensions

import org.json.JSONObject

/** Books, from Open Library's search API (openlibrary.org/dev/docs/api/search). */
internal class OpenLibrarySource : ExtensionSource {
    override suspend fun search(query: String): List<ExtensionResult> =
        parseSearch(
            ExtensionHttp.getText(
                "$BASE_URL/search.json?q=${ExtensionHttp.encode(query)}&limit=$EXTENSION_RESULT_LIMIT&fields=$FIELDS",
            ),
        )

    override suspend fun loadDetails(result: ExtensionResult): ExtensionResult =
        result.copy(
            description = parseWorkDescription(ExtensionHttp.getText("$BASE_URL${result.id}.json")),
            hasDetails = true,
        )

    companion object {
        private const val BASE_URL = "https://openlibrary.org"
        private const val FIELDS =
            "key,title,author_name,first_publish_year,cover_i,ratings_average,ratings_count,number_of_pages_median,description"

        fun parseSearch(json: String): List<ExtensionResult> =
            JSONObject(json).optJSONArray("docs").objects().mapNotNull { book ->
                val key = book.text("key") ?: return@mapNotNull null
                val title = book.text("title") ?: return@mapNotNull null
                val cover = book.optLong("cover_i").takeIf { it > 0 }
                val description = book.text("description")?.let(::cleanDescription)
                ExtensionResult(
                    id = key,
                    title = title,
                    pageUrl = "$BASE_URL$key",
                    subtitle =
                        subtitleOf(
                            book.optJSONArray("author_name").strings().take(2).joinToString(", "),
                            book.optInt("first_publish_year").takeIf { it > 0 }?.toString(),
                        ),
                    description = description,
                    imageUrl = cover?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" },
                    largeImageUrl = cover?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
                    rating = book.positiveDouble("ratings_average")?.let(ExtensionRating::OutOfFive),
                    ratingCount = book.optInt("ratings_count").takeIf { it > 0 },
                    pageCount = book.optInt("number_of_pages_median").takeIf { it > 0 },
                    hasDetails = description != null,
                )
            }

        /** A work's description is either plain text or `{"type": …, "value": …}`. */
        fun parseWorkDescription(json: String): String? {
            val work = JSONObject(json)
            val description = work.optJSONObject("description")?.text("value") ?: work.text("description")
            return description?.let(::cleanDescription)
        }

        /** Editors list sources and related editions below a dashed line. */
        private fun cleanDescription(text: String): String? =
            text
                .replace("\r\n", "\n")
                .substringBefore("\n---")
                .substringBefore("\n([source]")
                .trim()
                .takeIf { it.isNotEmpty() }
    }
}
