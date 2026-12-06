package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaypointListTest {

    @Test
    fun `waypoints are added one by one at the end`() {
        val list = WaypointList<String>()
        assertEquals(0, list.size)
        assertTrue(list.add("Singapore")); assertTrue(list.add("Colombo")); assertTrue(list.add("Suez"))
        assertEquals(listOf("Singapore", "Colombo", "Suez"), list.items)
    }

    @Test
    fun `more than ten, up to 50 and no more`() {
        val list = WaypointList<Int>()
        for (i in 1..50) assertTrue("waypoint $i refused", list.add(i))
        assertEquals(50, list.size)
        assertFalse(list.canAdd)
        assertFalse(list.add(51))
        assertEquals(50, list.size)
        assertEquals(50, WaypointList.MAX_WAYPOINTS)
    }

    @Test
    fun `delete takes one out and Undo puts it back in its place`() {
        val list = WaypointList(listOf("a", "b", "c", "d"))
        assertEquals("b", list.removeAt(1))
        assertEquals(listOf("a", "c", "d"), list.items)
        assertTrue(list.canUndo)
        assertEquals(listOf("b"), list.undo())
        assertEquals(listOf("a", "b", "c", "d"), list.items)
        assertFalse(list.canUndo)
        assertTrue(list.undo().isEmpty())       // nothing more to undo
    }

    @Test
    fun `Undo brings back the last delete only`() {
        val list = WaypointList(listOf("a", "b", "c"))
        list.removeAt(0); list.removeAt(0)
        list.undo()
        assertEquals(listOf("b", "c"), list.items)
    }

    @Test
    fun `deleting the last one, and a wrong number`() {
        val list = WaypointList(listOf("a", "b"))
        assertNull(list.removeAt(5)); assertNull(list.removeAt(-1))
        assertFalse(list.canUndo)
        assertEquals("b", list.removeAt(1))
        list.undo()
        assertEquals(listOf("a", "b"), list.items)
    }

    @Test
    fun `Delete all and Undo`() {
        val list = WaypointList(listOf("a", "b", "c"))
        list.clear()
        assertEquals(0, list.size)
        assertEquals(3, list.undo().size)
        assertEquals(listOf("a", "b", "c"), list.items)
        val empty = WaypointList<String>()
        empty.clear()
        assertFalse(empty.canUndo)
    }

    @Test
    fun `after a new waypoint the delete before it can no longer be undone`() {
        val list = WaypointList(listOf("a", "b"))
        list.removeAt(0)
        list.forgetUndo()
        list.add("c")
        assertFalse(list.canUndo)
        assertEquals(listOf("b", "c"), list.items)
    }

    @Test
    fun `a saved route longer than the limit is cut to the limit`() {
        assertEquals(50, WaypointList((1..80).toList()).size)
        assertEquals(3, WaypointList((1..80).toList(), max = 3).size)
    }
}
