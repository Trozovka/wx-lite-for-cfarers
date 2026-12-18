package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val route = RouteFile("MV Example Star test passage",
        listOf(listOf(RoutePoint(1.25, 103.7, "WP1"), RoutePoint(5.9, 95.3, "WP2"))), listOf(RoutePoint(1.2, 103.8, "Pilot")))

    private val full = BackupData(
        settings = linkedMapOf("chart_night" to "true", "wind_unit" to "mps", "pressure_unit" to "inhg", "keep_weather_days" to "14"),
        waypoints = listOf(AreaPoint(1.25, 103.75), AreaPoint(-33.9, 18.4)),
        routeFile = route,
    )

    @Test
    fun writtenAndReadBackTheSame() {
        val back = Backup.read(Backup.write(full))!!
        assertEquals(full.settings, back.settings)
        assertEquals(full.waypoints, back.waypoints)
        assertEquals(route, back.routeFile)
    }

    @Test
    fun emptyBackupReadsBackEmpty() {
        val back = Backup.read(Backup.write(BackupData(emptyMap(), emptyList(), null)))!!
        assertTrue(back.settings.isEmpty() && back.waypoints.isEmpty())
        assertNull(back.routeFile)
    }

    @Test
    fun neverHoldsAnythingButTheKnownSettings() {
        val text = Backup.write(BackupData(mapOf("chart_night" to "false", "pro_seen" to "true", "licence" to "x"), emptyList(), null))
        assertTrue("pro_seen" !in text && "licence" !in text)
        // and a hand-made file with other names does not bring them in
        val back = Backup.read("${Backup.HEADER}\nS\tpro_seen\ttrue\nS\twind_unit\tkmh\n")!!
        assertEquals(mapOf("wind_unit" to "kmh"), back.settings)
    }

    @Test
    fun notABackupIsRefused() {
        assertNull(Backup.read(""))
        assertNull(Backup.read("Some other file\nS\twind_unit\tkt"))
        assertNull(Backup.read("<gpx></gpx>"))
    }

    @Test
    fun damagedLinesArePassedOver() {
        val back = Backup.read("${Backup.HEADER}\r\nW\tabc\t1\r\nW\t95\t1\r\nW\t10\t20\r\nrubbish\r\nS\twind_unit\r\nS\tpressure_unit\tinhg\r\n")!!
        assertEquals(listOf(AreaPoint(10.0, 20.0)), back.waypoints)
        assertEquals(mapOf("pressure_unit" to "inhg"), back.settings)
    }

    @Test
    fun saysWhatItHolds() {
        assertEquals("4 settings, 2 typed waypoints, route file MV Example Star test passage with 3 waypoints.", Backup.describe(full))
        assertEquals("0 settings, no typed waypoints, no route file.", Backup.describe(BackupData(emptyMap(), emptyList(), null)))
    }
}
