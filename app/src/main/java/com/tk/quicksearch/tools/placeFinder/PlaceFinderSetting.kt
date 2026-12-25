package com.tk.quicksearch.tools.placeFinder

import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSetting

/**
 * Turns the Place Finder tool on or off. It needs an AI provider key, so it counts as off until one
 * is added and turns on with the first key. Its rows come from ToolSettingsRegistry.
 */
val PlaceFinderSetting =
    BooleanSetting(
        preferenceKey = "place_finder_enabled",
        defaultValue = true,
        searchId = "tool_place_finder",
        titleRes = R.string.place_finder_toggle_title,
        descriptionRes = R.string.place_finder_toggle_desc,
        keywords = listOf("maps", "address", "directions", "navigation", "restaurant", "nearby", "rating"),
    )
