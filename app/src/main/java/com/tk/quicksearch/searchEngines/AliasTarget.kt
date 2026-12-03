package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.models.FileType

sealed interface AliasTarget {
    data class Search(val target: SearchTarget) : AliasTarget

    /** [fileType] preselects a file type filter when [section] is Files. */
    data class Section(val section: SearchSection, val fileType: FileType? = null) : AliasTarget

    data class Feature(val featureId: String) : AliasTarget
}
