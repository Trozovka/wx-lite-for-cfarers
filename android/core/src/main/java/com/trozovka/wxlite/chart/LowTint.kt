package com.trozovka.wxlite.chart

/**
 * The coloured area of a low: everywhere the pressure is below one limit.
 * Kept as many small pieces (one per grid square, whole squares in a row
 * joined into one bar), each a ring of grid positions: [coords] holds
 * row, col, row, col ... and [starts] the index where each piece begins.
 */
class TintArea(val levelHpa: Double, val coords: FloatArray, val starts: IntArray) {
    val pieces: Int get() = starts.size
    fun start(piece: Int): Int = starts[piece]
    fun end(piece: Int): Int = if (piece + 1 < starts.size) starts[piece + 1] else coords.size
}

/**
 * Colour for lows only. For each limit (1000, 992, 984, 976 hPa) the area
 * below it is found on the phone from the downloaded pressure. The limits
 * are isobar values, so the edge of each colour is an isobar on the chart.
 */
object LowTint {
    val LEVELS = doubleArrayOf(1000.0, 992.0, 984.0, 976.0)

    /** [value] = the pressure to colour by; the default is the field's own. */
    fun areas(
        field: WeatherField,
        levels: DoubleArray = LEVELS,
        value: (row: Int, col: Int) -> Float = { r, c -> field.p(r, c) },
    ): List<TintArea> = levels.map { area(field, it, value) }

    fun area(field: WeatherField, level: Double, value: (row: Int, col: Int) -> Float = { r, c -> field.p(r, c) }): TintArea {
        val coords = ArrayList<Float>()
        val starts = ArrayList<Int>()
        val lv = level.toFloat()
        for (r in 0 until field.nLat - 1) {
            var runStart = -1
            for (c in 0..field.nLon) {
                var full = false
                if (c < field.nLon) {
                    val a = value(r, c); val b = value(r, c + 1)
                    val e = value(r + 1, c + 1); val d = value(r + 1, c)
                    if (!(a.isNaN() || b.isNaN() || d.isNaN() || e.isNaN())) {
                        val ia = a < lv; val ib = b < lv; val ie = e < lv; val id = d < lv
                        if (ia && ib && ie && id) {
                            full = true
                        } else if (ia || ib || ie || id) {
                            // part of the square: walk round its corners, cutting each side where the limit crosses it
                            starts.add(coords.size)
                            val rs = floatArrayOf(r.toFloat(), r.toFloat(), r + 1f, r + 1f)
                            val cs = floatArrayOf(c.toFloat(), c + 1f, c + 1f, c.toFloat())
                            val vs = floatArrayOf(a, b, e, d)
                            for (i in 0 until 4) {
                                val j = (i + 1) % 4
                                val inI = vs[i] < lv; val inJ = vs[j] < lv
                                if (inI) { coords.add(rs[i]); coords.add(cs[i]) }
                                if (inI != inJ) {
                                    val t = (lv - vs[i]) / (vs[j] - vs[i])
                                    coords.add(rs[i] + (rs[j] - rs[i]) * t); coords.add(cs[i] + (cs[j] - cs[i]) * t)
                                }
                            }
                        }
                    }
                }
                if (full) {
                    if (runStart < 0) runStart = c
                } else if (runStart >= 0) {
                    starts.add(coords.size)
                    coords.add(r.toFloat()); coords.add(runStart.toFloat())
                    coords.add(r.toFloat()); coords.add(c.toFloat())
                    coords.add(r + 1f); coords.add(c.toFloat())
                    coords.add(r + 1f); coords.add(runStart.toFloat())
                    runStart = -1
                }
            }
        }
        return TintArea(level, coords.toFloatArray(), starts.toIntArray())
    }

    /** Which colour step a pressure falls in: 0 = not coloured, 1 = below the first limit, and so on. */
    fun stepFor(hpa: Double, levels: DoubleArray = LEVELS): Int = levels.count { hpa < it }
}
