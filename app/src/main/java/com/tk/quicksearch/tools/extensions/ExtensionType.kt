package com.tk.quicksearch.tools.extensions

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

/**
 * Online catalogs that can be searched from the search bar. Each is off until the user turns it on
 * and picks an alias, and only that alias starts it. None of them needs an API key.
 */
enum class ExtensionType(
    val aliasFeatureId: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int,
    @param:StringRes val hintRes: Int,
    /** Where a result's page opens. A brand name, so it isn't translated. */
    val siteName: String,
    keywords: List<String>,
) {
    BOOKS(
        aliasFeatureId = "extension_books",
        titleRes = R.string.extension_books_title,
        descriptionRes = R.string.extension_books_desc,
        hintRes = R.string.search_hint_extension_books,
        siteName = "Open Library",
        keywords = listOf("extension", "book", "author", "novel", "open library"),
    ),
    MOVIES_TV(
        aliasFeatureId = "extension_movies_tv",
        titleRes = R.string.extension_movies_tv_title,
        descriptionRes = R.string.extension_movies_tv_desc,
        hintRes = R.string.search_hint_extension_movies_tv,
        siteName = "IMDb",
        keywords = listOf("extension", "movie", "film", "series", "television", "imdb"),
    ),
    GITHUB(
        aliasFeatureId = "extension_github",
        titleRes = R.string.settings_github_label,
        descriptionRes = R.string.extension_github_desc,
        hintRes = R.string.search_hint_extension_github,
        siteName = "GitHub",
        keywords = listOf("extension", "repository", "repo", "code", "open source"),
    ),
    GAMES(
        aliasFeatureId = "extension_games",
        titleRes = R.string.app_category_games,
        descriptionRes = R.string.extension_games_desc,
        hintRes = R.string.search_hint_extension_games,
        siteName = "Steam",
        keywords = listOf("extension", "game", "video game", "steam", "pc"),
    ),
    ;

    val setting =
        BooleanSetting(
            preferenceKey = "${aliasFeatureId}_enabled",
            defaultValue = false,
            searchId = "tool_$aliasFeatureId",
            titleRes = titleRes,
            descriptionRes = descriptionRes,
            keywords = keywords,
        )

    companion object {
        fun forSetting(setting: BooleanSetting): ExtensionType? = entries.firstOrNull { it.setting == setting }
    }
}

@Composable
internal fun ExtensionType.icon(): ImageVector =
    when (this) {
        ExtensionType.BOOKS -> MaterialSymbols.MenuBook
        ExtensionType.MOVIES_TV -> MaterialSymbols.Movie
        ExtensionType.GITHUB -> ImageVector.vectorResource(R.drawable.ic_github)
        ExtensionType.GAMES -> MaterialSymbols.SportsEsports
    }
