package com.tk.quicksearch.search.pm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf

/*
 * Published builds (standard and fdroid) have no PM integration. These stand-ins do nothing, so
 * shared code compiles without it. The real code, with the same names, is in src/personal.
 */

data class PMItem(
    val id: String,
    val title: String,
    val host: String?,
)

internal object PMService {
    fun search(query: String): List<PMItem> = emptyList()
}

internal val LocalPMOpener = compositionLocalOf<((PMItem) -> Unit)?> { null }

@Composable
internal fun rememberPMOpener(): (PMItem) -> Unit = {}

@Composable
internal fun PMResultsCard(query: String, excludedIds: Set<String>, showWallpaperBackground: Boolean) = Unit

@Composable
internal fun PMRow(item: PMItem, onClick: () -> Unit) = Unit

@Composable
internal fun isPMSettingVisible(): Boolean = false

@Composable
internal fun PMIntegrationSettingTile(index: Int, count: Int) = Unit
