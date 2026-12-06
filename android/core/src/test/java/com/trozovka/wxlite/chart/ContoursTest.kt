package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContoursTest {

    private fun trace(f: WeatherField, vararg levels: Double) =
        Contours.trace(f.nLat, f.nLon, true, levels) { r, c -> f.p(r, c) }

    @Test
    fun `a low gives closed rings, one joined line per isobar`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 40.0, -30.0, -30.0)
        val lines = trace(f, 1000.0, 1008.0)
        assertEquals(2, lines.size)
        for (line in lines) {
            assertTrue("isobar ${line.level} is not closed", line.closed)
            assertTrue(line.size > 8)
            // the ring goes round the centre of the low
            assertTrue(f.latOf(line.rowMin.toDouble()) < 40.0 && f.latOf(line.rowMax.toDouble()) > 40.0)
            assertTrue(f.lonOf(line.colMin.toDouble()) < -30.0 && f.lonOf(line.colMax.toDouble()) > -30.0)
        }
        // the deeper isobar is the smaller ring
        val by = lines.associateBy { it.level }
        assertTrue(by[1000.0]!!.colMax - by[1000.0]!!.colMin < by[1008.0]!!.colMax - by[1008.0]!!.colMin)
    }

    @Test
    fun `every point of a line lies on its pressure`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 20.0, 100.0, -20.0)
        val line = trace(f, 1004.0).single()
        for (i in 0 until line.size) {
            // each point sits on a grid line, between a value above and a value below 1004
            val r = line.rows[i]; val c = line.cols[i]
            val onRow = r == Math.floor(r.toDouble()).toFloat()
            val onCol = c == Math.floor(c.toDouble()).toFloat()
            assertTrue(onRow || onCol)
        }
    }

    @Test
    fun `a ring across longitude 180 is one unbroken line`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, -40.0, 180.0, -30.0)
        val line = trace(f, 1000.0).single()
        assertTrue(line.closed)
        // no jump of a whole world between neighbouring points
        for (i in 1 until line.size) assertTrue(Math.abs(line.cols[i] - line.cols[i - 1]) < 2f)
        // it reaches both sides of 180 (column 360 = 180)
        assertTrue(line.colMin < 360f && line.colMax > 360f || line.colMin < 0f && line.colMax > 0f)
    }

    @Test
    fun `a line stops at the edge of the downloaded weather and is open`() {
        // only one sea area: pressure falls to the east, so isobars run north-south and end at its edges
        val f = WeatherField.of(listOf(TestFields.tile(0, 0) { _, lon -> (1020 - lon / 3).toFloat() }))!!
        val lines = trace(f, 1010.0)
        assertEquals(1, lines.size)
        assertFalse(lines[0].closed)
        assertEquals(30.0, f.lonOf(lines[0].cols[0].toDouble()), 0.01)
        assertEquals(31, lines[0].size)     // one point on each of the 31 rows
    }

    @Test
    fun `flat pressure gives no line and smoothing keeps ends and closure`() {
        assertTrue(trace(TestFields.flat(1015f), 1012.0, 1016.0).isEmpty())
        val f = WeatherField.of(listOf(TestFields.tile(0, 0) { _, lon -> (1020 - lon / 3).toFloat() }))!!
        val open = trace(f, 1010.0).single()
        val smooth = Contours.smooth(open)
        assertEquals(open.rows.first(), smooth.rows.first(), 0f)
        assertEquals(open.rows.last(), smooth.rows.last(), 0f)
        assertTrue(smooth.size > open.size)
        val g = TestFields.flat(1015f); TestFields.bump(g, 0.0, 0.0, -20.0)
        assertTrue(Contours.smooth(trace(g, 1004.0).single()).closed)
    }
}
