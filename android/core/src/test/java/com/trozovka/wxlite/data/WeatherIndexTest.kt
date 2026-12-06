package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherIndexTest {
    private val run = 1796536800L       // 2026-12-06 06:00 UTC
    private fun ref(tile: String, hour: Int, runSeconds: Long = run) = WeatherFileRef(tile, hour, runSeconds + hour * 3600L)

    @Test
    fun `nothing on the phone`() {
        val index = WeatherIndex(emptyList())
        assertTrue(index.isEmpty)
        assertTrue(index.times.isEmpty())
        assertNull(index.runSeconds)
        assertEquals(0, index.spanHours)
        assertEquals(0, index.indexNearest(run))
    }

    @Test
    fun `times are the valid times of the files, earliest first, each once`() {
        val index = WeatherIndex(listOf(ref("a", 12), ref("a", 0), ref("b", 0), ref("b", 6), ref("a", 6), ref("b", 12)))
        assertEquals(listOf(run, run + 6 * 3600, run + 12 * 3600), index.times)
        assertEquals(setOf("a", "b"), index.tileIds)
        assertEquals(2, index.filesAt(run + 6 * 3600).size)
        assertEquals(run, index.runSeconds)
        assertEquals(12, index.spanHours)
        assertEquals(6, index.forecastHourAt(run + 6 * 3600))
    }

    @Test
    fun `the chart opens at the time nearest to now`() {
        val index = WeatherIndex((0..24 step 6).map { ref("a", it) })
        assertEquals(0, index.indexNearest(run - 9999))
        assertEquals(1, index.indexNearest(run + 5 * 3600))
        assertEquals(2, index.indexNearest(run + 11 * 3600))
        assertEquals(4, index.indexNearest(run + 99 * 3600))
    }

    @Test
    fun `a download cut off between two model runs - each sea area shows its newest forecast for a time`() {
        val older = run - 6 * 3600
        // area a has the new run, area b still the run before; b also has an old file for the same valid time as a's
        val index = WeatherIndex(listOf(ref("a", 0), ref("a", 6), ref("b", 6, older), ref("b", 12, older), ref("a", 12, older)))
        assertEquals(run, index.runSeconds)
        val at = index.filesAt(run + 6 * 3600)
        assertEquals(2, at.size)
        assertEquals(6, at.single { it.tileId == "a" }.hour)        // new run +6, not old run +12
        assertEquals(12, at.single { it.tileId == "b" }.hour)       // b has only the old one
    }

    @Test
    fun `file names`() {
        assertEquals("f006.wxl", WeatherIndex.fileName(6))
        assertEquals("f240.wxl", WeatherIndex.fileName(240))
        assertEquals(6, WeatherIndex.hourOfFileName("f006.wxl"))
        assertEquals(240, WeatherIndex.hourOfFileName("f240.wxl"))
        assertNull(WeatherIndex.hourOfFileName("f006.wxl.part"))
        assertNull(WeatherIndex.hourOfFileName("manifest.json"))
        assertNull(WeatherIndex.hourOfFileName("fabc.wxl"))
    }

    @Test
    fun `run time from the published list of files`() {
        assertEquals(run, WeatherIndex.parseRunTime("2026-12-06T06:00:00+00:00"))
        assertEquals(run, WeatherIndex.parseRunTime("2026-12-06T06:00:00"))
        assertNull(WeatherIndex.parseRunTime(""))
        assertNull(WeatherIndex.parseRunTime(null))
        assertNull(WeatherIndex.parseRunTime("not a time at all, sorry"))
    }
}
