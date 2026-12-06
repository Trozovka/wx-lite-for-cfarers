package com.trozovka.wxlite.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapTransformTest {

    @Test
    fun `worldToScreen applies scale then translate`() {
        val t = MapTransform(scale = 2.0, translateX = 100.0, translateY = 50.0)
        val (sx, sy) = t.worldToScreen(10.0, 5.0)
        assertEquals(120.0, sx, 0.001) // 10*2 + 100
        assertEquals(60.0, sy, 0.001) // 5*2 + 50
    }

    @Test
    fun `screenToWorld is the exact inverse of worldToScreen`() {
        val t = MapTransform(scale = 3.5, translateX = -40.0, translateY = 220.0)
        val (sx, sy) = t.worldToScreen(17.0, -8.0)
        val (wx, wy) = t.screenToWorld(sx, sy)
        assertEquals(17.0, wx, 0.0001)
        assertEquals(-8.0, wy, 0.0001)
    }

    @Test
    fun `panned shifts translate by the given screen-pixel delta and leaves scale untouched`() {
        val t = MapTransform(scale = 5.0, translateX = 10.0, translateY = 20.0)
        val panned = t.panned(dx = -30.0, dy = 15.0)
        assertEquals(-20.0, panned.translateX, 0.001)
        assertEquals(35.0, panned.translateY, 0.001)
        assertEquals(5.0, panned.scale, 0.001)
    }

    @Test
    fun `zoomed keeps the world point under the focal point fixed on screen`() {
        val t = MapTransform(scale = 1.0, translateX = 0.0, translateY = 0.0)
        val focusX = 100.0
        val focusY = 200.0
        val (worldUnderFocusBefore) = t.screenToWorld(focusX, focusY).let { listOf(it) }

        val zoomed = t.zoomed(factor = 2.0, focusX = focusX, focusY = focusY, minScale = 0.1, maxScale = 100.0)
        val worldUnderFocusAfter = zoomed.screenToWorld(focusX, focusY)

        assertEquals(worldUnderFocusBefore.first, worldUnderFocusAfter.first, 0.001)
        assertEquals(worldUnderFocusBefore.second, worldUnderFocusAfter.second, 0.001)
        assertEquals(2.0, zoomed.scale, 0.001)
    }

    @Test
    fun `zoomed clamps to maxScale and does not overshoot`() {
        val t = MapTransform(scale = 40.0, translateX = 0.0, translateY = 0.0)
        val zoomed = t.zoomed(factor = 3.0, focusX = 0.0, focusY = 0.0, minScale = 1.0, maxScale = 50.0)
        assertEquals(50.0, zoomed.scale, 0.001)
    }

    @Test
    fun `zoomed clamps to minScale and does not undershoot`() {
        val t = MapTransform(scale = 2.0, translateX = 0.0, translateY = 0.0)
        val zoomed = t.zoomed(factor = 0.1, focusX = 0.0, focusY = 0.0, minScale = 1.0, maxScale = 50.0)
        assertEquals(1.0, zoomed.scale, 0.001)
    }

    @Test
    fun `repeated small pans compose additively, same as one large pan`() {
        val t = MapTransform(scale = 1.0, translateX = 0.0, translateY = 0.0)
        val stepped = t.panned(5.0, 5.0).panned(5.0, 5.0).panned(5.0, 5.0)
        val direct = t.panned(15.0, 15.0)
        assertEquals(direct.translateX, stepped.translateX, 0.0001)
        assertEquals(direct.translateY, stepped.translateY, 0.0001)
    }

    @Test
    fun `centeredOn places the given world point exactly at screen center, regardless of prior pan state`() {
        val t = MapTransform(scale = 8.0, translateX = 999.0, translateY = -123.0) // arbitrary prior pan
        val viewWidth = 1080.0
        val viewHeight = 2000.0
        val worldX = 45.0
        val worldY = -20.0

        val centered = t.centeredOn(worldX, worldY, viewWidth, viewHeight)
        val (screenX, screenY) = centered.worldToScreen(worldX, worldY)

        assertEquals(viewWidth / 2.0, screenX, 0.001)
        assertEquals(viewHeight / 2.0, screenY, 0.001)
        assertEquals(t.scale, centered.scale, 0.001) // zoom level preserved, only position changes
    }

    @Test
    fun `centeredOn a real waypoint from the bug report lands exactly at screen center`() {
        // Tampa, one of the four points from the actual device-reported
        // bug (weather rendered nowhere near the passage-plan area) --
        // locks down that the centering MATH is correct. Whether
        // MainActivity actually calls this after Sync is a separate,
        // device-only concern this test can't cover.
        val tampaLat = 27.0 + 42.0 / 60.0
        val tampaLon = -(82.0 + 24.0 / 60.0)
        val worldX = tampaLon // MapCanvasView.worldOf: x = lon
        val worldY = -tampaLat // MapCanvasView.worldOf: y = -lat

        val t = MapTransform(scale = 8.0, translateX = 0.0, translateY = 0.0)
            .centeredOn(worldX, worldY, viewWidth = 1080.0, viewHeight = 2000.0)
        val (screenX, screenY) = t.worldToScreen(worldX, worldY)

        assertEquals(540.0, screenX, 0.001)
        assertEquals(1000.0, screenY, 0.001)
    }

    // ---- the world: zoom-out limit, poles, repeat east and west ----

    @Test
    fun `zoom out stops when the whole world fills the box`() {
        // portrait phone box 1080 x 2000: the height decides, 2000 / 180 px per degree
        assertEquals(2000.0 / 180.0, MapTransform.minScaleFor(1080.0, 2000.0), 1e-9)
        // sideways 2000 x 1080: both sides must be filled, 2000 / 360 < 1080 / 180
        assertEquals(6.0, MapTransform.minScaleFor(2000.0, 1080.0), 1e-9)
        val t = MapTransform(scale = 1.0, translateX = 540.0, translateY = 1000.0).keptOnWorld(1080.0, 2000.0)
        assertEquals(2000.0 / 180.0, t.scale, 1e-9)
        // north pole on the top edge, south pole on the bottom edge: no empty space
        assertEquals(0.0, t.worldToScreen(0.0, -90.0).second, 1e-6)
        assertEquals(2000.0, t.worldToScreen(0.0, 90.0).second, 1e-6)
    }

    @Test
    fun `zoom out has a limit in an upright box and in a sideways box`() {
        // an upright phone box and the same phone turned
        for ((w, h) in listOf(1080.0 to 2000.0, 2000.0 to 1080.0, 720.0 to 720.0)) {
            val min = MapTransform.minScaleFor(w, h)
            // pinch out as far as the fingers go, many times, from any place
            var t = MapTransform(scale = 40.0, translateX = -3000.0, translateY = 700.0)
            repeat(50) { t = t.zoomed(0.5, w / 3, h / 4, min, 200.0).keptOnWorld(w, h) }
            assertEquals("box $w x $h", min, t.scale, 1e-9)
            // the world fills the box: the poles are at or beyond the top and bottom edges ...
            assertTrue(t.worldToScreen(0.0, -90.0).second <= 1e-6)
            assertTrue(t.worldToScreen(0.0, 90.0).second >= h - 1e-6)
            // ... and one whole turn of the world is at least as wide as the box
            assertTrue(360.0 * t.scale >= w - 1e-6)
            // and it is the smallest such scale: one side fits exactly
            assertTrue(Math.abs(360.0 * t.scale - w) < 1e-6 || Math.abs(180.0 * t.scale - h) < 1e-6)
        }
    }

    @Test
    fun `a scale below the limit is brought back whatever asked for it`() {
        // sideways box: the width decides when the box is more than twice as wide as high
        assertEquals(2400.0 / 360.0, MapTransform.minScaleFor(2400.0, 1000.0), 1e-9)
        val t = MapTransform(scale = 0.01, translateX = 0.0, translateY = 0.0).keptOnWorld(2400.0, 1000.0)
        assertEquals(2400.0 / 360.0, t.scale, 1e-9)
        // turning the phone: the upright limit is larger, the view is brought up to it
        val turned = t.keptOnWorld(1000.0, 2400.0)
        assertEquals(2400.0 / 180.0, turned.scale, 1e-9)
    }

    @Test
    fun `north and south stop at the poles`() {
        val dragged = MapTransform(scale = 40.0, translateX = 0.0, translateY = 9000.0).keptOnWorld(1080.0, 2000.0)
        assertEquals(0.0, dragged.worldToScreen(0.0, -90.0).second, 1e-6)        // cannot pull past the north pole
        val other = MapTransform(scale = 40.0, translateX = 0.0, translateY = -9000.0).keptOnWorld(1080.0, 2000.0)
        assertEquals(2000.0, other.worldToScreen(0.0, 90.0).second, 1e-6)        // nor past the south pole
        val fine = MapTransform(scale = 40.0, translateX = 0.0, translateY = 1000.0)
        assertEquals(fine, fine.keptOnWorld(1080.0, 2000.0))                     // inside: untouched
    }

    @Test
    fun `scrolling past 180 carries on in the next copy of the world`() {
        // centre at 185 E is the same place as 175 W
        val t = MapTransform(scale = 20.0, translateX = 0.0, translateY = 1000.0).centeredOn(185.0, 0.0, 1080.0, 2000.0)
        val k = t.keptOnWorld(1080.0, 2000.0)
        assertEquals(-175.0, k.screenToWorld(540.0, 1000.0).first, 1e-9)
        assertEquals(20.0, k.scale, 1e-9)
        // and westward
        val w = MapTransform(scale = 20.0, translateX = 0.0, translateY = 1000.0).centeredOn(-190.0, 0.0, 1080.0, 2000.0).keptOnWorld(1080.0, 2000.0)
        assertEquals(170.0, w.screenToWorld(540.0, 1000.0).first, 1e-9)
    }

    @Test
    fun `longitudes and world copies`() {
        assertEquals(-175.0, MapTransform.normLon(185.0), 1e-9)
        assertEquals(170.0, MapTransform.normLon(-190.0), 1e-9)
        assertEquals(-180.0, MapTransform.normLon(180.0), 1e-9)
        assertEquals(0..0, MapTransform.worldCopies(-50.0, 50.0))
        assertEquals(0..1, MapTransform.worldCopies(130.0, 230.0))      // the frame spans 180: two copies
        assertEquals(-1..0, MapTransform.worldCopies(-230.0, -130.0))
    }
}
