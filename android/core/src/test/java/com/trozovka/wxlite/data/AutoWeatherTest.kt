package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoWeatherTest {
    private val run = 1797184800L       // 2026-12-13 18:00 UTC
    private fun ref(tile: String, hour: Int, runSeconds: Long = run) = WeatherFileRef(tile, hour, runSeconds + hour * 3600L)
    private fun day(tiles: List<String>, runSeconds: Long = run) = WeatherIndex(tiles.flatMap { t -> (0..24 step 6).map { ref(t, it, runSeconds) } })
    private val end = run + 24 * 3600L
    private fun plan(index: WeatherIndex, now: Long, running: Boolean = false, tried: Boolean = false, cancelled: Boolean = false) =
        AutoWeather.plan(index, now, running, tried, cancelled)

    @Test
    fun `no weather on the phone brings the world weather`() {
        assertEquals(AutoWeather.Plan.World, plan(WeatherIndex(emptyList()), run))
    }

    @Test
    fun `weather still in date is never fetched by itself`() {
        val index = day(listOf("lat0_lon60"))
        assertEquals(AutoWeather.Plan.Nothing, plan(index, run))
        assertEquals(AutoWeather.Plan.Nothing, plan(index, end))          // the last forecast time is still now
    }

    @Test
    fun `all weather past its last forecast time fetches the same areas again, in the order of the list`() {
        val index = day(listOf("lat0_lon60", "lat-60_lon-180"))
        assertEquals(AutoWeather.Plan.Again(listOf("lat-60_lon-180", "lat0_lon60")), plan(index, end + 1))
    }

    @Test
    fun `the tester's phone, 19 areas of 13 Dec on the 15th, fetches those 19 areas`() {
        val tiles = Tiles.all().take(19)
        val p = plan(day(tiles), run + 2 * 86400L)
        assertEquals(AutoWeather.Plan.Again(tiles), p)
    }

    @Test
    fun `all areas past their time is the world again`() {
        assertEquals(AutoWeather.Plan.World, plan(day(Tiles.all()), end + 1))
    }

    @Test
    fun `one area still in date keeps everything as it is`() {
        val old = day(listOf("lat0_lon60"), run - 3 * 86400L)
        val fresh = listOf(ref("lat0_lon0", 0), ref("lat0_lon0", 24))
        val index = WeatherIndex((0..24 step 6).map { ref("lat0_lon60", it, run - 3 * 86400L) } + fresh)
        assertEquals(AutoWeather.Plan.Again(listOf("lat0_lon60")), plan(old, end))
        assertEquals(AutoWeather.Plan.Nothing, plan(index, end))
    }

    @Test
    fun `once per opening, never while a download runs, never after Cancel`() {
        val none = WeatherIndex(emptyList())
        assertEquals(AutoWeather.Plan.Nothing, plan(none, run, tried = true))
        assertEquals(AutoWeather.Plan.Nothing, plan(none, run, running = true))
        assertEquals(AutoWeather.Plan.Nothing, plan(none, run, cancelled = true))
        assertEquals(AutoWeather.Plan.Nothing, plan(day(listOf("lat0_lon60")), end + 1, tried = true))
    }

    @Test
    fun `a phone clock not set does not fetch old weather at every opening`() {
        assertEquals(AutoWeather.Plan.Nothing, plan(day(listOf("lat0_lon60")), 0L))
        assertEquals(AutoWeather.Plan.Nothing, plan(day(listOf("lat0_lon60")), -5L))
        // with nothing on the phone the world weather still comes
        assertEquals(AutoWeather.Plan.World, plan(WeatherIndex(emptyList()), 0L))
    }

    @Test
    fun `folders the app does not know are not asked for`() {
        assertEquals(AutoWeather.Plan.World, plan(day(listOf("junk")), end + 1))
        assertEquals(AutoWeather.Plan.Again(listOf("lat0_lon60")), plan(day(listOf("junk", "lat0_lon60")), end + 1))
    }
}
