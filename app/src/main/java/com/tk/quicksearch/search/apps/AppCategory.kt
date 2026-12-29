package com.tk.quicksearch.search.apps

import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.AppInfo
import java.util.Locale

/** The app categories Android defines, with [systemValue] their `ApplicationInfo.CATEGORY_*` value. */
internal enum class AppCategory(
    val systemValue: Int,
    @StringRes val nameRes: Int,
) {
    GAMES(0, R.string.app_category_games),
    AUDIO(1, R.string.app_category_audio),
    VIDEO(2, R.string.app_category_video),
    IMAGE(3, R.string.app_category_image),
    SOCIAL(4, R.string.app_category_social),
    NEWS(5, R.string.app_category_news),
    MAPS(6, R.string.app_category_maps),
    PRODUCTIVITY(7, R.string.app_category_productivity),
    ACCESSIBILITY(8, R.string.app_category_accessibility),

    /** Apps that declare no category, or one this version doesn't know. */
    OTHER(AppInfo.CATEGORY_UNDEFINED, R.string.app_category_other),
    ;

    companion object {
        private val bySystemValue = entries.associateBy { it.systemValue }

        fun of(app: AppInfo): AppCategory = bySystemValue[app.category] ?: OTHER
    }
}

/**
 * [apps] grouped by category: categories by name, reversed unless [ascending], with Other always
 * last. Apps keep the order of [apps] within their category in either direction.
 */
internal fun sortedByCategory(
    apps: List<AppInfo>,
    ascending: Boolean,
    categoryNames: Map<AppCategory, String>,
): List<AppInfo> {
    val locale = Locale.getDefault()
    val byName = compareBy<AppCategory> { categoryNames[it].orEmpty().lowercase(locale) }
    val categoryOrder =
        compareBy<AppCategory> { it == AppCategory.OTHER }.then(if (ascending) byName else byName.reversed())
    val appsByCategory = apps.groupBy(AppCategory::of)
    return appsByCategory.keys.sortedWith(categoryOrder).flatMap { appsByCategory.getValue(it) }
}
