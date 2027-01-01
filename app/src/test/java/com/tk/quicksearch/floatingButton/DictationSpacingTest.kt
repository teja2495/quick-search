package com.tk.quicksearch.floatingButton

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationSpacingTest {
    private val spacing = DictationSpacing()

    @Test
    fun spacesOnlyADictationThatFollowsAnother() {
        spacing.onCursorMoved(0)
        assertEquals("Hello.", spacing.next("Hello."))
        spacing.onCursorMoved(6)
        assertEquals(" How are you?", spacing.next("How are you?"))
        spacing.onCursorMoved(3)
        assertEquals("Hi", spacing.next("Hi"))
    }

    @Test
    fun anotherTextFieldStartsOver() {
        spacing.onCursorMoved(0)
        spacing.next("Hello")
        spacing.reset()
        spacing.onCursorMoved(5)
        assertEquals("there", spacing.next("there"))
    }

    @Test
    fun languagesWithoutSpacesGetNone() {
        spacing.onCursorMoved(0)
        spacing.next("你好。")
        spacing.onCursorMoved(3)
        assertEquals("天气", spacing.next("天气"))
    }

    @Test
    fun unknownCursorNeverAddsASpace() {
        spacing.next("Hello")
        assertEquals("there", spacing.next("there"))
    }
}
