package com.tk.quicksearch.search.noted

import com.tk.quicksearch.search.models.NotedItem
import org.junit.Assert.assertEquals
import org.junit.Test

class NotedToDoRowsTest {
    private fun task(id: String) =
        NotedItem(
            kind = NotedItem.Kind.TASK,
            id = id,
            title = id,
            subtitle = null,
            listTitle = "To Do",
            dueAtMillis = null,
            isDueTimeSet = false,
            updatedAtMillis = 0L,
        )

    private fun rows(open: List<String>, vararg held: HeldToDo) =
        toDoRows(open.map(::task), held.toList()).map { it.item.id to it.isDone }

    @Test
    fun `checked task keeps its place once Noted stops listing it`() {
        val held = HeldToDo(index = 1, item = task("b"), isDone = true)
        val expected = listOf("a" to false, "b" to true, "c" to false)
        assertEquals(expected, rows(listOf("a", "b", "c"), held))
        assertEquals(expected, rows(listOf("a", "c"), held))
    }

    @Test
    fun `several checked tasks keep their places in any order`() {
        val last = HeldToDo(index = 2, item = task("c"), isDone = true)
        val first = HeldToDo(index = 0, item = task("a"), isDone = true)
        assertEquals(listOf("a" to true, "b" to false, "c" to true), rows(listOf("b"), last, first))
    }

    @Test
    fun `unchecked task shows open before Noted lists it again`() {
        val held = HeldToDo(index = 0, item = task("a"), isDone = false)
        assertEquals(listOf("a" to false, "b" to false), rows(listOf("b"), held))
    }

    @Test
    fun `held index past the end goes last`() {
        val held = HeldToDo(index = 5, item = task("z"), isDone = true)
        assertEquals(listOf("a" to false, "z" to true), rows(listOf("a"), held))
    }
}
