package com.trozovka.wxlite.chart

import com.trozovka.wxlite.data.GridPoint
import com.trozovka.wxlite.data.WxlFile
import kotlin.math.cos
import kotlin.math.exp

/** Made-up weather for the tests. */
object TestFields {
    /** A whole-world 1-degree field of even pressure. */
    fun flat(hpa: Float = 1015f, step: Int = 1): WeatherField {
        val f = WeatherField(step)
        for (r in 0 until f.nLat) for (c in 0 until f.nLon) f.set(r, c, hpa)
        return f
    }

    /** Lowers (negative [depth]) or raises the pressure round a centre, bell shaped, about [widthDeg] wide. Works across 180. */
    fun bump(f: WeatherField, lat: Double, lon: Double, depth: Double, widthDeg: Double = 6.0) {
        for (r in 0 until f.nLat) {
            for (c in 0 until f.nLon) {
                val dLat = f.latOf(r.toDouble()) - lat
                val dLon = LowTracks.lonDiff(lon, f.lonOf(c.toDouble())) * cos(Math.toRadians(lat))
                val d2 = (dLat * dLat + dLon * dLon) / (widthDeg * widthDeg)
                if (d2 > 12) continue
                f.set(r, c, f.p(r, c) + (depth * exp(-d2)).toFloat(), f.u(r, c), f.v(r, c))
            }
        }
    }

    /** One downloaded file: a sea area with its south-west corner at ([latMin], [lonMin]). */
    fun tile(latMin: Int, lonMin: Int, step: Int = 1, validTime: Long = 1_000_000L, value: (lat: Double, lon: Double) -> Float): WxlFile {
        val nLat = 30 / step + 1
        val nLon = 60 / step + 1
        val points = ArrayList<GridPoint>(nLat * nLon)
        for (r in 0 until nLat) for (c in 0 until nLon) {
            points.add(GridPoint(value((latMin + r * step).toDouble(), (lonMin + c * step).toDouble()), 20, 3, -4))
        }
        return WxlFile(latMin.toFloat(), latMin + 30f, lonMin.toFloat(), lonMin + 60f, nLat, nLon, validTime, points)
    }
}
