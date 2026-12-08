package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PressureSystemsTest {

    @Test
    fun `finds one low and one high with their central pressure`() {
        val f = TestFields.flat(1014f)
        TestFields.bump(f, 45.0, -30.0, -34.0)     // a 980 low
        TestFields.bump(f, 30.0, 40.0, 16.0, widthDeg = 10.0)       // a 1030 high
        val found = PressureSystems.find(f)
        assertEquals(2, found.size)
        val low = found.single { it.type == CenterType.LOW }
        assertEquals(45.0, low.lat, 0.6); assertEquals(-30.0, low.lon, 0.6)
        assertEquals(980.0, low.hpa, 0.5)
        val high = found.single { it.type == CenterType.HIGH }
        assertEquals(30.0, high.lat, 0.6); assertEquals(40.0, high.lon, 0.6)
        assertEquals(1030.0, high.hpa, 0.5)
    }

    @Test
    fun `small ripples in a flat field are not marked`() {
        val f = TestFields.flat(1012f)
        // 1 hPa dips and bumps, like the daily pressure wave in the tropics
        TestFields.bump(f, 5.0, 60.0, -1.0, widthDeg = 2.0)
        TestFields.bump(f, -5.0, 90.0, 1.0, widthDeg = 2.0)
        assertTrue(PressureSystems.find(f).isEmpty())
    }

    @Test
    fun `a dip in high pressure is not called a low`() {
        val f = TestFields.flat(1030f)
        TestFields.bump(f, 40.0, 150.0, -6.0)      // 1024 at the bottom
        assertTrue(PressureSystems.find(f).none { it.type == CenterType.LOW })
    }

    @Test
    fun `a low right on longitude 180 is found once`() {
        val f = TestFields.flat(1014f)
        TestFields.bump(f, -45.0, 180.0, -30.0)
        val lows = PressureSystems.find(f).filter { it.type == CenterType.LOW }
        assertEquals(1, lows.size)
        assertEquals(180.0, Math.abs(lows[0].lon), 0.6)
    }

    @Test
    fun `the centre is placed between grid points`() {
        val f = TestFields.flat(1014f)
        TestFields.bump(f, 40.3, -20.4, -30.0)
        val low = PressureSystems.find(f).single()
        assertEquals(40.3, low.lat, 0.15)
        assertEquals(-20.4, low.lon, 0.2)
    }

    @Test
    fun `a deep low centred beyond 60 N is marked on the edge when there is no weather north of 60 N`() {
        val f = TestFields.flat(1014f)
        // pressure falls steadily to the north around 20 W: the centre is north of the grid
        for (r in 0 until f.nLat) for (c in 0 until f.nLon) {
            val lat = f.latOf(r.toDouble()); val lon = f.lonOf(c.toDouble())
            if (lat > 40 && Math.abs(lon + 20) < 15) f.set(r, c, (1014 - (lat - 40) * 2 * (1 - Math.abs(lon + 20) / 15)).toFloat())
        }
        // the areas 60 N to 90 N not on the phone (or not published yet)
        for (r in 0 until f.nLat) for (c in 0 until f.nLon) if (f.latOf(r.toDouble()) > 60.0) f.set(r, c, Float.NaN)
        val found = PressureSystems.find(f)
        val edge = found.single { it.beyondEdge }
        assertEquals(60.0, edge.lat, 0.01)
        assertEquals(-20.0, edge.lon, 1.0)
        assertTrue(edge.hpa < 1000)
    }

    @Test
    fun `with weather north of 60 N the same low is found where it is, not marked on an edge`() {
        val f = TestFields.flat(1014f)
        TestFields.bump(f, 66.0, -20.0, -30.0)
        val found = PressureSystems.find(f)
        assertTrue(found.none { it.beyondEdge })
        val low = found.single { it.type == CenterType.LOW }
        assertEquals(66.0, low.lat, 0.6)
    }

    @Test
    fun `no centre is guessed at the edge of the downloaded weather`() {
        // one sea area, lowest pressure on its eastern edge: the real centre may be outside
        val f = WeatherField.of(listOf(TestFields.tile(0, 0) { lat, lon -> (1010 - lon / 4 + Math.abs(lat - 15) / 3).toFloat() }))!!
        assertTrue(PressureSystems.find(f).isEmpty())
    }

    @Test
    fun `the coarser 2-degree grid finds the same low`() {
        val f = TestFields.flat(1014f, step = 2)
        TestFields.bump(f, 46.0, -30.0, -34.0)
        val low = PressureSystems.find(f).single()
        assertEquals(46.0, low.lat, 1.0); assertEquals(-30.0, low.lon, 1.0)
    }
}
