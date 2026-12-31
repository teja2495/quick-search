package com.tk.quicksearch.tools.extensions

import org.json.JSONObject

/** Public repositories, from GitHub's search API. Without a key it allows 10 searches a minute. */
internal class GitHubSource : ExtensionSource {
    override suspend fun search(query: String): List<ExtensionResult> =
        parseSearch(
            ExtensionHttp.getText(
                "https://api.github.com/search/repositories?q=${ExtensionHttp.encode(query)}&per_page=$EXTENSION_RESULT_LIMIT",
            ),
        )

    companion object {
        fun parseSearch(json: String): List<ExtensionResult> =
            JSONObject(json).optJSONArray("items").objects().mapNotNull { repo ->
                val name = repo.text("full_name") ?: return@mapNotNull null
                val url = repo.text("html_url") ?: return@mapNotNull null
                ExtensionResult(
                    id = name,
                    title = repo.text("name") ?: name,
                    pageUrl = url,
                    subtitle = repo.optJSONObject("owner")?.text("login"),
                    category = repo.text("language"),
                    description = repo.text("description"),
                    imageUrl = repo.optJSONObject("owner")?.text("avatar_url"),
                    rating = ExtensionRating.Stars(repo.optInt("stargazers_count").toDouble()),
                )
            }
    }
}
