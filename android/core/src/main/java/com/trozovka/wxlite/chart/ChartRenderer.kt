package com.trozovka.wxlite.chart

import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.RouteFile
import com.trozovka.wxlite.data.RoutePoint
import com.trozovka.wxlite.data.Tiles
import com.trozovka.wxlite.map.CoastlinePolygon
import com.trozovka.wxlite.map.MapTransform
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The box the chart is drawn in and how the world sits in it. */
class ChartView(
    val width: Float,
    val height: Float,
    val transform: MapTransform,
    /** Height of the panel over the top of the chart and of the bar over its bottom. */
    val topInset: Float = 0f,
    val bottomInset: Float = 0f,
    /** Screen pixels per dp: sizes are given in dp so the chart looks the same on every screen. */
    val density: Float = 1f,
) {
    val scale: Double get() = transform.scale
    fun x(lon: Double): Float = (lon * transform.scale + transform.translateX).toFloat()
    fun y(lat: Double): Float = (-lat * transform.scale + transform.translateY).toFloat()
    val lonLeft: Double get() = transform.screenToWorld(0.0, 0.0).first
    val lonRight: Double get() = transform.screenToWorld(width.toDouble(), 0.0).first
    val latTop: Double get() = -transform.screenToWorld(0.0, 0.0).second
    val latBottom: Double get() = -transform.screenToWorld(0.0, height.toDouble()).second
}

/** Land outline ready for drawing. */
class LandShape(val lats: FloatArray, val lons: FloatArray) {
    val lonMin: Float = lons.minOrNull() ?: 0f
    val lonMax: Float = lons.maxOrNull() ?: 0f

    companion object {
        fun of(polygons: List<CoastlinePolygon>): List<LandShape> = polygons.filter { it.points.size >= 3 }.map { p ->
            LandShape(FloatArray(p.points.size) { p.points[it].lat.toFloat() }, FloatArray(p.points.size) { p.points[it].lon.toFloat() })
        }
    }
}

/** What to draw. */
class ChartContent(
    /** The weather of the shown time, or null when there is none. */
    val model: ChartModel?,
    /** false = no weather on the phone at all (first start). */
    val anyWeather: Boolean,
    /** Hours after the model run, for the header box. */
    val forecastHour: Int?,
    val lowTracks: List<LowTrack>,
    val stormPaths: List<StormPath>,
    val route: List<AreaPoint>,
    val land: List<LandShape>,
    val palette: ChartPalette,
    /** true = the legend box is open; false = only the small Legend button shows. */
    val legendOpen: Boolean = false,
    /** While a download runs: its progress in words ("Downloading weather: 3 of 10 files"). */
    val progress: String? = null,
    /** Wind speed and pressure units for the words on the chart. The weather itself stays in knots and hPa. */
    val units: ChartUnits = ChartUnits.DEFAULT,
    /** A route opened from a .gpx or .rtz file, drawn as it is (nothing worked out from it). */
    val fileRoute: RouteFile? = null,
)

/**
 * Draws the weather chart: land, the colour of lows, isobars, wind, gales,
 * highs and lows with their tracks, tropical cyclones, the route.
 *
 * No Android in here. It draws through [ChartSurface], so the phone and the
 * picture test on a computer run this same code.
 */
object ChartRenderer {
    private const val ALIGN_LEFT = 0
    private const val ALIGN_CENTRE = 1

    private val COMPASS = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

    fun compassPoint(bearingDeg: Double): String = COMPASS[(((bearingDeg % 360.0) + 360.0) % 360.0 / 22.5).roundToInt() % 16]

    /** Words for the strongest wind of a gale area (Beaufort 8 / 10 / 12 limits). */
    fun windWarning(knots: Double): String? = when {
        knots >= ChartModel.HURRICANE_KNOTS -> "HURRICANE"
        knots >= ChartModel.STORM_KNOTS -> "STORM"
        knots >= ChartModel.GALE_KNOTS -> "GALE"
        else -> null
    }

    /** Degrees between wind barbs so they stay a readable distance apart at this zoom. */
    fun barbStrideCells(pixelsPerDegree: Double, stepDeg: Int, minSpacingPx: Double): Int =
        ceil(minSpacingPx / (pixelsPerDegree * stepDeg)).toInt().coerceAtLeast(1)

    /** Lines of the header box. */
    fun headerLines(timeSeconds: Long, forecastHour: Int?): List<String> {
        val valid = SimpleDateFormat("HH 'UTC' EEE dd MMM yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(timeSeconds * 1000)).uppercase(Locale.US)
        val first = when {
            forecastHour == null -> "SURFACE FORECAST"
            forecastHour <= 0 -> "SURFACE ANALYSIS"
            else -> "SURFACE FORECAST +$forecastHour H"
        }
        return listOf(first, "VALID $valid")
    }

    fun draw(s: ChartSurface, v: ChartView, c: ChartContent) {
        val pal = c.palette
        val d = v.density
        s.rect(0f, 0f, v.width, v.height, pal.sea, fill = true)

        val copies = MapTransform.worldCopies(v.lonLeft, v.lonRight)
        drawLand(s, v, c, copies, fill = true)
        val model = c.model
        if (model != null) {
            drawTint(s, v, model.field, model.tint, copies) { pal.tint[it.coerceAtMost(pal.tint.size - 1)] }
            // strong wind over it, see-through, so the colour of a low still shows under a gale
            if (pal.windTint != 0) drawTint(s, v, model.field, model.windTint, copies) { pal.windTint }
            drawNoWeatherHatch(s, v, model, pal, copies)
        }
        drawGrid(s, v, pal)
        drawLand(s, v, c, copies, fill = false)

        val placer = LabelPlacer()
        val labels = ArrayList<() -> Unit>()      // drawn last, on top of every line
        val isobarLabelSpots = ArrayList<FloatArray>()
        if (model != null) {
            drawIsobars(s, v, model, pal, isobarLabelSpots)
            drawGaleLines(s, v, model, pal)
            drawWind(s, v, model, pal)
        }
        c.fileRoute?.let { drawFileRoute(s, v, it, pal) }
        drawRouteLine(s, v, c, copies)

        // Boxes that are always there are taken first.
        val time = model?.timeSeconds
        val header = if (time != null) headerLines(time, c.forecastHour) else emptyList()
        val headerSize = 10.5f * d
        val headerPad = 6f * d
        val headerLeft = 30f * d
        val headerTop = v.topInset + 20f * d
        val headerW = (header.maxOfOrNull { s.textWidth(it, headerSize) } ?: 0f) + headerPad * 2
        val headerH = header.size * (headerSize + 4f * d) + headerPad
        if (header.isNotEmpty()) placer.reserve(headerLeft, headerTop, headerLeft + headerW, headerTop + headerH)
        val legendButton = if (model != null) legendButtonBox(s, v) else null
        val legendBox = if (c.legendOpen && model != null) legendBox(s, v, c.units) else null
        legendButton?.let { placer.reserve(it[0], it[1], it[2], it[3]) }
        legendBox?.let { placer.reserve(it[0], it[1], it[2], it[3]) }
        // the crosshair
        placer.reserve(v.width / 2f - 10f * d, v.height / 2f - 10f * d, v.width / 2f + 10f * d, v.height / 2f + 10f * d)

        if (time != null) {
            drawStorms(s, v, c, time, copies, placer, labels)
            drawSystems(s, v, c, model, time, copies, placer, labels)
            drawGaleLabels(s, v, model, pal, c.units, copies, placer, labels)
        } else {
            // No weather to give a time: the cyclones are still shown at their reported places.
            drawStorms(s, v, c, Long.MIN_VALUE, copies, placer, labels)
        }
        drawWaypoints(s, v, c, copies, placer, labels)
        if (model != null) {
            val size = 10f * d
            for (spot in isobarLabelSpots) {
                val text = c.units.pressure.number(spot[2].toDouble())
                val w = s.textWidth(text, size) + 6f * d
                val h = size + 4f * d
                // a wide margin round each number keeps them few and apart
                val m = 16f * d
                if (!placer.isFree(spot[0] - w / 2f - m, spot[1] - h / 2f - m, spot[0] + w / 2f + m, spot[1] + h / 2f + m)) continue
                placer.reserve(spot[0] - w / 2f, spot[1] - h / 2f, spot[0] + w / 2f, spot[1] + h / 2f)
                val x = spot[0]; val y = spot[1] + size * 0.36f
                labels.add { s.text(text, x, y, size, pal.isobar, ALIGN_CENTRE, true, pal.sea) }
            }
        }
        for (label in labels) label()

        if (header.isNotEmpty()) {
            s.rect(headerLeft, headerTop, headerLeft + headerW, headerTop + headerH, pal.box, fill = true)
            s.rect(headerLeft, headerTop, headerLeft + headerW, headerTop + headerH, pal.ink, fill = false, width = 1.2f * d)
            header.forEachIndexed { i, line ->
                s.text(line, headerLeft + headerPad, headerTop + headerPad * 0.6f + (headerSize + 4f * d) * (i + 1) - 4f * d, headerSize, pal.ink, ALIGN_LEFT, true)
            }
        }
        legendBox?.let { drawLegend(s, v, pal, it, c.units) }
        legendButton?.let {
            s.rect(it[0], it[1], it[2], it[3], pal.box, fill = true)
            s.rect(it[0], it[1], it[2], it[3], pal.route, fill = false, width = 1.2f * d)
            s.text(LEGEND_BUTTON, (it[0] + it[2]) / 2f, (it[1] + it[3]) / 2f + LEGEND_BUTTON_SIZE * d * 0.36f, LEGEND_BUTTON_SIZE * d, pal.route, ALIGN_CENTRE, true)
        }
        drawCrosshair(s, v, pal)
        drawMessage(s, v, c)
    }

    // ---------- land, grid ----------

    private fun drawLand(s: ChartSurface, v: ChartView, c: ChartContent, copies: IntRange, fill: Boolean) {
        s.pathStart()
        val left = v.lonLeft; val right = v.lonRight
        val m = 24f * v.density     // the cut is made a little outside the box, where it cannot be seen
        var xs = FloatArray(0); var ys = FloatArray(0)
        var cutXs = FloatArray(0); var cutYs = FloatArray(0); var tmpXs = FloatArray(0); var tmpYs = FloatArray(0)
        for (shape in c.land) {
            val n = shape.lats.size
            for (k in copies) {
                val shift = k * 360.0
                if (shape.lonMax + shift < left || shape.lonMin + shift > right) continue
                if (xs.size < n) {
                    xs = FloatArray(n); ys = FloatArray(n)
                    cutXs = FloatArray(n * 2 + 8); cutYs = FloatArray(n * 2 + 8); tmpXs = FloatArray(n * 2 + 8); tmpYs = FloatArray(n * 2 + 8)
                }
                var allIn = true
                for (i in 0 until n) {
                    xs[i] = v.x(shape.lons[i] + shift); ys[i] = v.y(shape.lats[i].toDouble())
                    if (xs[i] < -m || xs[i] > v.width + m || ys[i] < -m || ys[i] > v.height + m) allIn = false
                }
                if (allIn) {
                    for (i in 0 until n) if (i == 0) s.pathMove(xs[i], ys[i]) else s.pathLine(xs[i], ys[i])
                    s.pathClose()
                } else {
                    val count = ScreenClip.polygon(xs, ys, n, -m, -m, v.width + m, v.height + m, cutXs, cutYs, tmpXs, tmpYs)
                    if (count < 3) continue
                    for (i in 0 until count) if (i == 0) s.pathMove(cutXs[i], cutYs[i]) else s.pathLine(cutXs[i], cutYs[i])
                    s.pathClose()
                }
            }
        }
        if (fill) s.pathFill(c.palette.land) else s.pathStroke(c.palette.coast, 1.1f * v.density)
    }

    private fun drawGrid(s: ChartSurface, v: ChartView, pal: ChartPalette) {
        val d = v.density
        val lonMin = v.lonLeft; val lonMax = v.lonRight
        val latMin = v.latBottom.coerceAtLeast(-90.0); val latMax = v.latTop.coerceAtMost(90.0)
        if (lonMax - lonMin > 800 || latMax - latMin > 200) return
        // Spacing follows the zoom (1, 2, 5, 10 or 30 degrees) so the grid never turns into a grey mesh.
        val perDp = v.scale / d
        val step = when {
            perDp >= 44.0 -> 1
            perDp >= 20.0 -> 2
            perDp >= 8.0 -> 5
            perDp >= 2.4 -> 10
            else -> 30
        }
        val size = 9f * d
        val w = 0.8f * d
        var lat = Math.floorDiv(floor(latMin).toInt(), step) * step
        while (lat <= ceil(latMax).toInt()) {
            val y = v.y(lat.toDouble())
            s.line(0f, y, v.width, y, pal.grid, w)
            val name = if (lat == 0) "0°" else "${Math.abs(lat)}°${if (lat > 0) "N" else "S"}"
            s.text(name, 3f * d, y - 3f * d, size, pal.gridLabel, ALIGN_LEFT, false)
            lat += step
        }
        var lon = Math.floorDiv(floor(lonMin).toInt(), step) * step
        var labelEnd = 30f * d      // lon numbers start right of the lat numbers and never run into each other
        while (lon <= ceil(lonMax).toInt()) {
            val x = v.x(lon.toDouble())
            s.line(x, 0f, x, v.height, pal.grid, w)
            val shown = MapTransform.normLon(lon.toDouble()).roundToInt()
            val name = when (shown) {
                0 -> "0°"
                -180, 180 -> "180°"
                else -> "${Math.abs(shown)}°${if (shown > 0) "E" else "W"}"
            }
            if (x + 3f * d >= labelEnd) {
                s.text(name, x + 3f * d, v.topInset + 12f * d, size, pal.gridLabel, ALIGN_LEFT, false)
                labelEnd = x + 3f * d + s.textWidth(name, size, false) + 8f * d
            }
            lon += step
        }
    }

    // ---------- the colour of lows, areas with no weather ----------

    private inline fun drawTint(s: ChartSurface, v: ChartView, f: WeatherField, tint: List<TintArea>, copies: IntRange, colorOf: (Int) -> Int) {
        val xs = FloatArray(8)
        // Nothing is drawn further out than one grid square past the box: a bar of whole squares can be
        // very long, and its ends are simply pulled in (it is a plain rectangle, so nothing changes in the box).
        val cell = (v.scale * f.stepDeg).toFloat() + 2f
        val minXAllowed = -cell; val maxXAllowed = v.width + cell
        for ((i, area) in tint.withIndex()) {
            if (area.pieces == 0) continue
            s.pathStart()
            for (k in copies) {
                val shift = k * 360.0
                for (piece in 0 until area.pieces) {
                    val from = area.start(piece); val to = area.end(piece)
                    val y0 = v.y(f.latOf(area.coords[from].toDouble()))
                    if (y0 < -cell || y0 > v.height + cell) continue
                    var n = 0
                    var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
                    var j = from
                    while (j < to) {
                        val x = v.x(f.lonOf(area.coords[j + 1].toDouble()) + shift)
                        xs[n++] = x
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        j += 2
                    }
                    if (maxX < 0f || minX > v.width) continue
                    n = 0
                    j = from
                    while (j < to) {
                        val x = xs[n].coerceIn(minXAllowed, maxXAllowed)
                        val y = v.y(f.latOf(area.coords[j].toDouble()))
                        if (n == 0) s.pathMove(x, y) else s.pathLine(x, y)
                        n++
                        j += 2
                    }
                    s.pathClose()
                }
            }
            // Not smoothed at the edges: the pieces sit side by side, and smoothing would show the joins.
            s.pathFill(colorOf(i), antiAlias = false)
        }
    }

    private fun drawNoWeatherHatch(s: ChartSurface, v: ChartView, model: ChartModel, pal: ChartPalette, copies: IntRange) {
        val gap = 11f * v.density
        s.pathStart()
        fun hatch(latMin: Double, latMax: Double, lonMin: Double, lonMax: Double) {
            val l = v.x(lonMin).coerceAtLeast(0f); val r = v.x(lonMax).coerceAtMost(v.width)
            val t = v.y(latMax).coerceAtLeast(0f); val b = v.y(latMin).coerceAtMost(v.height)
            if (r <= l || b <= t) return
            // lines y = x + k, the same set of lines for every area, so neighbours join up
            var k = ceil((t - r) / gap) * gap
            while (k < b - l) {
                val x1 = maxOf(l, t - k); val x2 = minOf(r, b - k)
                if (x2 > x1) { s.pathMove(x1, x1 + k); s.pathLine(x2, x2 + k) }
                k += gap
            }
        }
        for (k in copies) {
            val shift = k * 360.0
            for (tile in model.missingTiles) {
                hatch(tile.latMin.toDouble(), (tile.latMin + Tiles.TILE_LAT_SIZE).toDouble(), tile.lonMin + shift, tile.lonMin + Tiles.TILE_LON_SIZE + shift)
            }
        }
        // south of 60 S there is never weather data (north of 60 N an area not on the phone is hatched above)
        if (WeatherField.LAT_MAX < 90) hatch(WeatherField.LAT_MAX.toDouble(), 90.0, v.lonLeft, v.lonRight)
        hatch(-90.0, WeatherField.LAT_MIN.toDouble(), v.lonLeft, v.lonRight)
        s.pathStroke(pal.hatch, 1f * v.density)
    }

    // ---------- isobars, gales, wind ----------

    /** Copies of the world in which a line between two longitudes is in the box. */
    private fun copiesFor(v: ChartView, lonMin: Double, lonMax: Double): IntRange =
        ceil((v.lonLeft - lonMax) / 360.0).toInt()..floor((v.lonRight - lonMin) / 360.0).toInt()

    /**
     * Adds one contour line to the path, only the parts in (or near) the box. [onPoint] is told each
     * drawn point and the one before it.
     */
    private inline fun addLine(s: ChartSurface, v: ChartView, f: WeatherField, line: ContourLine, shift: Double, skip: Int,
                               onPoint: (x: Float, y: Float, px: Float, py: Float) -> Unit) {
        val m = 24f * v.density
        val n = line.size
        // a closed line is drawn through to its first point again
        val last = if (line.closed) n else n - 1
        var px = 0f; var py = 0f; var pOut = 0
        var have = false; var down = false
        var i = 0
        while (i <= last) {
            val at = i % n
            val x = v.x(f.lonOf(line.cols[at].toDouble()) + shift)
            val y = v.y(f.latOf(line.rows[at].toDouble()))
            val out = ScreenClip.outcode(x, y, -m, -m, v.width + m, v.height + m)
            if (have) {
                if (pOut and out == 0) {
                    if (!down) { s.pathMove(px, py); down = true }
                    s.pathLine(x, y)
                    onPoint(x, y, px, py)
                } else {
                    down = false
                }
            }
            px = x; py = y; pOut = out; have = true
            // keep the last point so the line ends where it should
            i = if (i + skip > last && i != last) last else i + skip
        }
    }

    private fun drawIsobars(s: ChartSurface, v: ChartView, model: ChartModel, pal: ChartPalette, spots: MutableList<FloatArray>) {
        val d = v.density
        val f = model.field
        val spacing = 170f * d
        val top = v.topInset + 14f * d; val bottom = v.height - v.bottomInset - 10f * d
        // far zoomed out, every second point is enough
        val skip = if (v.scale / d < 4.0) 2 else 1
        for (bold in booleanArrayOf(false, true)) {
            s.pathStart()
            for (line in model.isobars) {
                if ((line.level.roundToInt() % 20 == 0) != bold) continue
                val latLo = f.latOf(line.rowMin.toDouble()); val latHi = f.latOf(line.rowMax.toDouble())
                if (latHi < v.latBottom || latLo > v.latTop) continue
                for (k in copiesFor(v, f.lonOf(line.colMin.toDouble()), f.lonOf(line.colMax.toDouble()))) {
                    var travelled = spacing * 0.6f
                    addLine(s, v, f, line, k * 360.0, skip) { x, y, px, py ->
                        if (x > 24f * d && x < v.width - 24f * d && y > top && y < bottom) {
                            travelled += hypot(x - px, y - py)
                            if (travelled >= spacing) {
                                spots.add(floatArrayOf(x, y, line.level.toFloat()))
                                travelled = 0f
                            }
                        }
                    }
                }
            }
            s.pathStroke(pal.isobar, (if (bold) 2.3f else 1.3f) * d)
        }
    }

    private fun drawGaleLines(s: ChartSurface, v: ChartView, model: ChartModel, pal: ChartPalette) {
        val d = v.density
        val f = model.field
        for (storm in booleanArrayOf(false, true)) {
            s.pathStart()
            for (line in model.galeLines) {
                if ((line.level >= ChartModel.STORM_KNOTS) != storm) continue
                for (k in copiesFor(v, f.lonOf(line.colMin.toDouble()), f.lonOf(line.colMax.toDouble()))) {
                    addLine(s, v, f, line, k * 360.0, 1) { _, _, _, _ -> }
                }
            }
            if (storm) s.pathStroke(pal.gale, 2f * d) else s.pathStroke(pal.gale, 1.6f * d, floatArrayOf(6f * d, 4f * d))
        }
    }

    private fun drawWind(s: ChartSurface, v: ChartView, model: ChartModel, pal: ChartPalette) {
        val d = v.density
        val f = model.field
        val stride = barbStrideCells(v.scale, f.stepDeg, 40.0 * d)
        val rowLo = (ceil(f.rowOf(v.latBottom) / stride).toInt() * stride).coerceAtLeast(0)
        val rowHi = floor(f.rowOf(v.latTop)).toInt().coerceAtMost(f.nLat - 1)
        val colLo = ceil(f.colOf(v.lonLeft) / stride).toInt() * stride
        val colHi = floor(f.colOf(v.lonRight)).toInt()
        // zoomed far out only the wind that matters is drawn (force 5 and more)
        val lightWind = stride * f.stepDeg <= 4
        var row = rowLo
        while (row <= rowHi) {
            var col = colLo
            while (col <= colHi) {
                if (f.has(row, col) && model.mask?.isLand(row, col) != true) {
                    val barb = WindBarb.fromComponents(f.u(row, col).toDouble(), f.v(row, col).toDouble())
                    val force = Beaufort.forceForKnots(barb.trueSpeedKnots)
                    if (!barb.isCalm && (lightWind || Beaufort.isSignificant(force))) {
                        val color = when {
                            barb.trueSpeedKnots >= ChartModel.GALE_KNOTS -> pal.gale
                            Beaufort.isSignificant(force) -> pal.wind
                            else -> pal.windLight
                        }
                        val lat = f.latOf(row.toDouble())
                        drawBarb(s, v.x(f.lonOf(col.toDouble())), v.y(lat), barb, color, d, southern = lat < 0,
                            heavy = Beaufort.isSignificant(force))
                    }
                }
                col += stride
            }
            row += stride
        }
    }

    /**
     * Standard wind barb: the shaft points to where the wind comes FROM; pennant 50 kt, long feather
     * 10 kt, short feather 5 kt. Feathers are on the low-pressure side: left of the shaft in the north,
     * right in the south.
     */
    fun drawBarb(s: ChartSurface, cx: Float, cy: Float, barb: WindBarbSymbol, color: Int, d: Float, southern: Boolean, heavy: Boolean = true) {
        val shaft = 19f * d
        val w = (if (heavy) 1.5f else 1.1f) * d
        val rad = Math.toRadians(barb.fromDirectionDeg)
        val dx = sin(rad).toFloat(); val dy = -cos(rad).toFloat()
        val tipX = cx + dx * shaft; val tipY = cy + dy * shaft
        s.circle(cx, cy, 1.4f * d, color, fill = true)
        s.line(cx, cy, tipX, tipY, color, w)
        // Looking from the station along the shaft, feathers go clockwise side in the north.
        val side = if (southern) -1f else 1f
        val px = -dy * side; val py = dx * side
        val feather = 7.5f * d
        val step = 3.4f * d
        var offset = 0f
        repeat(barb.pennants) {
            val bx = tipX - dx * offset; val by = tipY - dy * offset
            s.pathStart()
            s.pathMove(bx, by)
            s.pathLine(bx + px * feather - dx * step * 0.5f, by + py * feather - dy * step * 0.5f)
            s.pathLine(bx - dx * step, by - dy * step)
            s.pathClose()
            s.pathFill(color)
            offset += step + 1f * d
        }
        repeat(barb.fullBarbs) {
            val bx = tipX - dx * offset; val by = tipY - dy * offset
            s.line(bx, by, bx + px * feather + dx * 2f * d, by + py * feather + dy * 2f * d, color, w)
            offset += step
        }
        repeat(barb.halfBarbs) {
            if (offset == 0f) offset = step   // a lone short feather sits a little in from the end
            val bx = tipX - dx * offset; val by = tipY - dy * offset
            s.line(bx, by, bx + px * feather * 0.55f + dx * 1.1f * d, by + py * feather * 0.55f + dy * 1.1f * d, color, w)
            offset += step
        }
    }

    private fun drawGaleLabels(s: ChartSurface, v: ChartView, model: ChartModel, pal: ChartPalette, units: ChartUnits, copies: IntRange,
                               placer: LabelPlacer, labels: MutableList<() -> Unit>) {
        val d = v.density
        val size = 10.5f * d
        for (max in model.windMaxima.sortedByDescending { it.knots }) {
            val word = windWarning(max.knots) ?: continue
            val text = "$word ${units.wind.format(max.knots)}"
            val w = s.textWidth(text, size) + 6f * d
            val h = size + 5f * d
            for (k in copies) {
                val x = v.x(max.lon + k * 360.0); val y = v.y(max.lat)
                if (!visible(v, x, y)) continue
                val at = placer.tryAround(x, y, w, h, arrayOf(floatArrayOf(0f, -h), floatArrayOf(0f, h), floatArrayOf(0f, -2.2f * h), floatArrayOf(0f, 2.2f * h)))
                if (at < 0) continue
                val oy = floatArrayOf(-h, h, -2.2f * h, 2.2f * h)[at]
                labels.add { s.text(text, x, y + oy + size * 0.36f, size, pal.gale, ALIGN_CENTRE, true, pal.sea) }
            }
        }
    }

    // ---------- route ----------

    private fun drawRouteLine(s: ChartSurface, v: ChartView, c: ChartContent, copies: IntRange) {
        if (c.route.size < 2) return
        val d = v.density
        // The line takes the short way round: from 170 E to 170 W it crosses 180 unbroken.
        val lons = DoubleArray(c.route.size)
        lons[0] = c.route[0].lon
        for (i in 1 until c.route.size) lons[i] = lons[i - 1] + MapTransform.normLon(c.route[i].lon - c.route[i - 1].lon)
        for (pass in 0..1) {
            s.pathStart()
            for (k in copiesFor(v, lons.min(), lons.max())) {
                for (i in c.route.indices) {
                    val x = v.x(lons[i] + k * 360.0); val y = v.y(c.route[i].lat)
                    if (i == 0) s.pathMove(x, y) else s.pathLine(x, y)
                }
            }
            // a light edge under the line keeps it readable over isobars
            if (pass == 0) s.pathStroke(c.palette.sea, 5f * d) else s.pathStroke(c.palette.route, 2.4f * d)
        }
    }

    /**
     * The route from a file: its lines, a dot at each waypoint, a ring at each waypoint that is not on a line.
     * Under the waypoints typed in the app, which stay on top. Legs take the short way round, across 180 unbroken.
     */
    private fun drawFileRoute(s: ChartSurface, v: ChartView, route: RouteFile, pal: ChartPalette) {
        val d = v.density
        val dots = ArrayList<FloatArray>()
        for (line in route.lines) {
            if (line.isEmpty()) continue
            val lons = DoubleArray(line.size)
            lons[0] = line[0].lon
            for (i in 1 until line.size) lons[i] = lons[i - 1] + MapTransform.normLon(line[i].lon - line[i - 1].lon)
            val copies = copiesFor(v, lons.min(), lons.max())
            for (pass in 0..1) {
                s.pathStart()
                for (k in copies) {
                    for (i in line.indices) {
                        val x = v.x(lons[i] + k * 360.0); val y = v.y(line[i].lat)
                        if (i == 0) s.pathMove(x, y) else s.pathLine(x, y)
                        if (pass == 0 && visible(v, x, y)) dots.add(floatArrayOf(x, y))
                    }
                }
                if (pass == 0) s.pathStroke(pal.sea, 5f * d) else s.pathStroke(pal.fileRoute, 2.2f * d)
            }
        }
        for (dot in dots) {
            s.circle(dot[0], dot[1], 3.4f * d, pal.sea, fill = true)
            s.circle(dot[0], dot[1], 2.4f * d, pal.fileRoute, fill = true)
        }
        for (p: RoutePoint in route.marks) {
            for (k in copiesFor(v, p.lon, p.lon)) {
                val x = v.x(p.lon + k * 360.0); val y = v.y(p.lat)
                if (!visible(v, x, y)) continue
                s.circle(x, y, 4.2f * d, pal.sea, fill = true)
                s.circle(x, y, 3.4f * d, pal.fileRoute, fill = false, width = 1.6f * d)
            }
        }
    }

    private fun drawWaypoints(s: ChartSurface, v: ChartView, c: ChartContent, copies: IntRange, placer: LabelPlacer, labels: MutableList<() -> Unit>) {
        val d = v.density
        val size = 11f * d
        val r = 4f * d
        for (k in copies) {
            for ((i, p) in c.route.withIndex()) {
                val x = v.x(MapTransform.normLon(p.lon) + k * 360.0); val y = v.y(p.lat)
                if (!visible(v, x, y)) continue
                s.circle(x, y, r + 1.2f * d, c.palette.sea, fill = true)
                s.circle(x, y, r, c.palette.route, fill = true)
                val text = (i + 1).toString()
                val w = s.textWidth(text, size) + 4f * d
                val h = size + 2f * d
                val off = r + h / 2f + 2f * d
                val offX = r + w / 2f + 2f * d
                val offsets = arrayOf(floatArrayOf(0f, -off), floatArrayOf(offX, 0f), floatArrayOf(0f, off), floatArrayOf(-offX, 0f))
                val at = placer.tryAround(x, y, w, h, offsets)
                if (at < 0) continue
                val lx = x + offsets[at][0]; val ly = y + offsets[at][1] + size * 0.36f
                labels.add { s.text(text, lx, ly, size, c.palette.route, ALIGN_CENTRE, true, c.palette.sea) }
            }
        }
    }

    // ---------- highs, lows, tropical cyclones ----------

    private fun visible(v: ChartView, x: Float, y: Float): Boolean =
        x >= 0f && x <= v.width && y >= v.topInset && y <= v.height - v.bottomInset

    private fun drawSystems(s: ChartSurface, v: ChartView, c: ChartContent, model: ChartModel, time: Long, copies: IntRange,
                            placer: LabelPlacer, labels: MutableList<() -> Unit>) {
        val d = v.density
        val pal = c.palette
        // Lows first, deepest first, then highs, strongest first: when two would overlap the more important one stays.
        val ordered = model.systems.filter { it.type == CenterType.LOW }.sortedBy { it.hpa } +
            model.systems.filter { it.type == CenterType.HIGH }.sortedByDescending { it.hpa }
        for (sys in ordered) {
            val isLow = sys.type == CenterType.LOW
            if (isLow && StormTracks.isCyclone(c.stormPaths, time, sys.lat, sys.lon)) continue
            val track = if (isLow && !sys.beyondEdge) LowTracks.nearest(c.lowTracks, time, sys.lat, sys.lon, 1.0) else null
            val from = track?.indexAt(time) ?: -1
            val next = if (track != null && from >= 0 && from + 1 < track.points.size) track.points[from + 1] else null
            val letter = if (isLow) "L" else "H"
            val farOut = v.scale / d < FAR_OUT_DP_PER_DEGREE
            val letterSize = (if (sys.beyondEdge || farOut) 19f else 26f) * d
            val valueSize = 11.5f * d
            val smallSize = 9.5f * d
            val value = c.units.pressure.number(sys.hpa)
            val third = when {
                sys.beyondEdge -> if (sys.lat > 0) "centre N of 60 N" else "centre S of 60 S"
                farOut -> null      // zoomed far out there is no room for course and speed
                next != null -> {
                    val hours = (next.timeSeconds - time) / 3600.0
                    val knots = if (hours > 0) LowTracks.distanceNm(sys.lat, sys.lon, next.lat, next.lon) / hours else 0.0
                    if (knots >= 3.0) "${compassPoint(LowTracks.bearingDeg(sys.lat, sys.lon, next.lat, next.lon))} ${knots.roundToInt()} kt" else null
                }
                else -> null
            }
            val w = maxOf(s.textWidth(letter, letterSize), s.textWidth(value, valueSize), third?.let { s.textWidth(it, smallSize) } ?: 0f) + 6f * d
            val letterH = letterSize * 0.78f
            val h = letterH + valueSize + 5f * d + (if (third != null) smallSize + 3f * d else 0f)
            val color = if (isLow) pal.low else pal.high
            for (k in copies) {
                val x = v.x(sys.lon + k * 360.0); val y = v.y(sys.lat)
                if (!visible(v, x, y)) continue
                // The block sits just above the centre mark; if that place is taken it tries below and beside.
                val gap = 5f * d
                val offsets = arrayOf(
                    floatArrayOf(0f, -(h / 2f + gap)), floatArrayOf(0f, h / 2f + gap),
                    floatArrayOf(w / 2f + gap, 0f), floatArrayOf(-(w / 2f + gap), 0f),
                )
                // asked for with a margin, so marks stay a little apart; the margin itself is not kept
                val pad = 8f * d
                var at = -1
                for ((i, o) in offsets.withIndex()) {
                    val cx = x + o[0]; val cy = y + o[1]
                    if (!placer.isFree(cx - w / 2f - pad, cy - h / 2f - pad, cx + w / 2f + pad, cy + h / 2f + pad)) continue
                    placer.reserve(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
                    at = i
                    break
                }
                if (at < 0) continue
                val bx = x + offsets[at][0]; val top = y + offsets[at][1] - h / 2f
                if (isLow && track != null && from >= 0) drawLowTrack(s, v, pal, track, from, time, k, placer, labels, !farOut)
                labels.add {
                    val m = 3.5f * d
                    s.line(x - m, y - m, x + m, y + m, color, 1.8f * d)
                    s.line(x - m, y + m, x + m, y - m, color, 1.8f * d)
                    if (sys.beyondEdge) {
                        val out = if (sys.lat > 0) -1f else 1f
                        s.pathStart()
                        s.pathMove(x, y + out * 9f * d); s.pathLine(x - 4f * d, y + out * 2f * d); s.pathLine(x + 4f * d, y + out * 2f * d)
                        s.pathClose(); s.pathFill(color)
                    }
                    var base = top + letterH
                    s.text(letter, bx, base, letterSize, color, ALIGN_CENTRE, true, pal.sea)
                    base += valueSize + 3f * d
                    s.text(value, bx, base, valueSize, color, ALIGN_CENTRE, true, pal.sea)
                    if (third != null) {
                        base += smallSize + 3f * d
                        s.text(third, bx, base, smallSize, color, ALIGN_CENTRE, true, pal.sea)
                    }
                }
            }
        }
    }

    /** Where a low goes over the next forecast times: dashed line, a dot at each time, arrow head at the end. */
    private fun drawLowTrack(s: ChartSurface, v: ChartView, pal: ChartPalette, track: LowTrack, from: Int, time: Long, copy: Int,
                             placer: LabelPlacer, labels: MutableList<() -> Unit>, withHours: Boolean) {
        val d = v.density
        var to = from
        while (to + 1 < track.points.size && to - from < LOW_TRACK_STEPS && track.points[to + 1].timeSeconds - time <= LOW_TRACK_HOURS * 3600L) to++
        if (to == from) return
        val xs = FloatArray(to - from + 1); val ys = FloatArray(to - from + 1)
        var lon = track.points[from].lon + copy * 360.0
        for (i in from..to) {
            if (i > from) lon += LowTracks.lonDiff(track.points[i - 1].lon, track.points[i].lon)
            xs[i - from] = v.x(lon); ys[i - from] = v.y(track.points[i].lat)
        }
        // a low that hardly moves gets no arrow: it would be a blot on its own centre
        if (hypot(xs[xs.size - 1] - xs[0], ys[ys.size - 1] - ys[0]) < 18f * d) return
        s.pathStart()
        for (i in xs.indices) if (i == 0) s.pathMove(xs[i], ys[i]) else s.pathLine(xs[i], ys[i])
        s.pathStroke(pal.sea, 4.4f * d)
        s.pathStroke(pal.low, 1.8f * d, floatArrayOf(5f * d, 3.5f * d))
        for (i in 1 until xs.size - 1) s.circle(xs[i], ys[i], 2.4f * d, pal.low, fill = true)
        val n = xs.size - 1
        arrowHead(s, xs[n - 1], ys[n - 1], xs[n], ys[n], 7f * d, pal.low)
        if (!withHours) return
        val hours = ((track.points[to].timeSeconds - time) / 3600.0).roundToInt()
        val text = "+$hours h"
        val size = 9.5f * d
        val w = s.textWidth(text, size) + 4f * d
        val h = size + 3f * d
        val offsets = arrayOf(floatArrayOf(0f, -h), floatArrayOf(w / 2f + 5f * d, 0f), floatArrayOf(0f, h), floatArrayOf(-(w / 2f + 5f * d), 0f))
        val at = placer.tryAround(xs[n], ys[n], w, h, offsets)
        if (at >= 0) {
            val lx = xs[n] + offsets[at][0]; val ly = ys[n] + offsets[at][1] + size * 0.36f
            labels.add { s.text(text, lx, ly, size, pal.low, ALIGN_CENTRE, true, pal.sea) }
        }
    }

    private fun arrowHead(s: ChartSurface, fromX: Float, fromY: Float, tipX: Float, tipY: Float, size: Float, color: Int) {
        val len = hypot(tipX - fromX, tipY - fromY)
        if (len < 0.5f) return
        val ux = (tipX - fromX) / len; val uy = (tipY - fromY) / len
        s.pathStart()
        s.pathMove(tipX + ux * size * 0.5f, tipY + uy * size * 0.5f)
        s.pathLine(tipX - ux * size * 0.6f - uy * size * 0.6f, tipY - uy * size * 0.6f + ux * size * 0.6f)
        s.pathLine(tipX - ux * size * 0.6f + uy * size * 0.6f, tipY - uy * size * 0.6f - ux * size * 0.6f)
        s.pathClose()
        s.pathFill(color)
    }

    private val dayHour = SimpleDateFormat("dd/HH'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    /** Tropical cyclones: the whole track in red, a dot at each known time, the symbol at the shown time. */
    private fun drawStorms(s: ChartSurface, v: ChartView, c: ChartContent, time: Long, copies: IntRange,
                           placer: LabelPlacer, labels: MutableList<() -> Unit>) {
        val d = v.density
        val pal = c.palette
        val pendingFixLabels = ArrayList<PendingLabel>()
        for (path in c.stormPaths) {
            val now = if (time == Long.MIN_VALUE) Pair(path.storm.lat, path.storm.lon) else path.positionAt(time)
            for (k in copies) {
                val shift = k * 360.0
                if (path.fixes.size >= 2) {
                    val xs = FloatArray(path.fixes.size); val ys = FloatArray(path.fixes.size)
                    var lon = path.fixes[0].lon + shift
                    for (i in path.fixes.indices) {
                        if (i > 0) lon += LowTracks.lonDiff(path.fixes[i - 1].lon, path.fixes[i].lon)
                        xs[i] = v.x(lon); ys[i] = v.y(path.fixes[i].lat)
                    }
                    s.pathStart()
                    for (i in xs.indices) if (i == 0) s.pathMove(xs[i], ys[i]) else s.pathLine(xs[i], ys[i])
                    s.pathStroke(pal.sea, 5.5f * d)
                    s.pathStroke(pal.cyclone, 2.6f * d)
                    val n = xs.size - 1
                    arrowHead(s, xs[n - 1], ys[n - 1], xs[n], ys[n], 9f * d, pal.cyclone)
                    val size = 9.5f * d
                    for (i in xs.indices) {
                        s.circle(xs[i], ys[i], 3f * d, pal.cyclone, fill = true)
                        s.circle(xs[i], ys[i], 1.3f * d, pal.sea, fill = true)
                        // the day and hour beside the position at 00 UTC of each day
                        val t = path.fixes[i].timeSeconds
                        if (t % 86400L != 0L || !visible(v, xs[i], ys[i])) continue
                        val text = synchronized(dayHour) { dayHour.format(Date(t * 1000)) }
                        val w = s.textWidth(text, size) + 4f * d
                        val h = size + 3f * d
                        val offsets = arrayOf(floatArrayOf(w / 2f + 6f * d, 0f), floatArrayOf(-(w / 2f + 6f * d), 0f), floatArrayOf(0f, -h), floatArrayOf(0f, h))
                        val x = xs[i]; val y = ys[i]
                        // asked for after the symbol and the name, below
                        pendingFixLabels.add(PendingLabel(x, y, w, h, offsets, text, size))
                    }
                }
                if (now != null) {
                    val x = v.x(now.second + shift); val y = v.y(now.first)
                    if (visible(v, x, y)) {
                        val r = 7f * d
                        placer.reserve(x - r * 1.9f, y - r * 1.9f, x + r * 1.9f, y + r * 1.9f)
                        val name = path.storm.name.uppercase(Locale.US)
                        val size = 11.5f * d
                        val w = s.textWidth(name, size) + 6f * d
                        val h = size + 4f * d
                        val offsets = arrayOf(floatArrayOf(0f, r * 1.9f + h / 2f + 2f * d), floatArrayOf(0f, -(r * 1.9f + h / 2f + 2f * d)),
                            floatArrayOf(r * 1.9f + w / 2f + 2f * d, 0f), floatArrayOf(-(r * 1.9f + w / 2f + 2f * d), 0f))
                        val at = placer.tryAround(x, y, w, h, offsets)
                        labels.add {
                            cycloneSymbol(s, x, y, r, pal.cyclone, pal.sea, d, southern = now.first < 0)
                            if (at >= 0) s.text(name, x + offsets[at][0], y + offsets[at][1] + size * 0.36f, size, pal.cyclone, ALIGN_CENTRE, true, pal.sea)
                        }
                    }
                }
            }
        }
        for (p in pendingFixLabels) {
            val at = placer.tryAround(p.x, p.y, p.w, p.h, p.offsets)
            if (at < 0) continue
            labels.add { s.text(p.text, p.x + p.offsets[at][0], p.y + p.offsets[at][1] + p.size * 0.36f, p.size, pal.cyclone, ALIGN_CENTRE, true, pal.sea) }
        }
    }

    private class PendingLabel(val x: Float, val y: Float, val w: Float, val h: Float, val offsets: Array<FloatArray>, val text: String, val size: Float)

    /** Tropical cyclone symbol: a filled ring with two curved arms (turned the other way in the south). */
    fun cycloneSymbol(s: ChartSurface, x: Float, y: Float, r: Float, color: Int, paper: Int, d: Float, southern: Boolean) {
        val mirror = if (southern) -1f else 1f
        for (pass in 0..1) {
            for (arm in 0..1) {
                s.pathStart()
                val start = if (arm == 0) -90.0 else 90.0
                for (i in 0..8) {
                    val a = Math.toRadians(start + i * 11.0)
                    val rr = r * (1f + i * 0.11f)
                    val px = x + mirror * (cos(a) * rr).toFloat(); val py = y + (sin(a) * rr).toFloat()
                    if (i == 0) s.pathMove(px, py) else s.pathLine(px, py)
                }
                if (pass == 0) s.pathStroke(paper, 5f * d) else s.pathStroke(color, 2.4f * d)
            }
            if (pass == 0) s.circle(x, y, r + 1.4f * d, paper, fill = true)
        }
        s.circle(x, y, r, color, fill = true)
        s.circle(x, y, r * 0.42f, paper, fill = true)
    }

    // ---------- header, legend, crosshair, messages ----------

    /** The legend lines, in the units chosen. The barb line stays in knots: a feather is 10 kt by definition. */
    fun legendRows(units: ChartUnits = ChartUnits.DEFAULT): List<String> = listOf(
        "Low: under " + LowTint.LEVELS.joinToString(", ") { units.pressure.number(it) } + " " + units.pressure.short,
        "Wind: " + units.wind.list(ChartModel.WIND_TINT_KNOTS.toList()) + " and more",
        "Low goes this way",
        "Tropical cyclone and track",
        "Gale line, " + units.wind.format(ChartModel.GALE_KNOTS),
        "Wind from. Long feather 10 kt",
    )

    /** The small Legend button: bottom left of the chart. Big enough for a finger. */
    fun legendButtonBox(s: ChartSurface, v: ChartView): FloatArray {
        val d = v.density
        val w = s.textWidth(LEGEND_BUTTON, LEGEND_BUTTON_SIZE * d) + 28f * d
        val h = 40f * d
        val left = 6f * d
        val bottom = v.height - v.bottomInset - 6f * d
        return floatArrayOf(left, bottom - h, left + w, bottom)
    }

    /** Width of one column of the legend, and how many columns: two when the chart is wide and low (phone sideways). */
    private fun legendColumns(s: ChartSurface, v: ChartView, units: ChartUnits): Pair<Float, Int> {
        val d = v.density
        val colW = LEGEND_SAMPLE * d + 18f * d + legendRows(units).maxOf { s.textWidth(it, LEGEND_TEXT_SIZE * d, false) } + 10f * d
        val two = v.width > v.height * 1.5f && colW * 2 + 12f * d <= v.width
        return Pair(colW, if (two) 2 else 1)
    }

    /** The legend box when open: just above the button. Sideways it is two columns, so it stays low. */
    fun legendBox(s: ChartSurface, v: ChartView, units: ChartUnits = ChartUnits.DEFAULT): FloatArray {
        val d = v.density
        val (colW, cols) = legendColumns(s, v, units)
        val rowsPerCol = (legendRows(units).size + cols - 1) / cols
        val w = colW * cols
        val h = LEGEND_ROW * d * rowsPerCol + 8f * d
        val left = 6f * d
        val bottom = legendButtonBox(s, v)[1] - 4f * d
        return floatArrayOf(left, bottom - h, left + w, bottom)
    }

    /**
     * True when a tap at ([x], [y]) is for the legend: on the button (opens or closes it) or, when the
     * legend is open, on its box (closes it). Anything else is a tap on the chart.
     */
    fun isLegendTap(s: ChartSurface, v: ChartView, open: Boolean, x: Float, y: Float, units: ChartUnits = ChartUnits.DEFAULT): Boolean {
        fun inside(b: FloatArray) = x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3]
        return inside(legendButtonBox(s, v)) || (open && inside(legendBox(s, v, units)))
    }

    private fun drawLegend(s: ChartSurface, v: ChartView, pal: ChartPalette, box: FloatArray, units: ChartUnits) {
        val d = v.density
        val size = LEGEND_TEXT_SIZE * d
        val rowH = LEGEND_ROW * d
        s.rect(box[0], box[1], box[2], box[3], pal.box, fill = true)
        s.rect(box[0], box[1], box[2], box[3], pal.coast, fill = false, width = 1f * d)
        val (colW, cols) = legendColumns(s, v, units)
        val rowsPerCol = (legendRows(units).size + cols - 1) / cols
        val sw = LEGEND_SAMPLE * d        // width of the sample
        legendRows(units).forEachIndexed { i, text ->
            val sx = box[0] + colW * (i / rowsPerCol) + 8f * d      // where the sample starts
            val tx = sx + sw + 10f * d
            val cy = box[1] + 4f * d + rowH * (i % rowsPerCol) + rowH / 2f
            when (i) {
                0 -> for (j in pal.tint.indices) {
                    val l = sx + j * sw / pal.tint.size
                    s.rect(l, cy - 6f * d, l + sw / pal.tint.size, cy + 6f * d, pal.tint[j], fill = true)
                }
                1 -> {
                    // the same see-through colour once for 28 kt, twice for 34 kt and so on, as on the chart
                    val n = ChartModel.WIND_TINT_KNOTS.size
                    for (j in 0 until n) {
                        val l = sx + j * sw / n
                        repeat(j + 1) { s.rect(l, cy - 6f * d, l + sw / n, cy + 6f * d, pal.windTint, fill = true) }
                    }
                }
                2 -> {
                    s.pathStart(); s.pathMove(sx, cy); s.pathLine(sx + sw - 6f * d, cy)
                    s.pathStroke(pal.low, 1.8f * d, floatArrayOf(5f * d, 3.5f * d))
                    arrowHead(s, sx, cy, sx + sw - 5f * d, cy, 7f * d, pal.low)
                }
                3 -> {
                    s.line(sx, cy, sx + sw, cy, pal.cyclone, 2.6f * d)
                    cycloneSymbol(s, sx + sw * 0.3f, cy, 3.6f * d, pal.cyclone, pal.box, d * 0.6f, southern = false)
                }
                4 -> {
                    s.pathStart(); s.pathMove(sx, cy); s.pathLine(sx + sw, cy)
                    s.pathStroke(pal.gale, 1.6f * d, floatArrayOf(6f * d, 4f * d))
                }
                else -> drawBarb(s, sx + sw * 0.7f, cy + 5f * d, WindBarb.fromComponents(12.6, -2.5), pal.wind, d * 0.85f, southern = false)
            }
            s.text(text, tx, cy + size * 0.36f, size, pal.ink, ALIGN_LEFT, false)
        }
    }

    private fun drawCrosshair(s: ChartSurface, v: ChartView, pal: ChartPalette) {
        val d = v.density
        val cx = v.width / 2f; val cy = v.height / 2f
        val r = 5.5f * d
        s.circle(cx, cy, r, pal.route, fill = false, width = 1.2f * d)
        s.line(cx, cy - r * 1.8f, cx, cy + r * 1.8f, pal.route, 1.2f * d)
        s.line(cx - r * 1.8f, cy, cx + r * 1.8f, cy, pal.route, 1.2f * d)
    }

    /** The words shown under the crosshair when there is nothing to read there, or null. */
    fun messageFor(c: ChartContent, centreLat: Double, centreLon: Double): List<String>? {
        // a download is running (or the weather is being read, or it could not come): say that, not "press Download"
        val progress = c.progress?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
        val model = c.model ?: return when {
            progress != null -> progress
            c.anyWeather -> listOf("No weather for this time.")
            else -> listOf("No weather on the phone.", "Press Download weather.")
        }
        if (centreLat > WeatherField.LAT_MAX) return listOf("No weather north of ${WeatherField.LAT_MAX} N.")
        if (centreLat < WeatherField.LAT_MIN) return listOf("No weather south of 60 S.")
        val f = model.field
        val has = f.has(f.rowOf(centreLat).roundToInt().coerceIn(0, f.nLat - 1), f.colOf(MapTransform.normLon(centreLon)).roundToInt())
        return if (has) null else progress ?: listOf("No weather here.", "Press Download weather.")
    }

    private fun drawMessage(s: ChartSurface, v: ChartView, c: ChartContent) {
        val d = v.density
        val (wx, wy) = v.transform.screenToWorld(v.width / 2.0, v.height / 2.0)
        val lines = messageFor(c, -wy, wx) ?: return
        val size = 14f * d
        val lineH = size + 6f * d
        val w = lines.maxOf { s.textWidth(it, size) } + 24f * d
        val h = lineH * lines.size + 14f * d
        val cx = v.width / 2f
        val top = v.height / 2f + 22f * d
        s.rect(cx - w / 2f, top, cx + w / 2f, top + h, c.palette.box, fill = true)
        s.rect(cx - w / 2f, top, cx + w / 2f, top + h, c.palette.route, fill = false, width = 1.5f * d)
        lines.forEachIndexed { i, line -> s.text(line, cx, top + 7f * d + lineH * (i + 1) - 6f * d, size, c.palette.ink, ALIGN_CENTRE, true) }
    }

    /** Below this zoom (dp per degree) the chart shows a whole ocean or more and keeps to the main marks. */
    private const val FAR_OUT_DP_PER_DEGREE = 7.0
    private const val LEGEND_BUTTON = "LEGEND"
    private const val LEGEND_BUTTON_SIZE = 16f
    private const val LEGEND_TEXT_SIZE = 11.5f
    private const val LEGEND_ROW = 20f
    /** Width of the little picture at the start of each legend row, in dp. */
    private const val LEGEND_SAMPLE = 56f
    private const val LOW_TRACK_STEPS = 4
    private const val LOW_TRACK_HOURS = 48
}
