package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherFieldTest {

    @Test
    fun `one sea area lands at its own place and the rest stays empty`() {
        val f = WeatherField.of(listOf(TestFields.tile(0, 60) { lat, lon -> (1000 + lat + lon / 10).toFloat() }))!!
        assertEquals(1, f.stepDeg)
        assertEquals(151, f.nLat)       // 60 S to 90 N
        assertEquals(360, f.nLon)
        // 10 N 70 E is in the area
        val r = f.rowOf(10.0).toInt(); val c = f.colOf(70.0).toInt()
        assertEquals(1017.0f, f.p(r, c), 0.001f)
        assertEquals(3, f.u(r, c)); assertEquals(-4, f.v(r, c))
        // 10 N 130 E is not downloaded
        assertFalse(f.has(r, f.colOf(130.0).toInt()))
        assertTrue(f.windKnots(r, f.colOf(130.0).toInt()).isNaN())
        assertEquals(5 * WeatherField.MS_TO_KNOTS, f.windKnots(r, c).toDouble(), 0.01)
        assertEquals(1_000_000L, f.validTimeSeconds)
    }

    @Test
    fun `two neighbouring areas join with no gap on their shared edge`() {
        val value = { lat: Double, lon: Double -> (1000 + lat).toFloat() }
        val f = WeatherField.of(listOf(TestFields.tile(0, 60, value = value), TestFields.tile(0, 120, value = value)))!!
        val r = f.rowOf(15.0).toInt()
        for (lon in 60..180) assertTrue("no weather at $lon E", f.has(r, f.colOf(lon.toDouble()).toInt()))
    }

    @Test
    fun `areas either side of longitude 180 join, columns wrap round the world`() {
        val value = { _: Double, _: Double -> 1010f }
        val f = WeatherField.of(listOf(TestFields.tile(0, 120, value = value), TestFields.tile(0, -180, value = value)))!!
        val r = f.rowOf(10.0).toInt()
        val col179 = f.colOf(179.0).toInt()
        assertTrue(f.has(r, col179))
        assertTrue(f.has(r, col179 + 1))      // 180 = column 0 again
        assertTrue(f.has(r, col179 + 2))      // 179 W
        assertEquals(f.p(r, 0), f.p(r, f.nLon), 0f)
        assertEquals(0, f.wrapCol(360)); assertEquals(359, f.wrapCol(-1))
    }

    @Test
    fun `the coarser grid of days 4 to 10 makes a 2-degree field`() {
        val f = WeatherField.of(listOf(TestFields.tile(30, -60, step = 2) { _, _ -> 1000f }))!!
        assertEquals(2, f.stepDeg)
        assertEquals(76, f.nLat)
        assertEquals(180, f.nLon)
        assertTrue(f.has(f.rowOf(40.0).toInt(), f.colOf(-30.0).toInt()))
    }

    @Test
    fun `a file on another spacing is left out, and nothing at all gives no field`() {
        val one = TestFields.tile(0, 0, step = 1) { _, _ -> 1000f }
        val two = TestFields.tile(0, 60, step = 2) { _, _ -> 1000f }
        val f = WeatherField(1)
        assertTrue(f.put(one))
        assertFalse(f.put(two))
        assertNull(WeatherField.of(emptyList()))
        assertNotNull(WeatherField.of(listOf(one, one, two)))
        assertEquals(1, WeatherField.of(listOf(one, one, two))!!.stepDeg)
    }
}
