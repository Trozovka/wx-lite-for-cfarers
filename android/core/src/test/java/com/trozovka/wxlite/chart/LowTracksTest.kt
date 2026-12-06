package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LowTracksTest {
    private val h6 = 6 * 3600L

    private fun low(lat: Double, lon: Double, hpa: Double = 990.0) = PressureSystem(CenterType.LOW, lat, lon, hpa)

    @Test
    fun `a low is followed through the forecast times`() {
        val steps = listOf(
            0L to listOf(low(40.0, -40.0)),
            h6 to listOf(low(41.0, -37.0)),
            2 * h6 to listOf(low(42.5, -34.0)),
            3 * h6 to listOf(low(44.0, -30.0)),
        )
        val track = LowTracks.build(steps).single()
        assertEquals(4, track.points.size)
        assertEquals(44.0, track.points.last().lat, 0.0)
        assertEquals(2, track.indexAt(2 * h6))
        // half way between two times
        val mid = track.positionAt(h6 / 2)!!
        assertEquals(40.5, mid.first, 0.001); assertEquals(-38.5, mid.second, 0.001)
        assertNull(track.positionAt(10 * h6))
    }

    @Test
    fun `a low crossing longitude 180 stays one track`() {
        val steps = listOf(
            0L to listOf(low(-45.0, 176.0)),
            h6 to listOf(low(-45.5, 179.0)),
            2 * h6 to listOf(low(-46.0, -178.0)),
            3 * h6 to listOf(low(-46.5, -175.0)),
        )
        val tracks = LowTracks.build(steps)
        assertEquals(1, tracks.size)
        assertEquals(4, tracks[0].points.size)
        // between 179 E and 178 W the position passes 180, not 0
        val mid = tracks[0].positionAt(h6 + h6 / 2)!!
        assertTrue("was ${mid.second}", Math.abs(mid.second) > 179.0)
        // distance and course across 180 are the short way round
        assertEquals(3 * 60 * Math.cos(Math.toRadians(45.0)), LowTracks.distanceNm(-45.0, 179.0, -45.0, -178.0), 1.0)
        assertEquals(90.0, LowTracks.bearingDeg(-45.0, 179.0, -45.0, -178.0), 0.5)
        assertEquals(270.0, LowTracks.bearingDeg(-45.0, -178.0, -45.0, 179.0), 0.5)
    }

    @Test
    fun `two lows near each other are not swapped`() {
        val steps = listOf(
            0L to listOf(low(40.0, -40.0, 980.0), low(40.0, -30.0, 1000.0)),
            h6 to listOf(low(40.0, -27.0, 1001.0), low(40.5, -37.5, 978.0)),
        )
        val tracks = LowTracks.build(steps)
        assertEquals(2, tracks.size)
        val deep = tracks.single { it.points[0].hpa == 980.0 }
        assertEquals(978.0, deep.points[1].hpa, 0.0)
    }

    @Test
    fun `a low too far away to be the same one starts a new track`() {
        val steps = listOf(
            0L to listOf(low(40.0, -40.0)),
            h6 to listOf(low(40.0, -10.0)),      // 1400 miles in 6 hours: another low
        )
        val tracks = LowTracks.build(steps)
        assertEquals(2, tracks.size)
        assertTrue(tracks.all { it.points.size == 1 })
    }

    @Test
    fun `a low that fills ends its track, a new low starts one, highs are left out`() {
        val steps = listOf(
            0L to listOf(low(40.0, -40.0), PressureSystem(CenterType.HIGH, 30.0, -20.0, 1030.0)),
            h6 to listOf(low(41.0, -38.0), low(-30.0, 80.0)),
            2 * h6 to listOf(low(-30.5, 81.0)),
        )
        val tracks = LowTracks.build(steps)
        assertEquals(2, tracks.size)
        assertEquals(setOf(2), tracks.map { it.points.size }.toSet())
    }

    @Test
    fun `the 12-hour steps of days 4 to 10 allow twice the distance`() {
        val steps = listOf(
            0L to listOf(low(40.0, -40.0)),
            2 * h6 to listOf(low(40.0, -30.0)),      // 460 miles in 12 hours = 38 kt: the same low
        )
        assertEquals(1, LowTracks.build(steps).size)
    }

    @Test
    fun `nearest finds the track at a place and time`() {
        val tracks = LowTracks.build(listOf(0L to listOf(low(10.0, 120.0), low(40.0, -40.0)), h6 to listOf(low(11.0, 119.0))))
        assertNotNull(LowTracks.nearest(tracks, 0L, 10.5, 120.5, 100.0))
        assertNull(LowTracks.nearest(tracks, 0L, 20.0, 120.0, 100.0))
        assertNull(LowTracks.nearest(tracks, h6, 40.0, -40.0, 100.0))
    }
}
