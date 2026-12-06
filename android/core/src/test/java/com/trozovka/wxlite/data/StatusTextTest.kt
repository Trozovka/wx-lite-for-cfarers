package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTextTest {
    private val run = 1796536800L       // 2026-12-06 06:00 UTC
    private fun index(tiles: List<String>, lastHour: Int) =
        WeatherIndex(tiles.flatMap { t -> DownloadPlan.HOURS.filter { it <= lastHour }.map { WeatherFileRef(t, it, run + it * 3600L) } })
    private val now = run + 5 * 3600L

    @Test
    fun `nothing downloaded`() {
        assertEquals("No weather on the phone.", StatusText.describe(WeatherIndex(emptyList()), null, now))
    }

    @Test
    fun `route, 1 day`() {
        val note = DownloadNote(WeatherArea.ROUTE, listOf("a", "b"), complete = true, filesDone = 10, filesTotal = 10)
        assertEquals("Weather for your route, 1 day, made 06 UTC 6 Dec", StatusText.describe(index(listOf("a", "b"), 24), note, now))
    }

    @Test
    fun `whole world, 10 days, and the chosen screen, 3 days`() {
        val world = DownloadNote(WeatherArea.WORLD, Tiles.all(), complete = true)
        assertEquals("Weather for the whole world, 10 days, made 06 UTC 6 Dec", StatusText.describe(index(Tiles.all(), 240), world, now))
        val screen = DownloadNote(WeatherArea.SCREEN, listOf("a"), complete = true)
        assertEquals("Weather for the chosen area, 3 days, made 06 UTC 6 Dec", StatusText.describe(index(listOf("a"), 72), screen, now))
    }

    @Test
    fun `weather kept from a version before this one has no note - the areas are counted`() {
        assertEquals("Weather for 3 sea areas, 1 day, made 06 UTC 6 Dec", StatusText.describe(index(listOf("a", "b", "c"), 24), null, now))
        assertEquals("Weather for 1 sea area, 1 day, made 06 UTC 6 Dec", StatusText.describe(index(listOf("a"), 24), null, now))
    }

    @Test
    fun `a download that was cut off says so and what to press`() {
        val note = DownloadNote(WeatherArea.ROUTE, listOf("a", "b"), complete = false, filesDone = 12, filesTotal = 40)
        val text = StatusText.describe(index(listOf("a"), 24), note, now)
        assertTrue(text.startsWith("Download not finished: 12 of 40 files. Press Download weather."))
        assertTrue(text.contains("made 06 UTC 6 Dec"))
        assertEquals("Download not finished. Press Download weather.", StatusText.describe(WeatherIndex(emptyList()), note, now))
    }

    @Test
    fun `old weather and a route that reaches past the weather are pointed out`() {
        val note = DownloadNote(WeatherArea.ROUTE, listOf("a"), complete = true)
        val old = StatusText.describe(index(listOf("a"), 24), note, run + 40 * 3600L)
        assertTrue(old.endsWith("This weather is old. Press Download weather."))
        val grown = StatusText.describe(index(listOf("a"), 24), note, now, routeTiles = listOf("a", "b"))
        assertTrue(grown.endsWith("Part of your route has no weather. Press Download weather."))
        assertFalse(StatusText.describe(index(listOf("a"), 24), note, now, routeTiles = listOf("a")).contains("Press"))
    }

    @Test
    fun `no em dashes, no technical words in any status`() {
        val notes = listOf(null, DownloadNote(WeatherArea.ROUTE, listOf("a"), true), DownloadNote(WeatherArea.WORLD, listOf("a"), false, 3, 9))
        for (note in notes) for (idx in listOf(WeatherIndex(emptyList()), index(listOf("a"), 24))) for (t in listOf(now, run + 999 * 3600L)) {
            val text = StatusText.describe(idx, note, t, listOf("a", "zz"))
            assertFalse(text, text.contains("—") || text.contains("–"))
            assertFalse(text, text.lowercase().contains("tile") || text.lowercase().contains("cache") || text.lowercase().contains("sync"))
        }
    }

    @Test
    fun `times in words`() {
        assertEquals("06 UTC 6 Dec", StatusText.madeText(run))
        assertEquals("Sun 6 Dec, 12:00 UTC", StatusText.validText(run + 6 * 3600))
    }

    @Test
    fun `the note about the last download is kept as text and read back`() {
        val note = DownloadNote(WeatherArea.SCREEN, listOf("lat0_lon60", "lat0_lon120"), complete = false, filesDone = 7, filesTotal = 10)
        assertEquals(note, DownloadNote.parse(note.toText()))
        assertNull(DownloadNote.parse(""))
        assertNull(DownloadNote.parse(null))
        // a damaged note does no harm
        val odd = DownloadNote.parse("area=moon\ncomplete=maybe\nrubbish")!!
        assertNull(odd.area); assertFalse(odd.complete); assertTrue(odd.tileIds.isEmpty())
    }
}
