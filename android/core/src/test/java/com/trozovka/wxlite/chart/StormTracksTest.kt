package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StormTracksTest {
    private val h6 = 6 * 3600L
    private fun low(lat: Double, lon: Double) = PressureSystem(CenterType.LOW, lat, lon, 990.0)

    private val lowTracks = LowTracks.build(listOf(
        0L to listOf(low(-5.0, 84.0), low(45.0, -30.0)),
        h6 to listOf(low(-6.0, 83.0), low(46.0, -27.0)),
        2 * h6 to listOf(low(-7.0, 82.0), low(47.0, -24.0)),
    ))
    private val times = listOf(0L, h6, 2 * h6)

    @Test
    fun `the forecast positions of the warning centre are used when the storm file has them`() {
        val storm = Storm("a", "Man-Yi", "TY", 960, 16.1, 120.5, track = listOf(
            StormFix(2 * h6, 16.9, 118.4, 80), StormFix(0L, 16.1, 120.5, 90), StormFix(4 * h6, 17.9, 116.4, 70),
        ))
        val path = StormTracks.resolve(listOf(storm), lowTracks, times).single()
        assertTrue(path.official)
        assertEquals(listOf(0L, 2 * h6, 4 * h6), path.fixes.map { it.timeSeconds })     // put in time order
        val mid = path.positionAt(h6)!!
        assertEquals(16.5, mid.first, 0.001); assertEquals(119.45, mid.second, 0.001)
        assertEquals(16.1, path.positionAt(-h6)!!.first, 0.0)       // before the first position: shown there
        assertNull(path.positionAt(5 * h6))                         // after the last: not shown
    }

    @Test
    fun `without forecast positions the cyclone follows the low at its place in the downloaded pressure`() {
        val storm = Storm("b", "Bertrand", "TC", 968, -5.1, 84.2)
        val path = StormTracks.resolve(listOf(storm), lowTracks, times).single()
        assertFalse(path.official)
        assertEquals(3, path.fixes.size)
        assertEquals(-7.0, path.positionAt(2 * h6)!!.first, 0.0)
        assertTrue(StormTracks.isCyclone(listOf(path), h6, -6.0, 83.0))
        assertFalse(StormTracks.isCyclone(listOf(path), h6, 46.0, -27.0))
    }

    @Test
    fun `a cyclone with no low near it stays at its reported position`() {
        val storm = Storm("c", "Far", "TS", null, 20.0, 150.0)
        val path = StormTracks.resolve(listOf(storm), lowTracks, times).single()
        assertTrue(path.fixes.isEmpty())
        assertEquals(Pair(20.0, 150.0), path.positionAt(h6))
    }

    @Test
    fun `a track across longitude 180 is followed the short way`() {
        val storm = Storm("d", "Dateline", "TC", null, -15.0, 178.0, track = listOf(StormFix(0L, -15.0, 178.0), StormFix(2 * h6, -16.0, -178.0)))
        val mid = StormTracks.resolve(listOf(storm), emptyList(), times).single().positionAt(h6)!!
        assertEquals(180.0, Math.abs(mid.second), 0.001)
    }

    @Test
    fun `a storm with no position is left out`() {
        val storm = Storm("e", "Broken", "TC", null, Double.NaN, Double.NaN)
        assertTrue(StormTracks.resolve(listOf(storm), lowTracks, times).isEmpty())
    }
}
