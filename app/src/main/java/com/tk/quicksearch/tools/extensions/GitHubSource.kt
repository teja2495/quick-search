package com.tk.quicksearch.tools.extensions

import org.json.JSONObject

/** Public repositories, from GitHub's search API. Without a key it allows 10 searches a minute. */
internal class GitHubSource : ExtensionSource {
    override suspend fun search(query: String): List<ExtensionResult> =
        parseSearch(
            query,
            ExtensionHttp.getText(
                "https://api.github.com/search/repositories?q=${ExtensionHttp.encode(query)}&per_page=$FETCH_LIMIT",
            ),
        )

    companion object {
        /** More than are shown, since GitHub can rank a repository with the searched name far down. */
        private const val FETCH_LIMIT = 30

        fun parseSearch(
            query: String,
            json: String,
        ): List<ExtensionResult> = rankByName(query, parseRepositories(json)).take(EXTENSION_RESULT_LIMIT)

        /**
         * The first repository called [query] leads, then those with it in their name, then the rest,
         * each in GitHub's order. Only one leads because common names have many copies. A description
         * that is just the query counts as a name: microsoft/vscode is "Visual Studio Code".
         */
        private fun rankByName(
            query: String,
            repositories: List<ExtensionResult>,
        ): List<ExtensionResult> {
            val key = matchKey(query)
            if (key.isEmpty()) return repositories
            val compactKey = key.replace(" ", "")
            val exact =
                repositories.firstOrNull { repo ->
                    listOfNotNull(repo.title, repo.id, repo.description).any {
                        matchKey(it).replace(" ", "") == compactKey
                    }
                }
            return repositories.sortedBy { repo ->
                when {
                    repo === exact -> 0
                    " $key " in " ${matchKey(repo.title)} " -> 1
                    else -> 2
                }
            }
        }

        private fun parseRepositories(json: String): List<ExtensionResult> =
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
