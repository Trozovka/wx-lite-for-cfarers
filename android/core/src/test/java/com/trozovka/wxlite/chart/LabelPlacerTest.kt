package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelPlacerTest {

    @Test
    fun `the first label gets its box, an overlapping one does not`() {
        val p = LabelPlacer()
        assertTrue(p.tryPlace(100f, 100f, 200f, 130f))
        assertFalse(p.tryPlace(150f, 110f, 250f, 140f))
        assertTrue(p.tryPlace(200f, 100f, 300f, 130f))      // touching edges is not overlapping
        assertEquals(2, p.placed.size)
    }

    @Test
    fun `a label moves to the next free place round its point`() {
        val p = LabelPlacer()
        p.reserve(80f, 60f, 120f, 100f)      // something already above the point
        val offsets = arrayOf(floatArrayOf(0f, -20f), floatArrayOf(0f, 20f))
        assertEquals(1, p.tryAround(100f, 100f, 40f, 20f, offsets))
        // now both places are taken
        assertEquals(-1, p.tryAround(100f, 100f, 40f, 20f, offsets))
    }

    @Test
    fun `a crowd of labels asked for the same spots never overlap`() {
        val p = LabelPlacer()
        val offsets = arrayOf(floatArrayOf(0f, -18f), floatArrayOf(30f, 0f), floatArrayOf(0f, 18f), floatArrayOf(-30f, 0f))
        var placed = 0
        for (i in 0 until 200) {
            val x = 50f + (i * 37) % 400; val y = 50f + (i * 53) % 300
            if (p.tryAround(x, y, 44f, 16f, offsets) >= 0) placed++
        }
        assertTrue(placed in 20..199)
        val boxes = p.placed
        for (a in boxes.indices) for (b in a + 1 until boxes.size) {
            val overlap = boxes[a][0] < boxes[b][2] && boxes[a][2] > boxes[b][0] && boxes[a][1] < boxes[b][3] && boxes[a][3] > boxes[b][1]
            assertFalse("labels $a and $b overlap", overlap)
        }
    }
}
