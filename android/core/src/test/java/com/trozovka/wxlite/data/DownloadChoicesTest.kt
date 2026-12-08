package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadChoicesTest {
    private fun choices(route: List<String> = listOf("a", "b"), screen: List<String> = listOf("a"), last: WeatherArea? = null) =
        DownloadChoices(route, screen, ForecastTier.FREE, last)

    @Test
    fun `only Your route and This screen, with their sizes - no Whole world`() {
        val c = choices()
        assertEquals(listOf(WeatherArea.ROUTE, WeatherArea.SCREEN), c.rows.map { it.area })
        assertEquals("Your route (about 65 KB)", c.rows[0].label)
        assertEquals("This screen (about 35 KB)", c.rows[1].label)
        assertTrue(c.rows.none { it.area == WeatherArea.WORLD })
    }

    @Test
    fun `no route, or a screen with no weather in it - those rows are left out, and can leave none`() {
        assertEquals(listOf(WeatherArea.SCREEN), choices(route = emptyList()).rows.map { it.area })
        assertTrue(choices(route = emptyList(), screen = emptyList()).rows.isEmpty())
    }

    @Test
    fun `the row marked at opening is the one taken last time, else the first`() {
        assertEquals(0, choices().first)
        assertEquals(1, choices(last = WeatherArea.SCREEN).first)
        // last time all sea areas (the first download): the first row
        assertEquals(0, choices(last = WeatherArea.WORLD).first)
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
        assertEquals(WeatherArea.SCREEN, c.taken(marked = 1, tapped = 1).area)
        assertEquals(WeatherArea.ROUTE, c.taken(marked = 0, tapped = 1).area)
    }

    @Test
    fun `if the list gives no marked row the tapped row is used, then the row marked at opening - never nothing`() {
        val c = choices(last = WeatherArea.SCREEN)
        assertEquals(WeatherArea.ROUTE, c.taken(marked = -1, tapped = 0).area)
        assertEquals(WeatherArea.SCREEN, c.taken(marked = -1, tapped = null).area)
        assertEquals(WeatherArea.SCREEN, c.taken(marked = 99, tapped = 77).area)
        for (marked in -2..5) for (tapped in listOf(null, -1, 0, 1, 2, 3)) assertTrue(c.taken(marked, tapped).tileIds.isNotEmpty())
    }

    @Test
    fun `the world weather line says the size, for Free and for Pro`() {
        assertEquals(24, AllAreas.tiles().size)
        assertEquals("Getting the world weather, about 770 KB...", AllAreas.progress(ForecastTier.FREE, 0, 0))
        assertEquals("Getting the world weather, about 770 KB: 3 of 120 files", AllAreas.progress(ForecastTier.FREE, 3, 120))
        assertTrue(AllAreas.progress(ForecastTier.PAID, 0, 0).startsWith("Getting the world weather, about 2."))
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
