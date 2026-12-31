package com.tk.quicksearch.tools.extensions

import java.io.IOException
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

    override val searchLacksRowInfo get() = true

    /** The hover card is enough for a row. Picking the row still loads the rest. */
    override suspend fun loadRowInfo(result: ExtensionResult): ExtensionResult {
        val loaded =
            attempt { parseDetails(result, hoverCard(result.id)) }
                .getOrElse { parseStoreDetails(result, storePage(result.id)) }
        return result.copy(subtitle = loaded.subtitle, category = loaded.category)
    }

    private suspend fun hoverCard(id: String) = ExtensionHttp.getText("$BASE_URL/apphoverpublic/$id?l=english&json=1")

    private suspend fun storePage(id: String) =
        ExtensionHttp.getText("$BASE_URL/api/appdetails?appids=$id&filters=basic,genres,release_date&l=english")

    /** The hover card has the reviews, but is empty for some items (GTA+), so the store page fills the gaps. */
    override suspend fun loadDetails(result: ExtensionResult): ExtensionResult =
        coroutineScope {
            val storeDetails = async { attempt { parseStoreDetails(result, storePage(result.id)) } }
            val hover = attempt { hoverCard(result.id) }
            val store = storeDetails.await()
            val base = store.getOrDefault(result)
            val detailed = hover.mapCatching { parseDetails(base, it) }
            if (store.isFailure) detailed.getOrThrow() else detailed.getOrDefault(base)
        }

    companion object {
        private const val BASE_URL = "https://store.steampowered.com"
        private val TitleNoise = Regex("[™®©:,.!?'’-]")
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
            // Steam knows abbreviations ("gta"), so its order stands, except that the exact title goes first.
            val key = titleKey(query)
            return games.sortedByDescending { titleKey(it.title) == key }.take(EXTENSION_RESULT_LIMIT)
        }

        /** Keeps symbols that make a different title, like the plus in "GTA+". */
        private fun titleKey(title: String): String =
            title.lowercase().replace(TitleNoise, " ").replace(Regex("\\s+"), " ").trim()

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
                subtitle = details.text("strReleaseDate")?.let { Year.find(it)?.value } ?: result.subtitle,
                category = details.text("strGenres")?.let(::plainText) ?: result.category,
                description = details.text("strDescription")?.let(::plainText) ?: result.description,
                rating = if (total > 0) ExtensionRating.PercentPositive(positive * 100.0 / total) else null,
                ratingCount = total.takeIf { it > 0 },
                hasDetails = true,
            )
        }

        fun parseStoreDetails(
            result: ExtensionResult,
            json: String,
        ): ExtensionResult {
            val data =
                JSONObject(json).optJSONObject(result.id)?.optJSONObject("data")
                    ?: throw IOException("No store details")
            val genres = data.optJSONArray("genres").objects().mapNotNull { it.text("description") }
            return result.copy(
                subtitle = data.optJSONObject("release_date")?.text("date")?.let { Year.find(it)?.value } ?: result.subtitle,
                category = subtitleOf(genres.joinToString(", ")) ?: result.category,
                description = data.text("short_description")?.let(::plainText),
                largeImageUrl = data.text("header_image"),
                hasDetails = true,
            )
        }
    }
}
