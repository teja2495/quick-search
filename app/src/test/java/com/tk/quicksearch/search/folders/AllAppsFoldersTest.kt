package com.tk.quicksearch.search.folders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AllAppsFoldersTest {
    private var saved: List<AppFolder>? = null
    private val state = AllAppsFoldersState(save = { saved = it })

    private fun create(target: String, dragged: String): String {
        state.actions.onCreateFolder(target, dragged, emptyList())
        return state.folders.last().id
    }

    @Test
    fun droppingAnAppOnAnotherCreatesAndSavesAFolder() {
        create("a", "b")

        assertEquals(listOf("APP:a", "APP:b"), state.folders.single().memberKeys)
        assertEquals(state.folders, saved)
    }

    @Test
    fun droppingAnAppOnAFolderAppendsIt() {
        val id = create("a", "b")
        state.actions.onAddToFolder(id, "c", emptyList())

        assertEquals(listOf("APP:a", "APP:b", "APP:c"), state.folders.single().memberKeys)
    }

    @Test
    fun removingAMemberKeepsTheFolderUntilOneIsLeft() {
        val id = create("a", "b")
        state.actions.onAddToFolder(id, "c", emptyList())

        state.actions.onRemoveFromFolder(id, "APP:a", emptyList())
        assertEquals(listOf("APP:b", "APP:c"), state.folders.single().memberKeys)

        state.actions.onRemoveFromFolder(id, "APP:b", emptyList())
        assertTrue(state.folders.isEmpty())
        assertEquals(emptyList<AppFolder>(), saved)
    }

    @Test
    fun anAppIsOnlyInOneFolder() {
        val first = create("a", "b")
        state.actions.onAddToFolder(first, "c", emptyList())
        val second = create("d", "e")

        state.actions.onAddToFolder(second, "c", emptyList())

        assertEquals(listOf("APP:a", "APP:b"), state.folders.first().memberKeys)
        assertEquals(listOf("APP:d", "APP:e", "APP:c"), state.folders.last().memberKeys)
    }

    @Test
    fun renameColorReorderAndDelete() {
        val id = create("a", "b")
        state.actions.onRenameFolder(id, " Work ")
        state.actions.onSetFolderColor(id, 7)
        state.actions.onReorderFolder(id, listOf("APP:b", "APP:a"))
        assertEquals(AppFolder(id, "Work", listOf("APP:b", "APP:a"), color = 7), state.folders.single())

        state.actions.onDeleteFolder(id, emptyList())
        assertTrue(state.folders.isEmpty())
    }

    @Test
    fun unchangedEditsAndLoadingDontSave() {
        state.load(listOf(AppFolder("f", "Work", listOf("APP:a", "APP:b"))))
        state.actions.onRenameFolder("f", "Work")
        state.actions.onRemoveFromFolder("f", "APP:missing", emptyList())

        assertEquals(null, saved)
    }
}
