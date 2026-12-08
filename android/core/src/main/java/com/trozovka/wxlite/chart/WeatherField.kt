package com.trozovka.wxlite.chart

import com.trozovka.wxlite.data.WxlFile
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The weather of one forecast time, all downloaded sea areas joined into one
 * grid: 60 S to 90 N, all the way round the world. A point with no weather
 * (area not downloaded) holds NaN pressure.
 *
 * One grid instead of one per area means isobars, lows and the tint carry on
 * across the joins between areas and across longitude 180.
 *
 * Row 0 is 60 S, the last row is 90 N (the pole: every column the same point). Column 0 is 180 W; columns wrap, so the
 * column after the last one is column 0 again.
 */
class WeatherField(val stepDeg: Int) {
    val nLat: Int = (LAT_MAX - LAT_MIN) / stepDeg + 1
    val nLon: Int = 360 / stepDeg
    val pressure = FloatArray(nLat * nLon) { Float.NaN }
    private val windU = ByteArray(nLat * nLon)
    private val windV = ByteArray(nLat * nLon)

    /** Valid time (unix seconds) of the files put in. */
    var validTimeSeconds: Long = 0L
        private set

    fun latOf(row: Double): Double = LAT_MIN + row * stepDeg
    fun lonOf(col: Double): Double = -180.0 + col * stepDeg
    fun rowOf(lat: Double): Double = (lat - LAT_MIN) / stepDeg
    fun colOf(lon: Double): Double = (lon + 180.0) / stepDeg

    fun wrapCol(col: Int): Int = ((col % nLon) + nLon) % nLon

    /** Pressure in hPa, or NaN where no weather is downloaded or the row is off the grid. */
    fun p(row: Int, col: Int): Float =
        if (row < 0 || row >= nLat) Float.NaN else pressure[row * nLon + wrapCol(col)]

    fun has(row: Int, col: Int): Boolean = !p(row, col).isNaN()

    fun u(row: Int, col: Int): Int = windU[row * nLon + wrapCol(col)].toInt()
    fun v(row: Int, col: Int): Int = windV[row * nLon + wrapCol(col)].toInt()

    /** Wind speed in knots, or NaN where there is no weather. */
    fun windKnots(row: Int, col: Int): Float {
        if (!has(row, col)) return Float.NaN
        val u = u(row, col).toDouble()
        val v = v(row, col).toDouble()
        return (sqrt(u * u + v * v) * MS_TO_KNOTS).toFloat()
    }

    /** Adds one downloaded file. A file on another grid spacing is left out (returns false). */
    fun put(file: WxlFile): Boolean {
        if (file.nLat < 2 || file.nLon < 2) return false
        val latStep = (file.latMax - file.latMin) / (file.nLat - 1)
        val lonStep = (file.lonMax - file.lonMin) / (file.nLon - 1)
        if (latStep.roundToInt() != stepDeg || lonStep.roundToInt() != stepDeg) return false
        val row0 = rowOf(file.latMin.toDouble()).roundToInt()
        val col0 = colOf(file.lonMin.toDouble()).roundToInt()
        for (r in 0 until file.nLat) {
            val row = row0 + r
            if (row < 0 || row >= nLat) continue
            for (c in 0 until file.nLon) {
                val point = file.pointAt(r, c)
                val i = row * nLon + wrapCol(col0 + c)
                pressure[i] = point.pressureHpa
                windU[i] = point.windU.toByte()
                windV[i] = point.windV.toByte()
            }
        }
        validTimeSeconds = file.validTimeSeconds
        return true
    }

    /** Sets one point directly (tests and tools). */
    fun set(row: Int, col: Int, pressureHpa: Float, u: Int = 0, v: Int = 0) {
        val i = row * nLon + wrapCol(col)
        pressure[i] = pressureHpa
        windU[i] = u.toByte()
        windV[i] = v.toByte()
    }

    val isEmpty: Boolean get() = pressure.all { it.isNaN() }

    companion object {
        const val LAT_MIN = -60
        const val LAT_MAX = 90
        /** The northern edge of the first 24 sea areas. North of it the weather may not be on the phone (or not published yet). */
        const val NORTH_EDGE_LAT = 60
        const val MS_TO_KNOTS = 1.943844

        /** Grid spacing of a file in whole degrees (1 for days 1 to 3, 2 for days 4 to 10). */
        fun stepOf(file: WxlFile): Int =
            if (file.nLat < 2) 1 else ((file.latMax - file.latMin) / (file.nLat - 1)).roundToInt().coerceAtLeast(1)

        /** Joins the files of one forecast time. Files on the commonest spacing win; null when there are none. */
        fun of(files: Collection<WxlFile>): WeatherField? {
            if (files.isEmpty()) return null
            val step = files.groupingBy { stepOf(it) }.eachCount().maxByOrNull { it.value }!!.key
            if (360 % step != 0 || (LAT_MAX - LAT_MIN) % step != 0) return null
            val field = WeatherField(step)
            var any = false
            for (f in files) if (field.put(f)) any = true
            return if (any) field else null
        }
    }
}
