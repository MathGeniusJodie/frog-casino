package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.TodoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoItemTest {

    @Test
    fun parseCheckboxChecked() {
        val item1 = TodoItem.parse("- [x] Ship the Android app")
        assertTrue(item1 is TodoItem.Checkbox)
        val checkbox1 = item1 as TodoItem.Checkbox
        assertTrue(checkbox1.checked)
        assertEquals("Ship the Android app", checkbox1.text)
        assertEquals("- [x] Ship the Android app", checkbox1.serialize())

        val item2 = TodoItem.parse("- [X] Capital check")
        assertTrue(item2 is TodoItem.Checkbox)
        val checkbox2 = item2 as TodoItem.Checkbox
        assertTrue(checkbox2.checked)
        assertEquals("Capital check", checkbox2.text)
    }

    @Test
    fun parseCheckboxUnchecked() {
        val item = TodoItem.parse("- [ ] Clean fridge")
        assertTrue(item is TodoItem.Checkbox)
        val checkbox = item as TodoItem.Checkbox
        assertFalse(checkbox.checked)
        assertEquals("Clean fridge", checkbox.text)
        assertEquals("- [ ] Clean fridge", checkbox.serialize())
    }

    @Test
    fun parsePlainLine() {
        val item = TodoItem.parse("## Inventory of fridge:")
        assertTrue(item is TodoItem.Plain)
        assertEquals("## Inventory of fridge:", item.text)
        assertEquals("## Inventory of fridge:", item.serialize())
    }
}
