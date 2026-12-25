package com.tk.quicksearch.search.data.preferences

import com.tk.quicksearch.tools.tasker.AutomationApp
import com.tk.quicksearch.tools.tasker.TaskerIntentTool
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskerIntentPreferencesTest {
    @Test
    fun savedActionsKeepTheirApp() {
        val tools =
            listOf(
                TaskerIntentTool("tasker_intent:1", "Lights", "com.example.LIGHTS", AutomationApp.TASKER),
                TaskerIntentTool("tasker_intent:2", "Music", "com.example.MUSIC", AutomationApp.MACRODROID),
            )

        assertEquals(tools, decodeTaskerIntentTools(encodeTaskerIntentTools(tools)))
    }

    @Test
    fun actionsSavedBeforeMacroDroidSupportStayWithTasker() {
        val stored = """[{"id":"tasker_intent:1","name":"Lights","broadcastAction":"com.example.LIGHTS"}]"""

        assertEquals(AutomationApp.TASKER, decodeTaskerIntentTools(stored).single().app)
    }
}
