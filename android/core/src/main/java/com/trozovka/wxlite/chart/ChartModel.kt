package com.trozovka.wxlite.chart

import com.trozovka.wxlite.data.Tiles
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Strongest wind of a gale area. */
data class WindMax(val lat: Double, val lon: Double, val knots: Double)

/** A sea area (data tile) by its south-west corner. */
data class TileBox(val latMin: Int, val lonMin: Int)

/**
 * Everything the chart shows for one forecast time, worked out once from the
 * joined grid: isobars, the coloured areas of lows, highs and lows, gale
 * limits and the sea areas with no weather. Drawing then only has to place
 * it on the screen, so moving and zooming the chart stays light.
 */
class ChartModel(
    val field: WeatherField,
    val isobars: List<ContourLine>,
    val tint: List<TintArea>,
    val systems: List<PressureSystem>,
    val galeLines: List<ContourLine>,
    val windMaxima: List<WindMax>,
    val missingTiles: List<TileBox>,
    val mask: LandMask? = null,
    /** The coloured areas of strong wind, one per limit in [WIND_TINT_KNOTS], weakest first. */
    val windTint: List<TintArea> = emptyList(),
) {
    val timeSeconds: Long = field.validTimeSeconds

    companion object {
        const val ISOBAR_STEP_HPA = 4.0
        const val GALE_KNOTS = 34.0
        const val STORM_KNOTS = 48.0
        const val HURRICANE_KNOTS = 64.0
        /** Wind is coloured from near gale (force 7) up: 28, 34, 48 and 64 kt, each step a shade darker. */
        val WIND_TINT_KNOTS = doubleArrayOf(28.0, GALE_KNOTS, STORM_KNOTS, HURRICANE_KNOTS)

        /** Closed isobars shorter than this many points are specks, not weather, and are left out. */
        private const val MIN_RING_POINTS = 10
        /** The same for loose ends a few points long, left where the weather or the sea chart stops. */
        private const val MIN_LINE_POINTS = 5

        /**
         * [mask] (optional) keeps isobars, the colour of lows and H/L marks off the land deep inland.
         */
        fun build(field: WeatherField, mask: LandMask? = null): ChartModel {
            val inland = mask?.takeIf { it.stepDeg == field.stepDeg }
            val seaPressure: (Int, Int) -> Float =
                if (inland == null) { r, c -> field.p(r, c) } else { r, c -> if (inland.isDeepInland(r, c)) Float.NaN else field.p(r, c) }
            var lo = Float.MAX_VALUE
            var hi = -Float.MAX_VALUE
            for (p in field.pressure) {
                if (p.isNaN()) continue
                if (p < lo) lo = p
                if (p > hi) hi = p
            }
            val levels = ArrayList<Double>()
            if (lo <= hi) {
                var level = ceil(lo / ISOBAR_STEP_HPA) * ISOBAR_STEP_HPA
                while (level <= hi) { levels.add(level); level += ISOBAR_STEP_HPA }
            }
            val isobars = Contours.trace(field.nLat, field.nLon, true, levels.toDoubleArray(), seaPressure)
                .filter { it.size >= (if (it.closed) MIN_RING_POINTS else MIN_LINE_POINTS) }
                .map { Contours.smooth(it) }
            val gale = Contours.trace(field.nLat, field.nLon, true, doubleArrayOf(GALE_KNOTS, STORM_KNOTS)) { r, c -> field.windKnots(r, c) }
                .map { Contours.smooth(it) }
            return ChartModel(
                field = field,
                isobars = isobars,
                tint = LowTint.areas(field, value = seaPressure),
                systems = PressureSystems.find(field, mask = inland),
                galeLines = gale,
                windMaxima = windMaxima(field, mask),
                missingTiles = missingTiles(field),
                mask = inland,
                windTint = windTint(field, inland),
            )
        }

        /**
         * The areas where the wind is at or over each limit of [WIND_TINT_KNOTS]. Worked out with the same
         * code as the colour of lows, on the wind turned negative ("below minus 34" = "34 kt and more").
         * Left off deep inland, like the isobars.
         */
        fun windTint(field: WeatherField, inland: LandMask? = null): List<TintArea> {
            val negWind: (Int, Int) -> Float = { r, c ->
                if (inland != null && inland.isDeepInland(r, c)) Float.NaN else -field.windKnots(r, c)
            }
            return WIND_TINT_KNOTS.map { knots -> LowTint.area(field, -knots + 0.001, negWind) }
        }

        /** The strongest wind of each gale area: highest wind within about 5 degrees, 34 kt or more. */
        fun windMaxima(field: WeatherField, mask: LandMask? = null): List<WindMax> {
            val w = (8.0 / field.stepDeg).roundToInt().coerceAtLeast(1)
            val out = ArrayList<WindMax>()
            for (r in 0 until field.nLat) {
                for (c in 0 until field.nLon) {
                    val k = field.windKnots(r, c)
                    if (k.isNaN() || k < GALE_KNOTS) continue
                    if (mask != null && mask.stepDeg == field.stepDeg && mask.isLand(r, c)) continue
                    var top = true
                    scan@ for (dr in -w..w) {
                        val rr = r + dr
                        if (rr < 0 || rr >= field.nLat) continue
                        for (dc in -w..w) {
                            if (dr == 0 && dc == 0) continue
                            val q = field.windKnots(rr, c + dc)
                            if (q.isNaN()) continue
                            val earlier = dr < 0 || (dr == 0 && dc < 0)
                            if (q > k || (q == k && earlier)) { top = false; break@scan }
                        }
                    }
                    if (top) out.add(WindMax(field.latOf(r.toDouble()), field.lonOf(c.toDouble()), k.toDouble()))
                }
            }
            return out
        }

        /** Sea areas with no weather at this time (looked up at the middle of each area). */
        fun missingTiles(field: WeatherField): List<TileBox> {
            val out = ArrayList<TileBox>()
            var lat = Tiles.LAT_RANGE.first
            while (lat < Tiles.LAT_RANGE.last) {
                var lon = Tiles.LON_RANGE.first
                while (lon < Tiles.LON_RANGE.last) {
                    val r = floor(field.rowOf(lat + Tiles.TILE_LAT_SIZE / 2.0)).toInt()
                    val c = floor(field.colOf(lon + Tiles.TILE_LON_SIZE / 2.0)).toInt()
                    if (!field.has(r, c)) out.add(TileBox(lat, lon))
                    lon += Tiles.TILE_LON_SIZE
                }
                lat += Tiles.TILE_LAT_SIZE
            }
            return out
        }
    }
}
