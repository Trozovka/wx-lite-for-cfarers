package com.trozovka.wxlite.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WeatherPruneTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 24L * 3600L * 1000L
    private val now = 1_800_000_000_000L

    private fun file(dir: File, name: String, ageDays: Double): File =
        File(dir, name).apply {
            parentFile.mkdirs()
            writeBytes(ByteArray(10))
            setLastModified(now - (ageDays * day).toLong())
        }

    @Test
    fun keepChoicesAndDefault() {
        assertEquals(KeepWeather.DAYS_7, KeepWeather.ofKey(null))
        assertEquals(KeepWeather.DAYS_7, KeepWeather.ofKey("rubbish"))
        assertEquals(30, KeepWeather.ofKey("30").days)
        assertEquals(null, KeepWeather.ofKey("never").days)
    }

    @Test
    fun oldIsStrictlyOlderThanTheDays() {
        assertFalse(WeatherPrune.isOld(now - 7 * day, now, 7))
        assertTrue(WeatherPrune.isOld(now - 7 * day - 1, now, 7))
        assertFalse(WeatherPrune.isOld(now - 100 * day, now, null))
        // a file with no date (0) is never taken for old
        assertFalse(WeatherPrune.isOld(0L, now, 7))
    }

    @Test
    fun deletesOnlyOldWeatherFiles() {
        val root = tmp.newFolder("weather")
        val oldArea = File(root, "lat0_lon60")
        val newArea = File(root, "lat0_lon0")
        file(oldArea, "f000.wxl", 9.0)
        file(oldArea, "f006.wxl", 8.0)
        val fresh = file(newArea, "f000.wxl", 1.0)
        val mixedOld = file(newArea, "f006.wxl", 10.0)
        val partial = file(newArea, "f012.wxl.part", 20.0)     // not a weather file name: left alone
        val manifest = file(root, "manifest.json", 20.0)
        val note = file(root, "download.txt", 20.0)
        val storms = file(root, "storms.json", 8.0)

        assertEquals(4, WeatherPrune.deleteOld(root, now, 7))
        assertFalse("an area with nothing left loses its folder", oldArea.exists())
        assertTrue(fresh.exists())
        assertFalse(mixedOld.exists())
        assertTrue(partial.exists())
        assertTrue(manifest.exists())
        assertTrue(note.exists())
        assertFalse(storms.exists())
    }

    @Test
    fun longerChoicesKeepMore() {
        val root = tmp.newFolder("weather")
        val area = File(root, "lat0_lon60")
        file(area, "f000.wxl", 9.0)
        file(area, "f006.wxl", 20.0)
        file(area, "f012.wxl", 40.0)
        assertEquals(1, WeatherPrune.deleteOld(root, now, 30))
        assertEquals(1, WeatherPrune.deleteOld(root, now, 14))
        assertEquals(0, WeatherPrune.deleteOld(root, now, 14))
        assertEquals(1, WeatherPrune.deleteOld(root, now, 7))
        assertFalse(area.exists())
    }

    @Test
    fun neverDeletesNothing() {
        val root = tmp.newFolder("weather")
        val f = file(File(root, "lat0_lon60"), "f000.wxl", 400.0)
        assertEquals(0, WeatherPrune.deleteOld(root, now, KeepWeather.NEVER.days))
        assertTrue(f.exists())
    }

    @Test
    fun emptyOrMissingFolderIsFine() {
        assertEquals(0, WeatherPrune.deleteOld(File(tmp.root, "not-there"), now, 7))
        assertEquals(0, WeatherPrune.deleteOld(tmp.newFolder("empty"), now, 7))
    }
}
