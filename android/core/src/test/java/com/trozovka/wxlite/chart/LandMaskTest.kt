package com.trozovka.wxlite.chart

import com.trozovka.wxlite.map.CoastlineData
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LandMaskTest {
    // the coastline that ships in the app
    private val shapes = LandShape.of(CoastlineData.parse(File("src/main/assets/coastline.bin").readBytes()))
    private val mask = LandMask.build(shapes, 1)

    private fun land(lat: Int, lon: Int) = mask.isLand(lat + 60, lon + 180)
    private fun inland(lat: Int, lon: Int) = mask.isDeepInland(lat + 60, lon + 180)

    @Test
    fun `open ocean is sea`() {
        assertFalse(land(45, -30))      // North Atlantic
        assertFalse(land(0, -150))      // Pacific on the equator
        assertFalse(land(-40, 90))      // Southern Indian Ocean
        assertFalse(land(0, 180)); assertFalse(land(0, -180))
    }

    @Test
    fun `continents are land`() {
        assertTrue(land(20, 10))        // Sahara
        assertTrue(land(50, 90))        // Central Asia
        assertTrue(land(-25, 135))      // Australia
        assertTrue(land(40, -100))      // North America
    }

    @Test
    fun `deep inland is far from the sea only`() {
        assertTrue(inland(20, 10))
        assertTrue(inland(50, 90))
        assertTrue(land(15, 77)); assertFalse(inland(15, 77))       // India: land, but the sea is near
        assertTrue(land(53, -2)); assertFalse(inland(53, -2))       // England
        assertFalse(inland(45, -30))
    }

    @Test
    fun `the 2-degree mask agrees and masks are made once`() {
        val two = LandMask.build(shapes, 2)
        assertEquals(61, two.nLat); assertEquals(180, two.nLon)
        assertTrue(two.isLand((20 + 60) / 2, (10 + 180) / 2))
        assertFalse(two.isLand((44 + 60) / 2, (-30 + 180) / 2))
        val masks = LandMasks(shapes)
        assertTrue(masks.forStep(1) === masks.forStep(1))
        assertNull(masks.forStep(7))
        assertNull(LandMasks(emptyList()).forStep(1))
    }
}
