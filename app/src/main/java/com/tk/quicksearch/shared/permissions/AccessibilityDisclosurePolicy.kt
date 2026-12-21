package com.tk.quicksearch.shared.permissions

import com.tk.quicksearch.BuildConfig

/** The prominent disclosure is required for the Google Play build only. */
val shouldShowAccessibilityDisclosure: Boolean
    get() = BuildConfig.FLAVOR == "googlePlay"
