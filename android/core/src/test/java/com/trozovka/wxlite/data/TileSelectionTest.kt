package com.trozovka.wxlite.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which sea areas are downloaded for a route, for the screen and for the whole world. */
class TileSelectionTest {

    @Test
    fun `the whole world is 24 sea areas, each named once`() {
        val all = Tiles.all()
        assertEquals(24, all.size)
        assertEquals(24, all.toSet().size)
        assertTrue("lat-60_lon-180" in all); assertTrue("lat30_lon120" in all)
        // every one is an area a position can fall in
        assertEquals(all.toSet(), (-60 until 60 step 30).flatMap { lat -> (-180 until 180 step 60).map { lon -> Tiles.tileForPosition(lat + 1.0, lon + 1.0)!! } }.toSet())
    }

    @Test
    fun `a route in one sea area needs one area`() {
        // Colombo to Chennai, well inside 0-30 N, 60-120 E
        assertEquals(listOf("lat0_lon60"), Tiles.tilesForRoute(listOf(Pair(6.9, 79.8), Pair(13.1, 80.3))))
    }

    @Test
    fun `an area a leg only passes through is included, though no waypoint is in it`() {
        // Cape Town (18 E) to Fremantle (115 E) along 34 S: two waypoints, the leg crosses 60..120 E as well
        val tiles = Tiles.tilesForRoute(listOf(Pair(-34.0, 18.5), Pair(-33.0, 115.0)), marginDeg = 0.0)
        assertEquals(listOf("lat-60_lon0", "lat-60_lon60"), tiles)
        val longer = Tiles.tilesForRoute(listOf(Pair(-34.0, 18.5), Pair(-38.0, 145.0)), marginDeg = 0.0)
        assertEquals(listOf("lat-60_lon0", "lat-60_lon60", "lat-60_lon120"), longer)
        // the old rule (areas with a waypoint in them only) left the middle one out
        assertEquals(listOf("lat-60_lon0", "lat-60_lon120"), Tiles.tilesFor(listOf(Pair(-34.0, 18.5), Pair(-38.0, 145.0))))
    }

    @Test
    fun `a route across longitude 180 takes the short way round`() {
        // Yokohama to Honolulu: 140 E to 158 W across the date line, not back over Asia and Europe
        val tiles = Tiles.tilesForRoute(listOf(Pair(35.0, 140.0), Pair(21.0, -158.0)), marginDeg = 0.0)
        assertEquals(listOf("lat30_lon120", "lat0_lon120", "lat0_lon-180"), tiles)
    }

    @Test
    fun `only the areas the route touches are taken - a route near the edge of an area does not pull in the neighbour`() {
        // 2 degrees south of the 30 N line
        assertEquals(listOf("lat0_lon-60"), Tiles.tilesForRoute(listOf(Pair(28.0, -40.0), Pair(28.0, -30.0))))
        // Singapore to Suez: two areas, not four
        val route = listOf(Pair(1.2, 103.8), Pair(5.8, 95.0), Pair(5.9, 80.5), Pair(12.0, 51.5), Pair(12.6, 43.4), Pair(29.9, 32.5))
        assertEquals(listOf("lat0_lon60", "lat0_lon0"), Tiles.tilesForRoute(route))
        // a margin can be asked for: then the neighbour within it comes too
        assertEquals(setOf("lat0_lon-60", "lat30_lon-60"), Tiles.tilesForRoute(listOf(Pair(28.0, -40.0), Pair(28.0, -30.0)), marginDeg = 5.0).toSet())
    }

    @Test
    fun `waypoints beyond the weather limits`() {
        // 62 N is outside the weather: nothing to download for that waypoint alone
        assertTrue(Tiles.tilesForRoute(listOf(Pair(62.0, 20.0))).isEmpty())
        assertTrue(Tiles.tilesForRoute(listOf(Pair(75.0, 20.0))).isEmpty())
        // exactly on the limit counts as inside
        assertEquals(listOf("lat30_lon0"), Tiles.tilesForRoute(listOf(Pair(60.0, 20.0))))
        // Murmansk to Rotterdam: the leg comes down through 60 N into the weather
        assertEquals(listOf("lat30_lon0"), Tiles.tilesForRoute(listOf(Pair(69.0, 33.0), Pair(52.0, 4.0))))
        assertTrue(Tiles.tilesForRoute(emptyList()).isEmpty())
    }

    @Test
    fun `a 50 waypoint route gives each area once, in route order`() {
        val route = (0 until 50).map { Pair(10.0, -170.0 + it * 6.9) }      // west to east right round
        val tiles = Tiles.tilesForRoute(route, marginDeg = 0.0)
        assertEquals(tiles.size, tiles.toSet().size)
        assertEquals("lat0_lon-180", tiles.first())
        assertEquals(6, tiles.size)
    }

    @Test
    fun `this screen - the areas that show in the box`() {
        // a box inside one area
        assertEquals(listOf("lat0_lon60"), Tiles.tilesForBox(5.0, 20.0, 70.0, 100.0))
        // a box over four areas
        assertEquals(setOf("lat0_lon0", "lat0_lon60", "lat30_lon0", "lat30_lon60"), Tiles.tilesForBox(20.0, 40.0, 50.0, 70.0).toSet())
        // a box across 180: east edge given as 190 (the chart repeats)
        assertEquals(setOf("lat0_lon120", "lat0_lon-180"), Tiles.tilesForBox(5.0, 20.0, 170.0, 190.0).toSet())
        // the same seen from the other copy of the world
        assertEquals(setOf("lat0_lon120", "lat0_lon-180"), Tiles.tilesForBox(5.0, 20.0, -190.0, -170.0).toSet())
    }

    @Test
    fun `this screen zoomed right out is the whole world, and a box off the weather is nothing`() {
        assertEquals(Tiles.all().toSet(), Tiles.tilesForBox(-90.0, 90.0, -200.0, 200.0).toSet())
        assertEquals(24, Tiles.tilesForBox(-90.0, 90.0, -200.0, 200.0).size)
        // an upright phone zoomed right out shows about 83 degrees of longitude, all latitudes
        assertEquals(8, Tiles.tilesForBox(-90.0, 90.0, 40.0, 119.0).size)
        assertTrue(Tiles.tilesForBox(65.0, 85.0, 0.0, 30.0).isEmpty())
        assertFalse(Tiles.tilesForBox(55.0, 85.0, 0.0, 30.0).isEmpty())
    }
}
