package com.trozovka.wxlite.map

import kotlin.math.hypot
import java.util.Locale
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.trozovka.wxlite.chart.Beaufort
import com.trozovka.wxlite.chart.CenterType
import com.trozovka.wxlite.chart.Coordinates
import com.trozovka.wxlite.chart.Isobars
import com.trozovka.wxlite.chart.PressureCenter
import com.trozovka.wxlite.chart.PressureCenters
import com.trozovka.wxlite.chart.Storm
import com.trozovka.wxlite.chart.Storms
import com.trozovka.wxlite.chart.TrackedLow
import com.trozovka.wxlite.chart.WindBarb
import com.trozovka.wxlite.chart.WindBarbSymbol
import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.WxlFile
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-screen, pannable, pinch-zoomable map: a 1-degree lat/lon grid,
 * coastlines (bundled Natural Earth data), the passage-plan area outline,
 * a wind field (barbs + Beaufort force, F5 and above only), pressure
 * (isobars + H/L), and cyclone markers -- plus a fixed-center crosshair
 * that always reads out the exact lat/lon under it. Deliberately NOT a
 * tile-streaming basemap (no osmdroid/Mapbox/Maps SDK) -- panning and
 * zooming are a pure local Canvas transform (MapTransform) over data
 * already on disk. Nothing is fetched by panning; only an explicit sync
 * touches the network.
 */
class MapCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var transform = MapTransform(scale = INITIAL_SCALE, translateX = 0.0, translateY = 0.0)
    private var pendingCenter: Pair<Double, Double>? = null

    private var coastline: List<CoastlinePolygon>? = null
    private var tiles: List<WxlFile> = emptyList()
    private var storms: List<Storm> = emptyList()
    private var areaPoints: List<AreaPoint?> = emptyList()
    private var lowPressureTracks: List<TrackedLow> = emptyList()

    /** Fires whenever the viewport (pan/zoom/programmatic recenter)
     * changes, i.e. whenever the crosshair's lat/lon reading would be
     * stale -- the caller re-reads [currentCenterLatLon] and updates its
     * own on-screen label instead of this view drawing that text itself,
     * since the label lives in the bottom bar alongside the date/time. */
    var onViewportChanged: (() -> Unit)? = null

    // Two chart palettes. Day = weather-fax look (black ink on paper white), the default.
    // Night = the same symbols, light on a dark chart, for the bridge at night (set in Settings).
    // Everything is drawn on the phone from the same small file, so neither costs bandwidth.
    var nightMode: Boolean = false
        set(value) { field = value; applyPalette(); invalidate() }

    /** Height of the control panel drawn over the top of the map, so labels go below it. */
    var topInsetPx: Float = 0f
        set(value) { field = value; invalidate() }

    /** Forecast hour of the shown data (+0, +6, ...), for the chart header box. */
    var forecastHour: Int = 0
        set(value) { field = value; invalidate() }

    private val backgroundPaint = Paint().apply { style = Paint.Style.FILL }
    private val gridPaint = Paint().apply { strokeWidth = 1f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val gridLabelPaint = Paint().apply { textSize = 18f; isAntiAlias = true }
    private val coastlinePaint = Paint().apply { strokeWidth = 1.6f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val areaPaint = Paint().apply {
        strokeWidth = 2.5f; style = Paint.Style.STROKE; isAntiAlias = true
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 8f), 0f)
    }
    private val areaVertexPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
    private val areaLabelPaint = Paint().apply { textSize = 24f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val windBarbPaint = Paint().apply { strokeWidth = 3f; style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    private val windFlagPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
    private val isobarPaint = Paint().apply { strokeWidth = 3.2f; style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    private val isobarLabelPaint = Paint().apply { textSize = 28f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val haloPaint = Paint().apply { textSize = 28f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true; style = Paint.Style.STROKE; strokeWidth = 8f }
    private val centerLabelPaint = Paint().apply { textSize = 76f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val centerValuePaint = Paint().apply { textSize = 34f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val centerMarkPaint = Paint().apply { strokeWidth = 4f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val warningBoxPaint = Paint().apply { strokeWidth = 3f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val warningFillPaint = Paint().apply { style = Paint.Style.FILL }
    private val warningTextPaint = Paint().apply { textSize = 30f; isAntiAlias = true; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val headerTextPaint = Paint().apply { textSize = 24f; isAntiAlias = true; isFakeBoldText = true; typeface = android.graphics.Typeface.MONOSPACE }
    private val stormPaint = Paint().apply { strokeWidth = 4f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val stormLabelPaint = Paint().apply { textSize = 30f; isAntiAlias = true; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val crosshairPaint = Paint().apply { strokeWidth = 2f; style = Paint.Style.STROKE; isAntiAlias = true }
    private val lowTrackLinePaint = Paint().apply { strokeWidth = 6f; style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND }
    private val lowTrackHeadPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
    private val lowSpeedPaint = Paint().apply { textSize = 28f; isAntiAlias = true; isFakeBoldText = true; textAlign = Paint.Align.CENTER }

    private fun applyPalette() {
        val paper = if (nightMode) Color.rgb(28, 43, 51) else Color.rgb(250, 249, 244)
        val ink = if (nightMode) Color.rgb(236, 239, 241) else Color.rgb(17, 17, 17)
        val softInk = if (nightMode) Color.rgb(176, 190, 197) else Color.rgb(70, 70, 70)
        val accent = if (nightMode) Color.rgb(244, 81, 30) else Color.rgb(200, 40, 20)
        val route = if (nightMode) Color.rgb(77, 182, 172) else Color.rgb(0, 105, 92)
        backgroundPaint.color = paper
        gridPaint.color = if (nightMode) Color.rgb(55, 71, 79) else Color.rgb(205, 205, 196)
        gridLabelPaint.color = if (nightMode) Color.rgb(120, 144, 156) else Color.rgb(120, 120, 110)
        coastlinePaint.color = softInk
        areaPaint.color = route; areaVertexPaint.color = route; areaLabelPaint.color = route
        windBarbPaint.color = ink; windFlagPaint.color = ink
        isobarPaint.color = ink; isobarLabelPaint.color = ink; haloPaint.color = paper
        centerLabelPaint.color = ink; centerValuePaint.color = ink; centerMarkPaint.color = ink
        warningBoxPaint.color = accent; warningTextPaint.color = accent; warningFillPaint.color = paper
        headerTextPaint.color = ink
        stormPaint.color = accent; stormLabelPaint.color = accent
        crosshairPaint.color = if (nightMode) Color.WHITE else Color.rgb(0, 105, 92)
        lowTrackLinePaint.color = ink; lowTrackHeadPaint.color = ink; lowSpeedPaint.color = ink
    }

    init { applyPalette() }

    // Standard fax-chart wind barb: shaft points to where the wind comes FROM.
    private val windBarbLengthPx = 56f

    // Minimum on-screen spacing between wind barbs/Beaufort labels, in
    // pixels -- the stride actually used is derived from this and the
    // current zoom (see strideFor), so labels stay readable instead of
    // piling up at low zoom or wastefully sparse at high zoom.
    private val minLabelSpacingPx = 130.0

    // Fixed screen-space radius -- deliberately NOT multiplied by
    // transform.scale anywhere, so the crosshair stays the same size
    // regardless of zoom level. Per operator direction: if the user wants
    // a more precise position, they zoom in; the crosshair itself is not
    // the precision control.
    private val crosshairRadiusPx = 14f

    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())
    private val panDetector = GestureDetector(context, PanListener())

    /** Renders wind + pressure for every tile passed in -- callers should
     * pass every cached tile for the selected hour, not just one region,
     * so panning shows data anywhere that's actually been synced (the
     * "camera" here only decides what's visible, it doesn't limit what
     * data exists). */
    fun setTiles(newTiles: List<WxlFile>) {
        tiles = newTiles
        invalidate()
    }

    fun setStorms(allStorms: List<Storm>) {
        storms = allStorms
        invalidate()
    }

    /** Up to 10 waypoints (nulls for skipped rows) outlining the
     * passage-plan area, connected in order. */
    fun setArea(points: List<AreaPoint?>) {
        areaPoints = points
        invalidate()
    }

    /** Red movement arrows for tracked low-pressure centers -- recomputed
     * by the caller whenever the selected forecast hour changes, since a
     * low's direction of movement is only meaningful relative to the next
     * (or previous) cached hour. */
    fun setLowPressureTracks(tracks: List<TrackedLow>) {
        lowPressureTracks = tracks
        invalidate()
    }

    /** The lat/lon currently under the fixed center crosshair -- the
     * inverse of the world/screen projection used for every drawn layer. */
    fun currentCenterLatLon(): Pair<Double, Double> {
        val (worldX, worldY) = transform.screenToWorld(width / 2.0, height / 2.0)
        return Pair(-worldY, MapTransform.normLon(worldX)) // inverse of worldOf: lat = -worldY, lon = worldX
    }

    /** Applies a new view and keeps it on the world: zoom-out limit, poles, repeat east and west. */
    private fun setView(t: MapTransform) {
        transform = t.keptOnWorld(width.toDouble(), height.toDouble())
    }

    /** Which copy of the world is being drawn now: 0 = the plain one, 1 = one turn east, -1 = one turn west.
     * Every layer goes through [screenOf], so setting this draws the whole layer in that copy. */
    private var copyShiftDeg = 0.0

    /** Recenters the map on (lat, lon) without changing the current zoom level. */
    fun centerOn(latDeg: Double, lonDeg: Double) {
        if (width == 0 || height == 0) {
            pendingCenter = Pair(latDeg, lonDeg)
            return
        }
        applyCenter(latDeg, lonDeg)
    }

    private fun applyCenter(latDeg: Double, lonDeg: Double) {
        val (worldX, worldY) = worldOf(latDeg, lonDeg)
        setView(transform.centeredOn(worldX, worldY, width.toDouble(), height.toDouble()))
        invalidate()
        onViewportChanged?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        pendingCenter?.let { (lat, lon) ->
            applyCenter(lat, lon)
            pendingCenter = null
        }
        // Turning the phone changes the box: keep the map filling it.
        setView(transform)
        onViewportChanged?.invoke()
    }

    private fun ensureCoastlineLoaded() {
        if (coastline != null) return
        coastline = try {
            context.assets.open("coastline.bin").use { CoastlineData.parse(it.readBytes()) }
        } catch (e: Exception) {
            Log.w("MapCanvasView", "Failed to load coastline asset", e)
            emptyList()
        }
    }

    /** World space: plain equirectangular degrees, north up (screen Y grows down, so lat is negated). */
    private fun worldOf(latDeg: Double, lonDeg: Double): Pair<Double, Double> = Pair(lonDeg, -latDeg)

    private fun screenOf(latDeg: Double, lonDeg: Double): Pair<Float, Float> {
        val (wx, wy) = worldOf(latDeg, lonDeg)
        val (sx, sy) = transform.worldToScreen(wx + copyShiftDeg, wy)
        return Pair(sx.toFloat(), sy.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        ensureCoastlineLoaded()

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)
        drawGrid(canvas)
        // The world repeats east and west. Each layer is drawn once for every copy of the world
        // that is in the box, so land, weather, cyclones and the route carry on across 180.
        val leftLon = transform.screenToWorld(0.0, 0.0).first
        val rightLon = transform.screenToWorld(width.toDouble(), 0.0).first
        val copies = MapTransform.worldCopies(leftLon, rightLon)
        placedIsobarLabels.clear()
        val layers: List<(Canvas) -> Unit> = listOf(::drawCoastline, ::drawArea, ::drawPressure, ::drawLowPressureTracks, ::drawWind, ::drawStorms)
        for (layer in layers) {
            for (k in copies) {
                copyShiftDeg = k * 360.0
                layer(canvas)
            }
        }
        copyShiftDeg = 0.0
        drawHeader(canvas)
        drawCrosshair(canvas)
    }

    /** 1-degree lat/lon reference grid across whatever's currently visible
     * -- found by inverse-projecting the four screen corners, not by
     * iterating the whole world, so it stays cheap regardless of zoom. */
    private fun drawGrid(canvas: Canvas) {
        // Grid lines spread apart on screen as you zoom in (they're drawn
        // in world space, everything else scales with them) -- a fixed
        // label size was reported as unreadable at high zoom, since it
        // stayed tiny while the available space around it grew. Scaled to
        // roughly match the old fixed 18px default at the initial zoom
        // level, clamped so it neither vanishes when zoomed out nor
        // becomes absurdly large at extreme zoom-in.
        gridLabelPaint.textSize = (transform.scale * 2.25).toFloat().coerceIn(14f, 40f)

        val corners = listOf(
            transform.screenToWorld(0.0, 0.0),
            transform.screenToWorld(width.toDouble(), 0.0),
            transform.screenToWorld(0.0, height.toDouble()),
            transform.screenToWorld(width.toDouble(), height.toDouble()),
        )
        // Longitudes run on past 180 (the world repeats); the labels are brought back to 180 W .. 180 E.
        val visibleLonMin = corners.minOf { it.first }
        val visibleLonMax = corners.maxOf { it.first }
        val visibleLatMin = corners.minOf { -it.second }.coerceAtLeast(-90.0)
        val visibleLatMax = corners.maxOf { -it.second }.coerceAtMost(90.0)

        // Sanity guard: shouldn't happen given MIN_SCALE, but cheap
        // insurance against ever drawing thousands of lines.
        if (visibleLonMax - visibleLonMin > 800 || visibleLatMax - visibleLatMin > 200) return

        // Grid spacing follows the zoom (1, 2, 5 or 10 degrees) so it never turns into a grey mesh.
        val step = when {
            transform.scale >= 60.0 -> 1
            transform.scale >= 25.0 -> 2
            transform.scale >= 10.0 -> 5
            else -> 10
        }
        var lat = Math.floorDiv(Coordinates.floorDegree(visibleLatMin), step) * step
        val latTop = Coordinates.ceilDegree(visibleLatMax)
        while (lat <= latTop) {
            val (x1, y1) = screenOf(lat.toDouble(), visibleLonMin)
            val (x2, y2) = screenOf(lat.toDouble(), visibleLonMax)
            canvas.drawLine(x1, y1, x2, y2, gridPaint)
            canvas.drawText("$lat°", 4f, y1 - 4f, gridLabelPaint)
            lat += step
        }

        var lon = Math.floorDiv(Coordinates.floorDegree(visibleLonMin), step) * step
        val lonRight = Coordinates.ceilDegree(visibleLonMax)
        while (lon <= lonRight) {
            val (x1, y1) = screenOf(visibleLatMin, lon.toDouble())
            val (x2, y2) = screenOf(visibleLatMax, lon.toDouble())
            canvas.drawLine(x1, y1, x2, y2, gridPaint)
            val shown = MapTransform.normLon(lon.toDouble()).toInt().let { if (it == -180) 180 else it }
            canvas.drawText("$shown°", x1 + 4f, topInsetPx + 20f, gridLabelPaint)
            lon += step
        }
    }

    private fun drawArea(canvas: Canvas) {
        val filled = areaPoints.mapIndexedNotNull { i, p -> p?.let { Pair(i + 1, it) } }
        if (filled.isEmpty()) return

        val screenPoints = filled.map { (index, point) -> Pair(index, screenOf(point.lat, point.lon)) }

        if (filled.size >= 2) {
            for (i in filled.indices) {
                val a = filled[i].second
                val b = filled[(i + 1) % filled.size].second
                // The line takes the short way round: from 170 E to 170 W it crosses 180 unbroken,
                // it does not run back across the whole chart.
                val lonB = a.lon + MapTransform.normLon(b.lon - a.lon)
                val (ax, ay) = screenOf(a.lat, a.lon)
                val (bx, by) = screenOf(b.lat, lonB)
                canvas.drawLine(ax, ay, bx, by, areaPaint)
            }
        }

        for ((index, point) in screenPoints) {
            canvas.drawCircle(point.first, point.second, 10f, areaVertexPaint)
            canvas.drawText(index.toString(), point.first, point.second - 18f, areaLabelPaint)
        }
    }

    /** Fixed screen-space crosshair -- always at the exact view center,
     * always the same pixel size regardless of zoom. */
    private fun drawCrosshair(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, crosshairRadiusPx, crosshairPaint)
        canvas.drawLine(cx, cy - crosshairRadiusPx * 1.8f, cx, cy + crosshairRadiusPx * 1.8f, crosshairPaint)
        canvas.drawLine(cx - crosshairRadiusPx * 1.8f, cy, cx + crosshairRadiusPx * 1.8f, cy, crosshairPaint)
    }

    /** Converts a tile-local grid position (row/col, fractional) to a
     * screen point, via the same lat/lon -> world -> screen path used for
     * every other layer. Shared by isobars and pressure centers. */
    private fun tileGridToScreen(file: WxlFile, row: Double, col: Double): Pair<Float, Float> {
        val latSpan = file.latMax - file.latMin
        val lonSpan = file.lonMax - file.lonMin
        val lat = file.latMin + latSpan * row / (file.nLat - 1)
        val lon = file.lonMin + lonSpan * col / (file.nLon - 1)
        return screenOf(lat.toDouble(), lon.toDouble())
    }

    private fun drawPressure(canvas: Canvas) {
        for (file in tiles) drawIsobars(canvas, file)
        // Centers and warnings after every tile's isobars, so no line is drawn over a label.
        for (file in tiles) drawPressureCenters(canvas, file)
    }

    // Label positions shared by all tiles, so two tiles never print the same label on top of each other.
    private val placedIsobarLabels = mutableListOf<Pair<Float, Float>>()

    private fun drawIsobars(canvas: Canvas, file: WxlFile) {
        if (file.nLat < 2 || file.nLon < 2) return
        val segments = Isobars.generate(file.pressureGrid(), intervalHpa = 4.0)
        for (seg in segments) {
            val (x1, y1) = tileGridToScreen(file, seg.p1.row, seg.p1.col)
            val (x2, y2) = tileGridToScreen(file, seg.p2.row, seg.p2.col)
            canvas.drawLine(x1, y1, x2, y2, isobarPaint)
        }
        // Fax-style labels: last two digits (1012 -> "12"), repeated along each isobar but kept
        // at least ~260 px apart on screen, with a paper-coloured halo so the line never hides them.
        val minGap = 260f
        for ((level, segsForLevel) in segments.groupBy { it.levelHpa }) {
            val text = String.format(Locale.US, "%02d", Math.round(level).toInt() % 100)
            for (seg in segsForLevel) {
                val (lx, ly) = tileGridToScreen(file, (seg.p1.row + seg.p2.row) / 2.0, (seg.p1.col + seg.p2.col) / 2.0)
                if (lx < 40f || ly < 60f || lx > width - 40f || ly > height - 20f) continue
                if (placedIsobarLabels.any { (px, py) -> hypot(px - lx, py - ly) < minGap }) continue
                placedIsobarLabels += lx to ly
                val baseline = ly + isobarLabelPaint.textSize * 0.35f
                canvas.drawText(text, lx, baseline, haloPaint)
                canvas.drawText(text, lx, baseline, isobarLabelPaint)
            }
        }
    }

    private fun drawPressureCenters(canvas: Canvas, file: WxlFile) {
        if (file.nLat < 3 || file.nLon < 3) return
        val grid = file.pressureGrid()
        for (center in PressureCenters.find(grid)) {
            // A maximum/minimum on the tile's own edge is usually just where the tile is cut, not a real centre.
            if (center.row == 0 || center.col == 0 || center.row == file.nLat - 1 || center.col == file.nLon - 1) continue
            val (x, y) = tileGridToScreen(file, center.row.toDouble(), center.col.toDouble())
            if (x < -80f || y < -80f || x > width + 80f || y > height + 80f) continue
            val isHigh = center.type == CenterType.HIGH
            // X at the exact centre, the big letter above it, central pressure underlined below (fax convention).
            val m = 9f
            canvas.drawLine(x - m, y - m, x + m, y + m, centerMarkPaint)
            canvas.drawLine(x - m, y + m, x + m, y - m, centerMarkPaint)
            canvas.drawText(if (isHigh) "H" else "L", x, y - 18f, centerLabelPaint)
            val value = Math.round(center.valueHpa).toString()
            val vy = y + 46f
            canvas.drawText(value, x, vy, centerValuePaint)
            val half = centerValuePaint.measureText(value) / 2f
            canvas.drawLine(x - half, vy + 6f, x + half, vy + 6f, centerMarkPaint)
            if (!isHigh) drawWarningForLow(canvas, file, center, x, y)
        }
        drawLowsBeyondCoverage(canvas, file)
    }

    /** A deep low whose centre lies beyond the data limit (60 N / 60 S) shows only as the lowest
     * pressure on that edge. Mark it there honestly (centre N/S of 60) instead of hiding it. */
    private fun drawLowsBeyondCoverage(canvas: Canvas, file: WxlFile) {
        val edges = buildList {
            if (file.latMax >= 59.9) add(file.nLat - 1 to "N")
            if (file.latMin <= -59.9) add(0 to "S")
        }
        for ((row, side) in edges) {
            val inner = if (row == 0) 1 else row - 1
            for (c in 1 until file.nLon - 1) {
                val p = file.pointAt(row, c).pressureHpa
                if (p >= 1000f) continue
                if (p > file.pointAt(row, c - 1).pressureHpa || p > file.pointAt(row, c + 1).pressureHpa) continue
                if (p >= file.pointAt(inner, c).pressureHpa) continue  // pressure must still be falling towards the edge
                val (x, y) = tileGridToScreen(file, row.toDouble(), c.toDouble())
                if (x < -80f || y < -80f || x > width + 80f || y > height + 80f) continue
                // "out" = screen direction from the edge towards the real centre (up for N, down for S).
                val out = if (side == "N") -1f else 1f
                val arrow = Path().apply {
                    moveTo(x, y + out * 26f); lineTo(x - 12f, y + out * 4f); lineTo(x + 12f, y + out * 4f); close()
                }
                canvas.drawPath(arrow, centerMarkPaint.apply { style = Paint.Style.FILL })
                centerMarkPaint.style = Paint.Style.STROKE
                val ly = if (side == "N") y - 34f else y + 84f
                canvas.drawText("L", x, ly, centerLabelPaint.apply { textSize = 56f })
                centerLabelPaint.textSize = 76f
                val note = "${Math.round(p)}  CENTRE $side OF 60$side"
                val ny = if (side == "N") ly - 60f else ly + 34f
                canvas.drawText(note, x, ny, haloPaint.apply { textSize = 24f })
                haloPaint.textSize = isobarLabelPaint.textSize
                canvas.drawText(note, x, ny, centerValuePaint.apply { textSize = 24f })
                centerValuePaint.textSize = 34f
                drawWarningForLow(canvas, file, PressureCenter(row, c, p.toDouble(), CenterType.LOW), x, ly + 58f)
            }
        }
    }

    /** GALE / STORM / HURCN (TYPHOON in the West Pacific) box next to a low, from the strongest
     * wind within about 6 degrees of its centre in the same file (Beaufort 8 / 10 / 12 limits in knots). */
    private fun drawWarningForLow(canvas: Canvas, file: WxlFile, center: PressureCenter, x: Float, y: Float) {
        val spacing = (file.latMax - file.latMin) / (file.nLat - 1)
        val radius = (6.0 / spacing).toInt().coerceAtLeast(1)
        var maxKt = 0.0
        for (r in (center.row - radius).coerceAtLeast(0)..(center.row + radius).coerceAtMost(file.nLat - 1)) {
            for (c in (center.col - radius).coerceAtLeast(0)..(center.col + radius).coerceAtMost(file.nLon - 1)) {
                val p = file.pointAt(r, c)
                maxKt = maxOf(maxKt, hypot(p.windU.toDouble(), p.windV.toDouble()) * 1.943844)
            }
        }
        val (_, lon) = file.latLonAt(center.row, center.col)
        val label = when {
            maxKt >= 64 -> if (lon in 100.0..180.0) "TYPHOON" else "HURCN"
            maxKt >= 48 -> "STORM"
            maxKt >= 34 -> "GALE"
            else -> return
        }
        val w = warningTextPaint.measureText(label) + 24f
        val left = x + 34f; val top = y - 98f
        val box = android.graphics.RectF(left, top, left + w, top + 42f)
        canvas.drawRect(box, warningFillPaint)
        canvas.drawRect(box, warningBoxPaint)
        canvas.drawText(label, box.centerX(), box.bottom - 10f, warningTextPaint)
    }

    /** Fax-style header box in the top-left corner of the chart: what this chart is and when it is valid. */
    private fun drawHeader(canvas: Canvas) {
        val file = tiles.firstOrNull() ?: return
        val valid = java.text.SimpleDateFormat("HH'Z' dd MMM yyyy", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date(file.validTimeSeconds * 1000))
        val lines = listOf("SURFACE FORECAST", "VALID $valid", "(+${forecastHour}H)  GFS/NOAA")
        val pad = 12f
        val lineH = headerTextPaint.textSize + 6f
        val w = lines.maxOf { headerTextPaint.measureText(it) } + pad * 2
        val top = topInsetPx + 16f
        val box = android.graphics.RectF(60f, top, 60f + w, top + lineH * lines.size + pad)
        canvas.drawRect(box, warningFillPaint)
        canvas.drawRect(box, centerMarkPaint)
        lines.forEachIndexed { i, t -> canvas.drawText(t, box.left + pad, box.top + pad + lineH * (i + 1) - 8f, headerTextPaint) }
    }

    /** Thick arrow from each low toward where it is heading at the next forecast hour, with its speed in knots. */
    private fun drawLowPressureTracks(canvas: Canvas) {
        for (track in lowPressureTracks) {
            val (cx, cy) = screenOf(track.lat, track.lon)
            val bearingRad = Math.toRadians(track.bearingDeg)
            val dx = sin(bearingRad).toFloat()
            val dy = -cos(bearingRad).toFloat()
            val startOffset = 60f
            val length = 90f
            val startX = cx + dx * startOffset
            val startY = cy + dy * startOffset
            val tipX = cx + dx * (startOffset + length)
            val tipY = cy + dy * (startOffset + length)
            canvas.drawLine(startX, startY, tipX, tipY, lowTrackLinePaint)
            val perpDx = -dy
            val perpDy = dx
            val headLen = 24f
            val headWidth = 14f
            val path = Path()
            path.moveTo(tipX + dx * 6f, tipY + dy * 6f)
            path.lineTo(tipX - dx * headLen + perpDx * headWidth, tipY - dy * headLen + perpDy * headWidth)
            path.lineTo(tipX - dx * headLen - perpDx * headWidth, tipY - dy * headLen - perpDy * headWidth)
            path.close()
            canvas.drawPath(path, lowTrackHeadPaint)
            track.speedKnots?.let { kt ->
                val t = "${Math.round(kt)} KT"
                val lx = tipX + dx * 34f + perpDx * 6f
                val ly = tipY + dy * 34f + 10f
                canvas.drawText(t, lx, ly, haloPaint.apply { textSize = lowSpeedPaint.textSize })
                canvas.drawText(t, lx, ly, lowSpeedPaint)
                haloPaint.textSize = isobarLabelPaint.textSize
            }
        }
    }

    private fun drawCoastline(canvas: Canvas) {
        for (polygon in coastline.orEmpty()) {
            val points = polygon.points
            if (points.size < 2) continue
            for (i in 0 until points.size - 1) {
                val (x1, y1) = screenOf(points[i].lat, points[i].lon)
                val (x2, y2) = screenOf(points[i + 1].lat, points[i + 1].lon)
                canvas.drawLine(x1, y1, x2, y2, coastlinePaint)
            }
        }
    }

    private fun drawWind(canvas: Canvas) {
        for (file in tiles) {
            drawWindTile(canvas, file)
        }
    }

    private fun drawWindTile(canvas: Canvas, file: WxlFile) {
        if (file.nLat < 2 || file.nLon < 2) return
        val stride = strideFor(file)

        var row = 0
        while (row < file.nLat) {
            var col = 0
            while (col < file.nLon) {
                val point = file.pointAt(row, col)
                val barb = WindBarb.fromComponents(point.windU.toDouble(), point.windV.toDouble())
                // Classified from the true unrounded speed, not the
                // 5kt-rounded barb symbol speed -- rounding first can shift
                // the force by a whole category near a boundary (see
                // WindBarbSymbol.trueSpeedKnots).
                val force = Beaufort.forceForKnots(barb.trueSpeedKnots)
                // Per operator direction: only F5 (fresh breeze) and above
                // are drawn -- below that clutters the chart without
                // adding passage-planning-relevant information.
                if (Beaufort.isSignificant(force)) {
                    val (sx, sy) = tileGridToScreen(file, row.toDouble(), col.toDouble())
                    drawSingleBarb(canvas, sx, sy, barb)
                }
                col += stride
            }
            row += stride
        }
    }

    /** How many grid points to skip between drawn barbs, derived from the
     * grid's actual degree spacing and the current zoom, so barbs stay
     * roughly [minLabelSpacingPx] apart on screen instead of overlapping
     * at low zoom (previously a fixed stride regardless of zoom level). */
    private fun strideFor(file: WxlFile): Int {
        val gridSpacingDeg = (file.latMax - file.latMin) / (file.nLat - 1)
        if (gridSpacingDeg <= 0f || transform.scale <= 0.0) return 1
        val rawStride = minLabelSpacingPx / (transform.scale * gridSpacingDeg)
        return rawStride.toInt().coerceAtLeast(1)
    }

    private fun drawSingleBarb(canvas: Canvas, cx: Float, cy: Float, barb: WindBarbSymbol) {
        if (barb.isCalm) {
            canvas.drawCircle(cx, cy, 6f, windBarbPaint)
            return
        }
        // Station dot + shaft towards where the wind comes from; feathers on the far end
        // (pennant 50 kt, full feather 10 kt, half feather 5 kt), as on WMO fax charts.
        canvas.drawCircle(cx, cy, 3.5f, windFlagPaint)
        val bearingRad = Math.toRadians(barb.fromDirectionDeg)
        val dx = sin(bearingRad).toFloat()
        val dy = -cos(bearingRad).toFloat()
        val tipX = cx + dx * windBarbLengthPx
        val tipY = cy + dy * windBarbLengthPx
        canvas.drawLine(cx, cy, tipX, tipY, windBarbPaint)
        val perpDx = -dy
        val perpDy = dx
        val feather = 20f
        val step = 9f
        var offset = 0f
        repeat(barb.pennants) {
            val bx = tipX - dx * offset
            val by = tipY - dy * offset
            val path = Path()
            path.moveTo(bx, by)
            path.lineTo(bx + perpDx * feather - dx * step * 0.5f, by + perpDy * feather - dy * step * 0.5f)
            path.lineTo(bx - dx * step, by - dy * step)
            path.close()
            canvas.drawPath(path, windFlagPaint)
            offset += step + 2f
        }
        repeat(barb.fullBarbs) {
            val bx = tipX - dx * offset
            val by = tipY - dy * offset
            canvas.drawLine(bx, by, bx + perpDx * feather + dx * 5f, by + perpDy * feather + dy * 5f, windBarbPaint)
            offset += step
        }
        repeat(barb.halfBarbs) {
            if (offset == 0f) offset = step  // a lone half feather sits a little in from the end, by convention
            val bx = tipX - dx * offset
            val by = tipY - dy * offset
            canvas.drawLine(bx, by, bx + perpDx * feather * 0.55f + dx * 3f, by + perpDy * feather * 0.55f + dy * 3f, windBarbPaint)
            offset += step
        }
    }

    private fun drawStorms(canvas: Canvas) {
        val visible = Storms.withinBounds(storms, latMin = -90.0, latMax = 90.0, lonMin = -180.0, lonMax = 180.0)
        for (storm in visible) {
            val (x, y) = screenOf(storm.lat, storm.lon)
            // Tropical cyclone symbol: ring with two curved arms, name below.
            val r = 16f
            canvas.drawCircle(x, y, r, stormPaint)
            val arm = android.graphics.RectF(x - r * 2.2f, y - r * 2.2f, x + r * 2.2f, y + r * 2.2f)
            canvas.drawArc(arm, 200f, 70f, false, stormPaint)
            canvas.drawArc(arm, 20f, 70f, false, stormPaint)
            val label = storm.pressureHpa?.let { "${storm.name} ${it}" } ?: storm.name
            canvas.drawText(label, x, y + r * 3.4f, stormLabelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        panDetector.onTouchEvent(event)
        return true
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            setView(transform.zoomed(
                factor = detector.scaleFactor.toDouble(),
                focusX = detector.focusX.toDouble(),
                focusY = detector.focusY.toDouble(),
                minScale = MapTransform.minScaleFor(width.toDouble(), height.toDouble()),
                maxScale = MAX_SCALE,
            ))
            invalidate()
            onViewportChanged?.invoke()
            return true
        }
    }

    private inner class PanListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            // onScroll's distance is "how far the finger moved since the last
            // call", already in the direction opposite to how the content
            // should move, so it's subtracted directly (not negated again).
            setView(transform.panned(-distanceX.toDouble(), -distanceY.toDouble()))
            invalidate()
            onViewportChanged?.invoke()
            return true
        }
    }

    companion object {
        private const val MAX_SCALE = 200.0
        // ~27 degrees across a phone screen: a regional, readable passage view at first open.
        private const val INITIAL_SCALE = 40.0
    }
}
