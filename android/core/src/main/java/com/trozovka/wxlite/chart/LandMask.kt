package com.trozovka.wxlite.chart

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Which points of the weather grid are on land, and which are deep inland
 * (no sea within about 5 degrees). Worked out once from the coastline that
 * comes with the app.
 *
 * This is a chart for the sea. Wind barbs are left off the land. Deep inland
 * the sea-level pressure is a figure worked down from the mountains, not
 * something a ship feels, and its tangle of isobars over high ground only
 * hides the picture; isobars, the colour of lows and H/L marks stop there.
 */
class LandMask(val stepDeg: Int, private val land: BooleanArray, private val inland: BooleanArray) {
    val nLat: Int = (WeatherField.LAT_MAX - WeatherField.LAT_MIN) / stepDeg + 1
    val nLon: Int = 360 / stepDeg

    private fun at(row: Int, col: Int): Int = row * nLon + ((col % nLon) + nLon) % nLon

    fun isLand(row: Int, col: Int): Boolean = row in 0 until nLat && land[at(row, col)]
    fun isDeepInland(row: Int, col: Int): Boolean = row in 0 until nLat && inland[at(row, col)]

    companion object {
        const val INLAND_DEG = 5

        fun build(shapes: List<LandShape>, stepDeg: Int): LandMask {
            val nLat = (WeatherField.LAT_MAX - WeatherField.LAT_MIN) / stepDeg + 1
            val nLon = 360 / stepDeg
            val land = BooleanArray(nLat * nLon)
            val crossings = ArrayList<Double>()
            for (row in 0 until nLat) {
                val lat = (WeatherField.LAT_MIN + row * stepDeg).toDouble()
                for (shape in shapes) {
                    // where this parallel cuts the outline; land lies between each pair of cuts
                    crossings.clear()
                    val n = shape.lats.size
                    for (i in 0 until n) {
                        val j = (i + 1) % n
                        val la = shape.lats[i].toDouble(); val lb = shape.lats[j].toDouble()
                        if ((la <= lat) == (lb <= lat)) continue
                        crossings.add(shape.lons[i] + (lat - la) * (shape.lons[j] - shape.lons[i]) / (lb - la))
                    }
                    crossings.sort()
                    var k = 0
                    while (k + 1 < crossings.size) {
                        val from = ceil((crossings[k] + 180.0) / stepDeg).toInt()
                        val to = floor((crossings[k + 1] + 180.0) / stepDeg).toInt()
                        for (col in from..to) land[row * nLon + ((col % nLon) + nLon) % nLon] = true
                        k += 2
                    }
                }
            }
            // deep inland: land all round, [INLAND_DEG] degrees out (rows past 60 N / 60 S count as land)
            var inland = land.copyOf()
            repeat(ceil(INLAND_DEG.toDouble() / stepDeg).toInt()) {
                val next = BooleanArray(inland.size)
                for (row in 0 until nLat) {
                    for (col in 0 until nLon) {
                        var all = true
                        check@ for (dr in -1..1) {
                            val r = row + dr
                            if (r < 0 || r >= nLat) continue
                            for (dc in -1..1) {
                                if (!inland[r * nLon + ((col + dc) % nLon + nLon) % nLon]) { all = false; break@check }
                            }
                        }
                        next[row * nLon + col] = all
                    }
                }
                inland = next
            }
            return LandMask(stepDeg, land, inland)
        }
    }
}

/** The land masks for the grid spacings in use (1 and 2 degrees), each made once when first asked for. */
class LandMasks(private val shapes: List<LandShape>) {
    private val made = HashMap<Int, LandMask>()

    @Synchronized
    fun forStep(stepDeg: Int): LandMask? {
        if (shapes.isEmpty() || stepDeg <= 0 || 360 % stepDeg != 0) return null
        return made.getOrPut(stepDeg) { LandMask.build(shapes, stepDeg) }
    }
}
