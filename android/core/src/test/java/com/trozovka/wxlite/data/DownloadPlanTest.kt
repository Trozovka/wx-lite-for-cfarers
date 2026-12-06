package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanTest {

    @Test
    fun `forecast hours are the weather job's list, cut by the forecast length`() {
        assertEquals(27, DownloadPlan.HOURS.size)
        assertEquals(listOf(0, 6, 12, 18, 24), DownloadPlan.hoursFor(ForecastTier.FREE))
        assertEquals(27, DownloadPlan.hoursFor(ForecastTier.PAID).size)
        assertEquals(240, DownloadPlan.hoursFor(ForecastTier.PAID).last())
        assertTrue(84 in DownloadPlan.HOURS && 78 !in DownloadPlan.HOURS)
    }

    @Test
    fun `size grows with the number of sea areas and with the forecast length`() {
        val one = DownloadPlan.estimateBytes(1, ForecastTier.FREE)
        val four = DownloadPlan.estimateBytes(4, ForecastTier.FREE)
        val world = DownloadPlan.estimateBytes(24, ForecastTier.FREE)
        val world10 = DownloadPlan.estimateBytes(24, ForecastTier.PAID)
        assertTrue(one < four && four < world && world < world10)
        assertEquals(0L, DownloadPlan.estimateBytes(0, ForecastTier.FREE))
        // measured on the published data, December 2026: whole world 1 day 683 KB, 10 days 2358 KB of weather
        assertEquals(683_000.0, (world - 24 * 5 * DownloadPlan.REQUEST_BYTES).toDouble(), 20_000.0)
        assertEquals(2_358_000.0, (world10 - 24 * 27 * DownloadPlan.REQUEST_BYTES).toDouble(), 60_000.0)
    }

    @Test
    fun `bundles save the cost of the requests`() {
        val single = DownloadPlan.estimateBytes(24, ForecastTier.PAID)
        val bundled = DownloadPlan.estimateBytes(24, ForecastTier.PAID, bundled = true)
        assertEquals(24 * (27 - 2) * DownloadPlan.REQUEST_BYTES, single - bundled)
        assertEquals(24 * (5 - 1) * DownloadPlan.REQUEST_BYTES,
            DownloadPlan.estimateBytes(24, ForecastTier.FREE) - DownloadPlan.estimateBytes(24, ForecastTier.FREE, bundled = true))
    }

    @Test
    fun `size in words`() {
        assertEquals("about 35 KB", DownloadPlan.sizeText(34_500))
        assertEquals("about 5 KB", DownloadPlan.sizeText(900))
        assertEquals("about 770 KB", DownloadPlan.sizeText(769_000))
        assertEquals("about 2.8 MB", DownloadPlan.sizeText(2_811_000))
        assertEquals("about 1.0 MB", DownloadPlan.sizeText(1_000_000))
    }

    @Test
    fun `forecast length in words`() {
        assertEquals("1 day", DownloadPlan.daysText(ForecastTier.FREE))
        assertEquals("10 days", DownloadPlan.daysText(ForecastTier.PAID))
        assertEquals("3 days", DownloadPlan.spanText(72))
        assertEquals("18 hours", DownloadPlan.spanText(18))
        assertEquals("1 day", DownloadPlan.spanText(30))
    }
}
