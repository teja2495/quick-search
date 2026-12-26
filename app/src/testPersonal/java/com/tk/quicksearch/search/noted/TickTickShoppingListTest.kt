package com.tk.quicksearch.search.noted

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TickTickShoppingListTest {
    @Test
    fun `list name ignores case and emoji`() {
        assertTrue(TickTickShoppingList.isListName("Shopping List"))
        assertTrue(TickTickShoppingList.isListName("🛒 shopping list "))
        assertTrue(TickTickShoppingList.isListName("🛒Shopping List"))
        assertFalse(TickTickShoppingList.isListName("Shopping"))
        assertFalse(TickTickShoppingList.isListName("Old Shopping List"))
    }
}
