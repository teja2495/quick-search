package com.tk.quicksearch.shared.permissions

import com.tk.quicksearch.BuildConfig

/** The prominent disclosure is required for the Google Play build; personal builds show it too. */
val shouldShowAccessibilityDisclosure: Boolean
    get() = BuildConfig.FLAVOR == "googlePlay" || BuildConfig.FLAVOR == "personal"
