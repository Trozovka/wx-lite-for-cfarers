package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LowTintTest {

    /** Area of all pieces, in grid squares (shoelace). */
    private fun areaOf(t: TintArea): Double {
        var total = 0.0
        for (p in 0 until t.pieces) {
            val from = t.start(p); val to = t.end(p)
            val n = (to - from) / 2
            var a = 0.0
            for (i in 0 until n) {
                val j = (i + 1) % n
                a += t.coords[from + 2 * i + 1] * t.coords[from + 2 * j] - t.coords[from + 2 * j + 1] * t.coords[from + 2 * i]
            }
            total += Math.abs(a) / 2.0
        }
        return total
    }

    @Test
    fun `nothing is coloured when the pressure is above every limit`() {
        val areas = LowTint.areas(TestFields.flat(1015f))
        assertEquals(4, areas.size)
        assertTrue(areas.all { it.pieces == 0 })
    }

    @Test
    fun `a deep low is coloured in steps, each deeper step a smaller area inside the last`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 50.0, -30.0, -50.0)     // 965 at the centre
        val areas = LowTint.areas(f)
        val sizes = areas.map { areaOf(it) }
        assertTrue(sizes.all { it > 0 })
        for (i in 1 until sizes.size) assertTrue("step $i is not smaller", sizes[i] < sizes[i - 1])
    }

    @Test
    fun `a low of 995 gets the first colour only`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 20.0, 130.0, -20.0)
        val areas = LowTint.areas(f)
        assertTrue(areas[0].pieces > 0)
        assertTrue(areas.drop(1).all { it.pieces == 0 })
    }

    @Test
    fun `the coloured area matches the count of grid points below the limit`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 0.0, 0.0, -40.0, widthDeg = 8.0)
        var below = 0
        for (r in 0 until f.nLat) for (c in 0 until f.nLon) if (f.p(r, c) < 1000f) below++
        // a ring of squares one point = one square, near enough for a round area
        assertEquals(below.toDouble(), areaOf(LowTint.area(f, 1000.0)), below * 0.06)
    }

    @Test
    fun `whole squares in a row are joined into one bar`() {
        val f = TestFields.flat(990f)      // everything below 1000
        val t = LowTint.area(f, 1000.0)
        assertEquals(f.nLat - 1, t.pieces)     // one bar per row of squares, right round the world
        assertEquals(360.0 * 150.0, areaOf(t), 0.001)      // 60 S to 90 N
    }

    @Test
    fun `no colour over a sea area that is not downloaded`() {
        val f = WeatherField.of(listOf(TestFields.tile(30, -60) { _, _ -> 980f }))!!
        assertEquals(30.0 * 60.0, areaOf(LowTint.area(f, 1000.0)), 0.001)
    }

    @Test
    fun `colour step by pressure`() {
        assertEquals(0, LowTint.stepFor(1004.0))
        assertEquals(0, LowTint.stepFor(1000.0))
        assertEquals(1, LowTint.stepFor(999.0))
        assertEquals(2, LowTint.stepFor(990.0))
        assertEquals(3, LowTint.stepFor(980.0))
        assertEquals(4, LowTint.stepFor(960.0))
    }
}
