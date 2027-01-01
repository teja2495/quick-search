package com.tk.quicksearch.settings.toolsSettings

/** Carries which tab the Tools & Extensions page should open on. */
internal object ToolsNavigationMemory {
    private var extensionsTabRequested = false

    fun requestExtensionsTab() {
        extensionsTabRequested = true
    }

    fun consumeExtensionsTabRequest(): Boolean = extensionsTabRequested.also { extensionsTabRequested = false }
}
