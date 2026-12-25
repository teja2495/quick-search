package com.tk.quicksearch.tools.tasker

import android.content.Context
import androidx.annotation.StringRes
import com.tk.quicksearch.R

/** An automation app that can receive Quick Search broadcasts. [storageId] is saved; never change it. */
enum class AutomationApp(
    val storageId: String,
    val packageName: String,
    @StringRes val nameRes: Int,
    @StringRes val setupRes: Int,
) {
    TASKER("tasker", TaskerIntegration.PACKAGE_NAME, R.string.automation_app_tasker, R.string.tasker_add_intent_description),
    MACRODROID(
        "macrodroid",
        "com.arlosoft.macrodroid",
        R.string.automation_app_macrodroid,
        R.string.macrodroid_add_intent_description,
    ),
    ;

    /** A PackageManager binder call; use it off the main thread. */
    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    companion object {
        /** Actions saved before MacroDroid support have no app, so they stay with Tasker. */
        fun fromStorageId(id: String?): AutomationApp = entries.find { it.storageId == id } ?: TASKER

        fun installed(context: Context): Set<AutomationApp> = entries.filterTo(LinkedHashSet()) { it.isInstalled(context) }
    }
}

/** A saved broadcast action for Tasker or another [AutomationApp]. */
data class TaskerIntentTool(
    val id: String,
    val name: String,
    val broadcastAction: String,
    val app: AutomationApp = AutomationApp.TASKER,
)

object TaskerIntegration {
    const val PACKAGE_NAME = "net.dinglisch.android.taskerm"
    const val TOOL_ID_PREFIX = "tasker_intent:"
    const val QUERY_EXTRA = "query"
    const val SOURCE_EXTRA = "source"
    const val SOURCE_VALUE = "quick_search"
}
