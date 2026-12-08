package com.trozovka.wxlite.chart

import kotlin.math.roundToInt

enum class CenterType { HIGH, LOW }

/** A high or a low on the joined grid. [beyondEdge] = a low whose centre lies north of 60 N or south of 60 S. */
data class PressureSystem(
    val type: CenterType,
    val lat: Double,
    val lon: Double,
    val hpa: Double,
    val beyondEdge: Boolean = false,
)

/**
 * Finds the highs and lows of a [WeatherField].
 *
 * A centre is the lowest (or highest) point within about 4 degrees all round,
 * and the pressure about 6 degrees away must be clearly higher (or lower) in
 * every direction. That is what a closed isobar round an L or H means on a
 * paper chart, and it leaves out the small ripples a model field is full of.
 * A "low" above 1016 hPa or a "high" below 1016 hPa is only a dip or a bump
 * in a flat field and is not marked. Highs are marked at sea only.
 *
 * The centre is placed between grid points (by the pressures either side),
 * so a low followed from time to time moves smoothly, not in grid steps.
 */
object PressureSystems {
    private val RING = arrayOf(intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(0, 1), intArrayOf(-1, 1),
        intArrayOf(-1, 0), intArrayOf(-1, -1), intArrayOf(0, -1), intArrayOf(1, -1))

    fun find(
        field: WeatherField,
        windowDeg: Int = 4,
        ringDeg: Int = 6,
        minDepthHpa: Double = 2.0,
        mask: LandMask? = null,
    ): List<PressureSystem> {
        val masked = mask?.takeIf { it.stepDeg == field.stepDeg }
        val w = (windowDeg.toDouble() / field.stepDeg).roundToInt().coerceAtLeast(1)
        val ring = (ringDeg.toDouble() / field.stepDeg).roundToInt().coerceAtLeast(w)
        val out = ArrayList<PressureSystem>()
        for (r in 1 until field.nLat - 1) {
            for (c in 0 until field.nLon) {
                val p = field.p(r, c)
                if (p.isNaN()) continue
                if (masked != null && masked.isDeepInland(r, c)) continue
                var isMin = true
                var isMax = true
                var known = true
                scan@ for (dr in -w..w) {
                    val rr = r + dr
                    if (rr < 0 || rr >= field.nLat) continue
                    for (dc in -w..w) {
                        if (dr == 0 && dc == 0) continue
                        val q = field.p(rr, c + dc)
                        if (q.isNaN()) { known = false; break@scan }
                        // equal values: the first one met (lower row, then lower column) is the centre
                        val earlier = dr < 0 || (dr == 0 && dc < 0)
                        if (q < p || (q == p && earlier)) isMin = false
                        if (q > p || (q == p && earlier)) isMax = false
                        if (!isMin && !isMax) break@scan
                    }
                }
                if (!known || (!isMin && !isMax)) continue
                // pressure on a ring further out, eight directions
                var ringMin = Float.MAX_VALUE
                var ringMax = -Float.MAX_VALUE
                for (d in RING) {
                    val rr = (r + d[0] * ring).coerceIn(0, field.nLat - 1)
                    val q = field.p(rr, c + d[1] * ring)
                    if (q.isNaN()) continue
                    if (q < ringMin) ringMin = q
                    if (q > ringMax) ringMax = q
                }
                if (ringMin == Float.MAX_VALUE) continue
                val type = when {
                    isMin && ringMin - p >= minDepthHpa && p <= MAX_LOW_HPA -> CenterType.LOW
                    isMax && p - ringMax >= minDepthHpa && p >= MIN_HIGH_HPA && masked?.isLand(r, c) != true -> CenterType.HIGH
                    else -> continue
                }
                val row = r + between(field.p(r - 1, c), p, field.p(r + 1, c))
                val col = c + between(field.p(r, c - 1), p, field.p(r, c + 1))
                out.add(PressureSystem(type, field.latOf(row), MapLon.norm(field.lonOf(col)), p.toDouble()))
            }
        }
        out.addAll(lowsBeyondEdge(field))
        return out
    }

    const val MAX_LOW_HPA = 1016f
    const val MIN_HIGH_HPA = 1016f

    /** Where the turning point lies between three equally spaced values: -0.5 .. 0.5 from the middle one. */
    private fun between(before: Float, middle: Float, after: Float): Double {
        if (before.isNaN() || after.isNaN()) return 0.0
        val curve = before - 2.0 * middle + after
        if (curve == 0.0) return 0.0
        return (0.5 * (before - after) / curve).coerceIn(-0.5, 0.5)
    }

    /**
     * A deep low whose centre lies beyond the weather limit (60 N / 60 S) shows only as the lowest
     * pressure along that edge, still falling towards it. It is marked there, not hidden.
     */
    private fun lowsBeyondEdge(field: WeatherField): List<PressureSystem> {
        val out = ArrayList<PressureSystem>()
        val w = (4.0 / field.stepDeg).roundToInt().coerceAtLeast(1)
        // 60 S is always the edge. 60 N is an edge only where there is no weather north of it
        // (the areas 60 N to 90 N not downloaded, or not published yet).
        val north = field.rowOf(WeatherField.NORTH_EDGE_LAT.toDouble()).roundToInt()
        for ((row, inner, outer) in listOf(Triple(0, 1, -1), Triple(north, north - 1, north + 1))) {
            for (c in 0 until field.nLon) {
                if (outer >= 0 && field.has(outer, c)) continue
                val p = field.p(row, c)
                if (p.isNaN() || p >= 1000f) continue
                val q = field.p(inner, c)
                if (q.isNaN() || p >= q) continue
                var lowest = true
                for (dc in -w..w) {
                    if (dc == 0) continue
                    val s = field.p(row, c + dc)
                    if (s.isNaN()) continue
                    if (s < p || (s == p && dc < 0)) { lowest = false; break }
                }
                if (lowest) {
                    out.add(PressureSystem(CenterType.LOW, field.latOf(row.toDouble()), field.lonOf(c.toDouble()), p.toDouble(), beyondEdge = true))
                }
            }
        }
        return out
    }
}

/** Longitude kept between 180 W and 180 E. */
object MapLon {
    fun norm(lon: Double): Double {
        var l = (lon + 180.0) % 360.0
        if (l < 0) l += 360.0
        return l - 180.0
    }
}
