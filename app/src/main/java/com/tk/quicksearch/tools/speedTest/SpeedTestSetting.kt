package com.tk.quicksearch.tools.speedTest

import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSetting

/** Turns the Internet Speed Test tool on or off. Its rows come from ToolSettingsRegistry. */
val SpeedTestSetting =
    BooleanSetting(
        preferenceKey = "speed_test_enabled",
        defaultValue = true,
        searchId = "tool_speed_test",
        titleRes = R.string.speed_test_toggle_title,
        descriptionRes = R.string.speed_test_toggle_desc,
        keywords = listOf("internet", "wifi", "network", "speedtest", "bandwidth", "m-lab"),
    )
