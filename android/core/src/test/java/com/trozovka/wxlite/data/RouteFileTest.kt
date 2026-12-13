package com.trozovka.wxlite.data

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Route files are made up for the test: an invented passage, MV Example Star. */
class RouteFileTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ok(name: String?, text: String): RouteFileReader.Result.Ok {
        val r = RouteFileReader.read(name, text.toByteArray())
        assertTrue("expected a route, got $r", r is RouteFileReader.Result.Ok)
        return r as RouteFileReader.Result.Ok
    }

    private fun problem(name: String?, bytes: ByteArray): String {
        val r = RouteFileReader.read(name, bytes)
        assertTrue("expected a problem, got $r", r is RouteFileReader.Result.Problem)
        return (r as RouteFileReader.Result.Problem).message
    }

    private val gpx = """<?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="test" xmlns="http://www.topografix.com/GPX/1/1">
          <metadata><name>Not the route name</name></metadata>
          <wpt lat="1.2000" lon="103.8000"><name>Pilot station</name></wpt>
          <rte>
            <name>Example Star &amp; Co, Singapore to Colombo</name>
            <rtept lat="1.2500" lon="103.7000"><name>WP1</name></rtept>
            <rtept lat="5.9000" lon="95.3000"><name>WP2</name></rtept>
            <rtept lat="6.9000" lon="79.8000"/>
          </rte>
        </gpx>"""

    @Test
    fun gpxRouteWithAWaypoint() {
        val r = ok("passage.gpx", gpx)
        assertEquals("Example Star & Co, Singapore to Colombo", r.route.name)
        assertEquals(1, r.route.lines.size)
        assertEquals(listOf("WP1", "WP2", ""), r.route.lines[0].map { it.name })
        assertEquals(79.8, r.route.lines[0][2].lon, 1e-9)
        assertEquals(listOf(RoutePoint(1.2, 103.8, "Pilot station")), r.route.marks)
        assertEquals(4, r.route.pointCount)
        assertEquals(0, r.skipped)
    }

    @Test
    fun gpxWithWaypointsOnlyJoinsThemInOrder() {
        val r = ok("marks.gpx", """<gpx><wpt lat="10" lon="20"/><wpt lat="11" lon="21"><name>B</name></wpt></gpx>""")
        assertEquals("marks", r.route.name)       // the file name when the file gives none
        assertEquals(1, r.route.lines.size)
        assertEquals(2, r.route.lines[0].size)
        assertTrue(r.route.marks.isEmpty())
    }

    @Test
    fun gpxWithTwoRoutesKeepsBothLines() {
        val r = ok(null, """<gpx:gpx xmlns:gpx="x"><gpx:rte><gpx:rtept lat="1" lon="2"/><gpx:rtept lat="3" lon="4"/></gpx:rte>
            <gpx:rte><gpx:rtept lat="5" lon="6"/><gpx:rtept lat="7" lon="8"/></gpx:rte></gpx:gpx>""")
        assertEquals(2, r.route.lines.size)
        assertEquals("", r.route.name)
    }

    private val rtz = """<?xml version="1.0" encoding="UTF-8"?>
        <route version="1.0" xmlns="http://www.cirm.org/RTZ/1/0">
          <routeInfo routeName="MV Example Star voyage 12" vesselName="MV Example Star"/>
          <waypoints>
            <defaultWaypoint radius="0.5"><leg starboardXTD="0.1" portXTD="0.1"/></defaultWaypoint>
            <waypoint id="1" name="Departure"><position lat="51.9000" lon="4.0500"/></waypoint>
            <waypoint id="2" name="Dover Strait"><position lat="51.0000" lon="1.5000"/><leg geometryType="Loxodrome"/></waypoint>
            <waypoint id="3" name="Ushant"><position lat="48.5000" lon="-5.5000"/></waypoint>
          </waypoints>
          <schedules/>
        </route>"""

    @Test
    fun rtzRoute() {
        val r = ok("voyage.rtz", rtz)
        assertEquals("MV Example Star voyage 12", r.route.name)
        assertEquals(listOf("Departure", "Dover Strait", "Ushant"), r.route.lines[0].map { it.name })
        assertEquals(-5.5, r.route.lines[0][2].lon, 1e-9)
        assertTrue(r.route.marks.isEmpty())
    }

    @Test
    fun theKindIsToldFromTheFileNotTheName() {
        // an RTZ saved with a .gpx name still reads as RTZ
        assertEquals("MV Example Star voyage 12", ok("wrong-name.gpx", rtz).route.name)
    }

    @Test
    fun missingOrWrongPositionsAreLeftOutAndCounted() {
        val r = ok("x.gpx", """<gpx><rte>
            <rtept lat="1" lon="2"/>
            <rtept lon="3"/>
            <rtept lat="abc" lon="4"/>
            <rtept lat="95" lon="4"/>
            <rtept lat="2" lon="3"/>
            </rte></gpx>""")
        assertEquals(2, r.route.lines[0].size)
        assertEquals(3, r.skipped)
        val rt = ok("y.rtz", """<route><waypoints>
            <waypoint id="1"/>
            <waypoint id="2"><position lat="10" lon="10"/></waypoint>
            <waypoint id="3"></waypoint>
            </waypoints></route>""")
        assertEquals(1, rt.route.lines[0].size)
        assertEquals(2, rt.skipped)
    }

    @Test
    fun longitudeOver180IsTakenAsWest() {
        val r = ok("x.gpx", """<gpx><rte><rtept lat="1" lon="190"/><rtept lat="1" lon="200"/></rte></gpx>""")
        assertEquals(-170.0, r.route.lines[0][0].lon, 1e-9)
    }

    @Test
    fun wrongFileTypesGetAPlainMessage() {
        assertEquals(RouteFileReader.NOT_A_ROUTE, problem("notes.txt", "Just some notes, not XML at all".toByteArray()))
        assertEquals(RouteFileReader.NOT_A_ROUTE, problem("page.html", "<html><body>hello</body></html>".toByteArray()))
        assertEquals(RouteFileReader.NOT_A_ROUTE, problem("empty.gpx", ByteArray(0)))
        assertEquals(RouteFileReader.NOT_A_ROUTE, problem("picture.jpg", byteArrayOf(-1, -40, -1, -32, 0, 16, 74, 70)))
        assertTrue(problem("packed.rtz", "PK\u0003\u0004rest".toByteArray()).contains("zip"))
        assertEquals(RouteFileReader.NO_POINTS, problem("blank.gpx", "<gpx><metadata/></gpx>".toByteArray()))
        assertEquals(RouteFileReader.NO_POINTS, problem("blank.rtz", "<route><waypoints/></route>".toByteArray()))
        assertTrue(problem("track.gpx", "<gpx><trk><trkseg><trkpt lat='1' lon='2'/></trkseg></trk></gpx>".toByteArray()).contains("track"))
    }

    @Test
    fun aDoctypeIsSkippedNotRead() {
        val r = ok("x.gpx", """<?xml version="1.0"?><!DOCTYPE gpx [<!ENTITY e SYSTEM "file:///etc/passwd">]>
            <gpx><rte><name>&e;</name><rtept lat="1" lon="2"/><rtept lat="3" lon="4"/></rte></gpx>""")
        assertEquals("&e;", r.route.name)
    }

    @Test
    fun largeFilesAreRefusedPolitely() {
        val big = ByteArray(RouteFileReader.MAX_BYTES + 1) { ' '.code.toByte() }
        assertTrue(problem("big.gpx", big).startsWith("This file is too big"))
        val r = RouteFileReader.read("big.gpx", ByteArrayInputStream(big))
        assertTrue(r is RouteFileReader.Result.Problem && r.message.startsWith("This file is too big"))
        // too many points, though small enough in bytes
        val many = buildString {
            append("<gpx><rte>")
            repeat(RouteFileReader.MAX_POINTS + 1) { append("<rtept lat=\"1\" lon=\"2\"/>") }
            append("</rte></gpx>")
        }
        assertTrue(problem("many.gpx", many.toByteArray()).contains("more than ${RouteFileReader.MAX_POINTS}"))
    }

    @Test
    fun streamOfANormalFileReadsTheSame() {
        val r = RouteFileReader.read("voyage.rtz", ByteArrayInputStream(rtz.toByteArray()))
        assertEquals(3, (r as RouteFileReader.Result.Ok).route.pointCount)
    }

    @Test
    fun keptOnThePhoneAndReadBack() {
        val route = ok("passage.gpx", gpx).route
        assertEquals(route, RouteFile.fromText(route.toText()))
        val file = File(tmp.root, "route-file.txt")
        route.save(file)
        assertEquals(route, RouteFile.load(file))
        assertNull(RouteFile.load(File(tmp.root, "none.txt")))
        assertNull(RouteFile.fromText("something else"))
        // a tab or a new line in a name does not break the kept text
        val odd = RouteFile("a\tb\nc", listOf(listOf(RoutePoint(1.0, 2.0, "x\ty"), RoutePoint(3.0, 4.0))), emptyList())
        assertEquals("a b c", RouteFile.fromText(odd.toText())!!.name)
        assertEquals("x y", RouteFile.fromText(odd.toText())!!.lines[0][0].name)
    }
}
