package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitsTest {
    @Test
    fun windSpeedInEachUnit() {
        assertEquals("40 kt", WindUnit.KNOTS.format(40.0))
        // 40 kt = 20.58 m/s = 74.08 km/h = force 8
        assertEquals("21 m/s", WindUnit.MPS.format(40.0))
        assertEquals("74 km/h", WindUnit.KMH.format(40.0))
        assertEquals("F8", WindUnit.BEAUFORT.format(40.0))
    }

    @Test
    fun conversionFactorsAreExact() {
        assertEquals(0.514444, WindUnit.MPS_PER_KNOT, 1e-6)
        assertEquals(1.852, WindUnit.KMH_PER_KNOT, 0.0)
        // 64 kt hurricane: 32.9 m/s, 118.5 km/h
        assertEquals("33 m/s", WindUnit.MPS.format(64.0))
        assertEquals("119 km/h", WindUnit.KMH.format(64.0))
        assertEquals("F12", WindUnit.BEAUFORT.format(64.0))
    }

    @Test
    fun beaufortLimits() {
        assertEquals("F7", WindUnit.BEAUFORT.format(28.0))
        assertEquals("F7", WindUnit.BEAUFORT.format(33.0))
        assertEquals("F8", WindUnit.BEAUFORT.format(34.0))
        assertEquals("F0", WindUnit.BEAUFORT.format(0.0))
    }

    @Test
    fun pressureInEachUnit() {
        assertEquals("1013", PressureUnit.HPA.number(1013.25))
        assertEquals("29.92", PressureUnit.INHG.number(1013.25))
        assertEquals("28.82", PressureUnit.INHG.number(976.0))
        assertEquals("29.53 inHg", PressureUnit.INHG.format(1000.0))
        assertEquals("1000 hPa", PressureUnit.HPA.format(1000.0))
    }

    @Test
    fun listOfLimits() {
        val limits = listOf(28.0, 34.0, 48.0, 64.0)
        assertEquals("28, 34, 48, 64 kt", WindUnit.KNOTS.list(limits))
        assertEquals("14, 17, 25, 33 m/s", WindUnit.MPS.list(limits))
        assertEquals("52, 63, 89, 119 km/h", WindUnit.KMH.list(limits))
        assertEquals("F7, F8, F10, F12", WindUnit.BEAUFORT.list(limits))
    }

    @Test
    fun unknownOrMissingKeyGivesTheDefault() {
        assertEquals(WindUnit.KNOTS, WindUnit.ofKey(null))
        assertEquals(WindUnit.KNOTS, WindUnit.ofKey("nonsense"))
        assertEquals(PressureUnit.HPA, PressureUnit.ofKey(null))
        assertEquals(WindUnit.BEAUFORT, WindUnit.ofKey("bft"))
        assertEquals(PressureUnit.INHG, PressureUnit.ofKey("inhg"))
    }

    @Test
    fun legendFollowsTheUnits() {
        val day = ChartRenderer.legendRows()
        assertEquals("Low: under 1000, 992, 984, 976 hPa", day[0])
        assertEquals("Wind: 28, 34, 48, 64 kt and more", day[1])
        assertEquals("Gale line, 34 kt", day[4])
        val other = ChartRenderer.legendRows(ChartUnits(WindUnit.MPS, PressureUnit.INHG))
        assertEquals("Low: under 29.53, 29.29, 29.06, 28.82 inHg", other[0])
        assertEquals("Wind: 14, 17, 25, 33 m/s and more", other[1])
        assertEquals("Gale line, 17 m/s", other[4])
        // the barb line stays in knots: a feather is 10 kt by definition
        assertTrue(other[5].endsWith("10 kt"))
    }
}
