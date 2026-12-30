package com.tk.quicksearch.tools.extensions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/** PC games, from the endpoints Steam's own store pages use. */
internal class SteamSource : ExtensionSource {
    override suspend fun search(query: String): List<ExtensionResult> =
        parseSearch(
            query,
            ExtensionHttp.getText("$BASE_URL/api/storesearch/?term=${ExtensionHttp.encode(query)}&l=english&cc=US"),
        )

    override suspend fun loadDetails(result: ExtensionResult): ExtensionResult =
        coroutineScope {
            val largeImage =
                async {
                    try {
                        parseHeaderImage(
                            result.id,
                            ExtensionHttp.getText("$BASE_URL/api/appdetails?appids=${result.id}&filters=basic"),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            val details = ExtensionHttp.getText("$BASE_URL/apphoverpublic/${result.id}?l=english&json=1")
            parseDetails(result, details).copy(largeImageUrl = largeImage.await())
        }

    companion object {
        private const val BASE_URL = "https://store.steampowered.com"
        private val Year = Regex("\\b(19|20)\\d{2}\\b")

        fun parseSearch(
            query: String,
            json: String,
        ): List<ExtensionResult> {
            val games =
                JSONObject(json).optJSONArray("items").objects().mapNotNull { item ->
                    if (item.text("type") != "app") return@mapNotNull null
                    val id = item.optLong("id").takeIf { it > 0 }?.toString() ?: return@mapNotNull null
                    val title = item.text("name") ?: return@mapNotNull null
                    ExtensionResult(
                        id = id,
                        title = title,
                        pageUrl = "$BASE_URL/app/$id",
                        imageUrl = item.text("tiny_image"),
                        hasDetails = false,
                    )
                }
            return rankByTitle(query, games) { it.title }.take(EXTENSION_RESULT_LIMIT)
        }

        fun parseDetails(
            result: ExtensionResult,
            json: String,
        ): ExtensionResult {
            val details = JSONObject(json)
            val reviews = details.optJSONObject("ReviewSummary")
            val positive = reviews?.optInt("cRecommendationsPositive") ?: 0
            val negative = reviews?.optInt("cRecommendationsNegative") ?: 0
            val total = positive + negative
            return result.copy(
                subtitle =
                    subtitleOf(
                        details.text("strReleaseDate")?.let { Year.find(it)?.value },
                        details.text("strGenres")?.let(::plainText),
                    ),
                description = details.text("strDescription")?.let(::plainText),
                rating = if (total > 0) ExtensionRating.PercentPositive(positive * 100.0 / total) else null,
                hasDetails = true,
            )
        }

        fun parseHeaderImage(
            id: String,
            json: String,
        ): String? = JSONObject(json).optJSONObject(id)?.optJSONObject("data")?.text("header_image")
    }
}
