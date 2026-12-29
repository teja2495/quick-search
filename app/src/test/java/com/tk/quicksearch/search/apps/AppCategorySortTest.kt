package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.models.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AppCategorySortTest {
    private val names = AppCategory.entries.associateWith { it.name }

    // In name order, as the drawer passes them.
    private val apps =
        listOf(
            app("chat", AppCategory.SOCIAL.systemValue),
            app("chess", AppCategory.GAMES.systemValue),
            app("clock", AppInfo.CATEGORY_UNDEFINED),
            app("golf", AppCategory.GAMES.systemValue),
            app("new", 99),
            app("radio", AppCategory.AUDIO.systemValue),
        )

    private fun app(
        name: String,
        category: Int,
    ) = AppInfo(
        appName = name,
        packageName = name,
        lastUsedTime = 0L,
        totalTimeInForeground = 0L,
        firstInstallTime = 0L,
        isSystemApp = false,
        category = category,
    )

    private fun sortedNames(
        option: AppSortOption,
        ascending: Boolean,
    ) = sortApps(apps, option, ascending, emptyMap(), names).map { it.appName }

    @Test
    fun categoriesGoByNameWithUncategorizedAppsLast() {
        assertEquals(
            listOf("radio", "chess", "golf", "chat", "clock", "new"),
            sortedNames(AppSortOption.CATEGORY, ascending = true),
        )
    }

    @Test
    fun descendingReversesOnlyTheCategories() {
        assertEquals(
            listOf("chat", "chess", "golf", "radio", "clock", "new"),
            sortedNames(AppSortOption.CATEGORY, ascending = false),
        )
    }

    @Test
    fun nameSortIsUnchanged() {
        assertEquals(apps.map { it.appName }, sortedNames(AppSortOption.NAME, ascending = true))
        assertEquals(apps.map { it.appName }.reversed(), sortedNames(AppSortOption.NAME, ascending = false))
    }
}
