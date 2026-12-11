package com.trozovka.wxlite.data

import com.trozovka.wxlite.data.WaypointInput.Box
import com.trozovka.wxlite.data.WaypointInput.Result
import com.trozovka.wxlite.data.WaypointInput.Typed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaypointInputTest {

    private fun row(latDeg: String = "", latMin: String = "", lonDeg: String = "", lonMin: String = "", north: Boolean = true, east: Boolean = true) =
        Typed(latDeg, latMin, north, lonDeg, lonMin, east)

    private val empty = row()

    private fun ok(result: Result): List<AreaPoint> {
        assertTrue("expected saved, got $result", result is Result.Ok)
        return (result as Result.Ok).points
    }

    private fun problem(result: Result): Result.Problem {
        assertTrue("expected not saved, got $result", result is Result.Problem)
        return result as Result.Problem
    }

    @Test
    fun `nothing typed in any row is not saved and says so`() {
        val p = problem(WaypointInput.check(listOf(empty, empty, empty)))
        assertEquals(0, p.index)
        assertEquals(Box.LAT_DEG, p.box)
        assertEquals("Nothing typed in yet. Type the latitude and longitude of waypoint 1, then Save.", p.message)
    }

    @Test
    fun `no rows at all (Delete all) clears the route`() {
        assertEquals(emptyList<AreaPoint>(), ok(WaypointInput.check(emptyList())))
        assertEquals("Route cleared. No waypoints.", WaypointInput.savedMessage(0))
    }

    @Test
    fun `one complete waypoint is saved`() {
        val points = ok(WaypointInput.check(listOf(row("14", "36.0", "121", "00.0"))))
        assertEquals(1, points.size)
        assertEquals(14.6, points[0].lat, 1e-9)
        assertEquals(121.0, points[0].lon, 1e-9)
        assertEquals("Route saved: 1 waypoint.", WaypointInput.savedMessage(1))
        assertEquals("Route saved: 3 waypoints.", WaypointInput.savedMessage(3))
    }

    @Test
    fun `south and west are negative`() {
        val p = ok(WaypointInput.check(listOf(row("33", "30", "70", "15", north = false, east = false))))[0]
        assertEquals(-33.5, p.lat, 1e-9)
        assertEquals(-70.25, p.lon, 1e-9)
    }

    @Test
    fun `empty trailing and middle rows are left out, not an error`() {
        val points = ok(WaypointInput.check(listOf(row("1", "0", "103", "50"), empty, row("6", "0", "80", "0"), empty, empty)))
        assertEquals(2, points.size)
    }

    @Test
    fun `empty minutes count as zero`() {
        val p = ok(WaypointInput.check(listOf(row(latDeg = "10", lonDeg = "50"))))[0]
        assertEquals(10.0, p.lat, 1e-9)
        assertEquals(50.0, p.lon, 1e-9)
    }

    @Test
    fun `partly filled row names the waypoint and the missing box`() {
        val good = row("1", "0", "103", "50")
        var p = problem(WaypointInput.check(listOf(good, row(latDeg = "12", latMin = "5"))))
        assertEquals(1, p.index); assertEquals(Box.LON_DEG, p.box)
        assertEquals("Waypoint 2: type the longitude degrees.", p.message)

        p = problem(WaypointInput.check(listOf(row(lonDeg = "121", lonMin = "5"))))
        assertEquals(Box.LAT_DEG, p.box)
        assertEquals("Waypoint 1: type the latitude degrees.", p.message)

        p = problem(WaypointInput.check(listOf(row(latMin = "30", lonDeg = "121"))))
        assertEquals("Waypoint 1: type the latitude degrees.", p.message)
    }

    @Test
    fun `out of range values are refused with the reason`() {
        var p = problem(WaypointInput.check(listOf(row("95", "0", "10", "0"))))
        assertEquals(Box.LAT_DEG, p.box); assertEquals("Waypoint 1: latitude degrees must be 0 to 90.", p.message)

        p = problem(WaypointInput.check(listOf(row("10", "60", "10", "0"))))
        assertEquals(Box.LAT_MIN, p.box); assertEquals("Waypoint 1: latitude minutes must be 0 to 59.9.", p.message)

        p = problem(WaypointInput.check(listOf(row("10", "0", "181", "0"))))
        assertEquals(Box.LON_DEG, p.box); assertEquals("Waypoint 1: longitude degrees must be 0 to 180.", p.message)

        p = problem(WaypointInput.check(listOf(row("10", "0", "100", "75"))))
        assertEquals(Box.LON_MIN, p.box); assertEquals("Waypoint 1: longitude minutes must be 0 to 59.9.", p.message)

        p = problem(WaypointInput.check(listOf(row("90", "1", "0", "0"))))
        assertEquals("Waypoint 1: at 90 degrees latitude the minutes must be 0.", p.message)

        p = problem(WaypointInput.check(listOf(row("0", "0", "180", "0.5"))))
        assertEquals("Waypoint 1: at 180 degrees longitude the minutes must be 0.", p.message)

        // the limits themselves are fine
        assertEquals(2, ok(WaypointInput.check(listOf(row("90", "0", "180", "0"), row("0", "59.9", "0", "59.9")))).size)
    }

    @Test
    fun `the first problem is the one reported`() {
        val p = problem(WaypointInput.check(listOf(row("1", "0", "103", "50"), row("99", "0", "0", "0"), row(latDeg = "5"))))
        assertEquals(1, p.index)
    }

    @Test
    fun `comma as decimal point and spaces around numbers`() {
        val p = ok(WaypointInput.check(listOf(row(" 12 ", "12,5", "121 ", " 30,0"))))[0]
        assertEquals(12 + 12.5 / 60, p.lat, 1e-9)
        assertEquals(121.5, p.lon, 1e-9)
        assertEquals(12.5, WaypointInput.number("12,5")!!, 1e-9)
        assertEquals(12.0, WaypointInput.number("12.")!!, 1e-9)
        assertEquals(0.5, WaypointInput.number(",5")!!, 1e-9)
    }

    @Test
    fun `not a number is refused, never read as something else`() {
        assertNull(WaypointInput.number("1.2.3"))
        assertNull(WaypointInput.number("."))
        assertNull(WaypointInput.number("-5"))
        assertNull(WaypointInput.number("1e2"))
        assertEquals("Waypoint 1: latitude minutes must be 0 to 59.9.", problem(WaypointInput.check(listOf(row("10", "1,2.3", "10", "0")))).message)
        assertEquals("Waypoint 1: latitude degrees must be 0 to 90.", problem(WaypointInput.check(listOf(row("1,5", "0", "10", "0")))).message)
    }

    @Test
    fun `one waypoint alone is a route`() {
        assertEquals(1, ok(WaypointInput.check(listOf(row("14", "36", "121", "0"), empty))).size)
    }

    @Test
    fun `fifty waypoints all saved`() {
        val rows = (0 until 50).map { row("${it % 60}", "0", "${it * 3}", "0") }
        assertEquals(50, ok(WaypointInput.check(rows)).size)
    }
}
