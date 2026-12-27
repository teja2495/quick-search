package com.tk.quicksearch.app.navigation

import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType

object SettingsNavigationMemory {
    private var lastOpenedSettingsDetailType: SettingsDetailType? = null

    fun rememberSettingsDetail(detailType: SettingsDetailType) {
        lastOpenedSettingsDetailType = detailType
    }

    fun clear() {
        lastOpenedSettingsDetailType = null
    }

    // The page Search opened, until another Settings page replaces it.
    private var detailOpenedFromSearch: SettingsDetailType? = null

    fun markOpenedFromSearch(detailType: SettingsDetailType?) {
        detailOpenedFromSearch = detailType
    }

    /** Whether back on this page leaves Settings for Search instead of going up a Settings page. */
    internal fun returnsToSearch(
        detailType: SettingsDetailType,
        sourceDetailType: SettingsDetailType?,
    ): Boolean =
        when (detailType) {
            SettingsDetailType.NOTE_EDITOR -> sourceDetailType == null
            SettingsDetailType.PRIVACY_POLICY -> detailOpenedFromSearch == detailType
            else -> false
        }

    fun getLastOpenedSettingsDetail(): SettingsDetailType? = lastOpenedSettingsDetailType
}
