package com.trozovka.wxlite.data

import kotlin.math.floor

/**
 * Must match backend/tiles.py's grid exactly — same tile IDs, same
 * boundaries — or the app requests a tile the backend never generated.
 *
 * Ported carefully around one real gotcha: Python's `%` is floored
 * (always non-negative for a positive divisor), Kotlin/Java's `%` is
 * truncated (sign follows the dividend) — they disagree for negative
 * longitudes, which is exactly the input this function has to handle
 * correctly (western hemisphere, and the +/-180 wraparound).
 */
object Tiles {
    const val TILE_LAT_SIZE = 30
    const val TILE_LON_SIZE = 60
    /** 60 S to 90 N. The band 60 N to 90 N was added in December 2026; until it is published those areas are simply not in the list of files. */
    val LAT_RANGE = -60..90
    val LON_RANGE = -180..180

    /** Python-compatible floored modulo (b must be positive). */
    private fun floorMod(a: Double, b: Double): Double {
        val r = a % b
        return if (r < 0) r + b else r
    }

    private fun floorDiv(a: Double, b: Double): Int = floor(a / b).toInt()

    fun tileForPosition(lat: Double, lon: Double): String? {
        val normalizedLon = floorMod(lon + 180.0, 360.0) - 180.0

        if (lat < LAT_RANGE.first || lat >= LAT_RANGE.last) return null

        val tileLat = LAT_RANGE.first + floorDiv(lat - LAT_RANGE.first, TILE_LAT_SIZE.toDouble()) * TILE_LAT_SIZE
        val tileLon = LON_RANGE.first + floorDiv(normalizedLon - LON_RANGE.first, TILE_LON_SIZE.toDouble()) * TILE_LON_SIZE

        return "lat${tileLat}_lon${tileLon}"
    }

    /** Distinct tiles actually containing each of the given lat/lon
     * points, in order of first occurrence -- deliberately NOT the
     * centroid (the average of a spread-out set of points can land
     * nowhere near any of them, in open ocean) and NOT every tile a
     * bounding box touches (pulls in tiles the area barely grazes).
     * Nearby points naturally collapse onto the same tile via distinct(). */
    fun tilesFor(points: List<Pair<Double, Double>>): List<String> =
        points.mapNotNull { (lat, lon) -> tileForPosition(lat, lon) }.distinct()

    /** Every sea area there is, south to north, west to east (24 of them). */
    fun all(): List<String> {
        val ids = ArrayList<String>()
        var lat = LAT_RANGE.first
        while (lat < LAT_RANGE.last) {
            var lon = LON_RANGE.first
            while (lon < LON_RANGE.last) {
                ids.add("lat${lat}_lon${lon}")
                lon += TILE_LON_SIZE
            }
            lat += TILE_LAT_SIZE
        }
        return ids
    }

    /**
     * The sea areas a route needs: every area a leg passes through, not only the areas with a
     * waypoint in them (a long ocean leg can cross an area without one).
     * Legs take the short way round, so a route across longitude 180 is followed correctly.
     * In route order: the areas at the start of the voyage are downloaded first.
     *
     * [marginDeg] would add the areas within that distance of the route. It is 0: a margin of a few
     * degrees doubled the download for a route near the edge of an area (Singapore, Suez), and ship
     * internet is paid by the byte. More sea around the route is one press away: "This screen".
     */
    fun tilesForRoute(points: List<Pair<Double, Double>>, marginDeg: Double = ROUTE_MARGIN_DEG): List<String> {
        val ids = LinkedHashSet<String>()
        fun around(lat: Double, lon: Double) {
            for (dLat in doubleArrayOf(0.0, -marginDeg, marginDeg)) {
                for (dLon in doubleArrayOf(0.0, -marginDeg, marginDeg)) {
                    // the margin never reaches past the weather limit: a point at 59 N still gets its own area
                    val la = (lat + dLat).coerceIn(LAT_RANGE.first.toDouble(), LAT_RANGE.last - 0.001)
                    if (lat < LAT_RANGE.first - marginDeg || lat > LAT_RANGE.last + marginDeg) continue
                    tileForPosition(la, lon + dLon)?.let { ids.add(it) }
                }
            }
        }
        for (i in points.indices) {
            val (lat, lon) = points[i]
            around(lat, lon)
            if (i + 1 < points.size) {
                val (lat2, lon2) = points[i + 1]
                val dLon = floorMod(lon2 - lon + 180.0, 360.0) - 180.0
                val dLat = lat2 - lat
                val steps = kotlin.math.ceil(maxOf(kotlin.math.abs(dLon), kotlin.math.abs(dLat))).toInt()
                for (s in 1 until steps) around(lat + dLat * s / steps, lon + dLon * s / steps)
            }
        }
        return ids.toList()
    }

    /**
     * The sea areas that show in a box of the chart. [lonMin] and [lonMax] may run on past 180
     * (the chart repeats east and west); a box 360 degrees wide or more takes every column.
     */
    fun tilesForBox(latMin: Double, latMax: Double, lonMin: Double, lonMax: Double): List<String> {
        val ids = LinkedHashSet<String>()
        val south = maxOf(latMin, LAT_RANGE.first.toDouble())
        val north = minOf(latMax, LAT_RANGE.last - 0.001)
        if (north < south || lonMax < lonMin) return emptyList()
        var lat = LAT_RANGE.first + floorDiv(south - LAT_RANGE.first, TILE_LAT_SIZE.toDouble()) * TILE_LAT_SIZE
        while (lat <= north) {
            var lon = floorDiv(lonMin, TILE_LON_SIZE.toDouble()) * TILE_LON_SIZE
            var columns = 0
            while (lon <= lonMax && columns < 360 / TILE_LON_SIZE) {
                tileForPosition(lat.toDouble(), lon.toDouble())?.let { ids.add(it) }
                lon += TILE_LON_SIZE
                columns++
            }
            lat += TILE_LAT_SIZE
        }
        return ids.toList()
    }

    const val ROUTE_MARGIN_DEG = 0.0

    /** A tropical cyclone this close to the route (degrees, about 900 nm) is downloaded with the route. */
    const val CYCLONE_REACH_DEG = 15.0

    /**
     * The sea areas of tropical cyclones near the route. A route download takes only the areas the legs
     * pass through, so a cyclone just beside the route (a route along 6 N, a cyclone at 5 S) fell in an
     * area that was not downloaded, and showed with no weather round it: no colour, no gale line.
     * [cyclonePositions] = every known position of every cyclone (now and forecast). Each one within
     * [reachDeg] of the route (any point along its legs) adds its own area.
     */
    fun cycloneTilesNearRoute(
        route: List<Pair<Double, Double>>,
        cyclonePositions: List<Pair<Double, Double>>,
        reachDeg: Double = CYCLONE_REACH_DEG,
    ): List<String> {
        if (route.isEmpty() || cyclonePositions.isEmpty()) return emptyList()
        // points along the legs, about one degree apart
        val along = ArrayList<Pair<Double, Double>>()
        for (i in route.indices) {
            val (lat, lon) = route[i]
            along.add(Pair(lat, lon))
            if (i + 1 < route.size) {
                val (lat2, lon2) = route[i + 1]
                val dLon = floorMod(lon2 - lon + 180.0, 360.0) - 180.0
                val dLat = lat2 - lat
                val steps = kotlin.math.ceil(maxOf(kotlin.math.abs(dLon), kotlin.math.abs(dLat))).toInt()
                for (s in 1 until steps) along.add(Pair(lat + dLat * s / steps, lon + dLon * s / steps))
            }
        }
        val ids = LinkedHashSet<String>()
        for ((cLat, cLon) in cyclonePositions) {
            val near = along.any { (lat, lon) ->
                val dLat = cLat - lat
                val dLon = (floorMod(cLon - lon + 180.0, 360.0) - 180.0) * kotlin.math.cos(Math.toRadians((cLat + lat) / 2.0))
                dLat * dLat + dLon * dLon <= reachDeg * reachDeg
            }
            if (near) tileForPosition(cLat, cLon)?.let { ids.add(it) }
        }
        return ids.toList()
    }
}
