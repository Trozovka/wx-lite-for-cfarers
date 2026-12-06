package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadChoicesTest {
    private val world = Tiles.all()
    private fun choices(route: List<String> = listOf("a", "b"), screen: List<String> = listOf("a"), last: WeatherArea? = null) =
        DownloadChoices(route, screen, world, ForecastTier.FREE, last)

    @Test
    fun `three rows with their sizes`() {
        val c = choices()
        assertEquals(listOf(WeatherArea.ROUTE, WeatherArea.SCREEN, WeatherArea.WORLD), c.rows.map { it.area })
        assertEquals("Your route (about 65 KB)", c.rows[0].label)
        assertEquals("This screen (about 35 KB)", c.rows[1].label)
        assertEquals("Whole world (about 770 KB)", c.rows[2].label)
        assertEquals(24, c.rows[2].tileIds.size)
    }

    @Test
    fun `no route, or a screen with no weather in it - those rows are left out`() {
        assertEquals(listOf(WeatherArea.SCREEN, WeatherArea.WORLD), choices(route = emptyList()).rows.map { it.area })
        assertEquals(listOf(WeatherArea.WORLD), choices(route = emptyList(), screen = emptyList()).rows.map { it.area })
    }

    @Test
    fun `the row marked at opening is the one taken last time, else the first`() {
        assertEquals(0, choices().first)
        assertEquals(2, choices(last = WeatherArea.WORLD).first)
        assertEquals(1, choices(last = WeatherArea.SCREEN).first)
        // last time the route, now there is no route: the first row
        assertEquals(0, choices(route = emptyList(), last = WeatherArea.ROUTE).first)
    }

    @Test
    fun `DOWNLOAD without touching a row takes the marked row`() {
        val c = choices(last = WeatherArea.SCREEN)
        assertEquals(WeatherArea.SCREEN, c.taken(marked = c.first).area)
    }

    @Test
    fun `a tap on a row and then DOWNLOAD takes that row`() {
        val c = choices()
        assertEquals(WeatherArea.WORLD, c.taken(marked = 2, tapped = 2).area)
        assertEquals(24, c.taken(marked = 2, tapped = 2).tileIds.size)
        // no route: Whole world is the second row
        val two = choices(route = emptyList())
        assertEquals(WeatherArea.WORLD, two.taken(marked = 1, tapped = 1).area)
    }

    @Test
    fun `if the list gives no marked row the tapped row is used, then the row marked at opening - never nothing`() {
        val c = choices(last = WeatherArea.SCREEN)
        assertEquals(WeatherArea.WORLD, c.taken(marked = -1, tapped = 2).area)
        assertEquals(WeatherArea.SCREEN, c.taken(marked = -1, tapped = null).area)
        assertEquals(WeatherArea.SCREEN, c.taken(marked = 99, tapped = 77).area)
        for (marked in -2..5) for (tapped in listOf(null, -1, 0, 1, 2, 3)) assertTrue(c.taken(marked, tapped).tileIds.isNotEmpty())
    }

    @Test
    fun `check for updates - the Play build goes to its Play page, the others to the releases page`() {
        assertEquals(
            listOf("market://details?id=com.trozovka.wx.play", "https://play.google.com/store/apps/details?id=com.trozovka.wx.play"),
            UpdateLink.pages("com.trozovka.wx.play"),
        )
        assertEquals(listOf("https://github.com/Trozovka/wx-lite-for-cfarers/releases/latest"), UpdateLink.pages("com.trozovka.wxlite"))
        assertTrue(UpdateLink.isPlayBuild("a.b.play"))
        assertFalse(UpdateLink.isPlayBuild("com.trozovka.wxlite"))
        assertFalse(UpdateLink.isPlayBuild("com.playground.app"))
        assertFalse(UpdateLink.isPlayBuild("com.trozovka.wx.player"))
    }
}
