package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.searchScreen.components.AliasMatchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerAndAliasOptimizationTest {
    @Test
    fun `prepared trigger lookup matches exact words with and without trailing space`() {
        val lookup =
            PreparedTriggerLookup.from(
                mapOf(
                    "app:com.google.android.youtube" to "yt,tube",
                    "app:com.whatsapp:10" to "wa",
                    "shortcut:com.google.android.gm:compose" to "mail",
                    "contact:42" to "mom",
                    "contactAction:42:phone" to "callmom",
                    "file:content://media/external/file/9" to "tax",
                    "setting:wifi" to "wf",
                    "note:7" to "todo",
                ),
            )

        val immediate = lookup.matchQuery("YT")
        assertNotNull(immediate)
        assertFalse(immediate!!.hasTrailingSpace)
        assertEquals(setOf("com.google.android.youtube"), immediate.targets.appKeys)

        val withSpace = lookup.matchQuery("tube ")
        assertNotNull(withSpace)
        assertTrue(withSpace!!.hasTrailingSpace)
        assertEquals(setOf("com.google.android.youtube"), withSpace.targets.appKeys)

        val workProfile = lookup.matchQuery("wa")
        assertEquals(setOf("com.whatsapp:10"), workProfile?.targets?.appKeys)

        assertEquals(setOf("com.google.android.gm:compose"), lookup.matchQuery("mail")?.targets?.shortcutIds)
        assertEquals(setOf(42L), lookup.matchQuery("mom")?.targets?.contactIds)
        assertTrue(lookup.matchQuery("callmom")?.targets?.hasContactActions == true)
        assertEquals(setOf("content://media/external/file/9"), lookup.matchQuery("tax")?.targets?.fileUris)
        assertEquals(setOf("wifi"), lookup.matchQuery("wf")?.targets?.settingIds)
        assertEquals(setOf(7L), lookup.matchQuery("todo")?.targets?.noteIds)
    }

    @Test
    fun `prepared trigger lookup rejects whitespace inside query and non-space trailing whitespace`() {
        val lookup = PreparedTriggerLookup.from(mapOf("app:com.example.app" to "yt"))

        assertNull(lookup.matchQuery(""))
        assertNull(lookup.matchQuery(" "))
        assertNull(lookup.matchQuery(" yt"))
        assertNull(lookup.matchQuery("yt  "))
        assertNull(lookup.matchQuery("yt\t"))
        assertNull(lookup.matchQuery("yt\n"))
        assertNull(lookup.matchQuery("y t"))
        assertNull(lookup.matchQuery("unknown"))
        assertNull(PreparedTriggerLookup.EMPTY.matchQuery("yt"))
    }

    @Test
    fun `alias match index handles exact and prefix matching for ascii and unicode`() {
        val index = AliasMatchIndex.from(setOf("g", "gg", "git", "yt", "wtr"))

        assertTrue(index.matchesExactOrPrefix("g cats", 0, 1, allowPrefix = false))
        assertTrue(index.matchesExactOrPrefix("GIT", 0, 3, allowPrefix = false))
        assertFalse(index.matchesExactOrPrefix("gi cats", 0, 2, allowPrefix = false))
        assertTrue(index.matchesExactOrPrefix("gi", 0, 2, allowPrefix = true))
        assertTrue(index.matchesExactOrPrefix("WT", 0, 2, allowPrefix = true))
        assertFalse(index.matchesExactOrPrefix("wtz", 0, 3, allowPrefix = true))
        assertFalse(index.matchesExactOrPrefix("zzz", 0, 3, allowPrefix = true))

        val unicodeIndex = AliasMatchIndex.from(setOf("café", "notes"))
        assertTrue(unicodeIndex.matchesExactOrPrefix("CAFÉ", 0, 4, allowPrefix = false))
        assertTrue(unicodeIndex.matchesExactOrPrefix("caf", 0, 3, allowPrefix = true))
        assertFalse(unicodeIndex.matchesExactOrPrefix("caf", 0, 3, allowPrefix = false))
    }
}
