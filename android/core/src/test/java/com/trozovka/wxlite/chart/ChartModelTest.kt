package com.trozovka.wxlite.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartModelTest {

    @Test
    fun `isobars are every 4 hPa`() {
        val f = TestFields.flat(1015f)
        TestFields.bump(f, 45.0, -30.0, -34.0)
        val model = ChartModel.build(f)
        val levels = model.isobars.map { it.level }.toSet()
        assertTrue(levels.all { it % 4.0 == 0.0 })
        assertTrue(levels.containsAll(listOf(984.0, 988.0, 992.0, 996.0, 1000.0, 1004.0, 1008.0, 1012.0)))
        assertEquals(1, model.systems.size)
        assertTrue(model.tint[0].pieces > 0)
    }

    @Test
    fun `sea areas with no weather are listed`() {
        val f = WeatherField.of(listOf(TestFields.tile(0, 60) { _, _ -> 1010f }, TestFields.tile(30, 60) { _, _ -> 1010f }))!!
        val model = ChartModel.build(f)
        assertEquals(22, model.missingTiles.size)
        assertTrue(TileBox(0, 60) !in model.missingTiles)
        assertTrue(TileBox(0, 120) in model.missingTiles)
        assertTrue(ChartModel.build(TestFields.flat()).missingTiles.isEmpty())
    }

    @Test
    fun `a gale area gets its limit line and its strongest wind`() {
        val f = TestFields.flat(1000f)
        // a patch of 40 kt (about 21 m/s) wind, 46 kt at its middle
        for (lat in 40..50) for (lon in -40..-25) f.set(lat + 60, lon + 180, 1000f, u = 21, v = 0)
        f.set(45 + 60, -32 + 180, 1000f, u = 24, v = 0)
        val model = ChartModel.build(f)
        assertTrue(model.galeLines.any { it.level == ChartModel.GALE_KNOTS && it.closed })
        val max = model.windMaxima.single()
        assertEquals(45.0, max.lat, 0.0); assertEquals(-32.0, max.lon, 0.0)
        assertEquals(46.7, max.knots, 0.2)
        assertEquals("GALE", ChartRenderer.windWarning(max.knots))
        assertEquals("STORM", ChartRenderer.windWarning(50.0))
        assertEquals("HURRICANE", ChartRenderer.windWarning(70.0))
        assertEquals(null, ChartRenderer.windWarning(30.0))
    }
}
