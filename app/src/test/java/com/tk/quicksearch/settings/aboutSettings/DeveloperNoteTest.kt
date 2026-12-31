package com.tk.quicksearch.settings.aboutSettings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class DeveloperNoteTest {
    @Test
    fun `bundled feature list still has the note the About page shows`() {
        val file = listOf(File("src/main/assets/FEATURES.md"), File("app/src/main/assets/FEATURES.md")).first { it.exists() }
        val note = checkNotNull(extractDeveloperNote(file.readText()))
        assertEquals("Teja Karlapudi", note.signature?.name)
        assertFalse(note.body.contains("]("))
    }

    @Test
    fun `note stops at the next heading`() {
        assertEquals(DeveloperNote("Hello", null), extractDeveloperNote("# A\n\n### Note from the Developer\n\nHello\n\n### B\n\nOther"))
        assertNull(extractDeveloperNote("# A\n\nHello"))
    }
}
