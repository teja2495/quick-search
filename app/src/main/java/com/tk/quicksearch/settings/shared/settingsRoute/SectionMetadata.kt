package com.tk.quicksearch.settings.shared.settingsRoute

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionUiMetadataRegistry

/** Data class holding section display metadata. */
internal data class SectionMetadata(
    val name: String,
    val icon: ImageVector,
)

/** Gets the display metadata for a given search section. */
@Composable
internal fun getSectionMetadata(section: SearchSection): SectionMetadata =
    SearchSectionUiMetadataRegistry.metadataFor(section).let { metadata ->
        SectionMetadata(
            name = stringResource(metadata.sectionLabelRes),
            icon = metadata.settingsIcon,
        )
    }
