package com.trozovka.wxlite.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.trozovka.wxlite.chart.ChartContent
import com.trozovka.wxlite.chart.ChartModel
import com.trozovka.wxlite.chart.ChartPalette
import com.trozovka.wxlite.chart.ChartRenderer
import com.trozovka.wxlite.chart.ChartSurface
import com.trozovka.wxlite.chart.ChartUnits
import com.trozovka.wxlite.chart.ChartView
import com.trozovka.wxlite.chart.LandShape
import com.trozovka.wxlite.chart.LowTrack
import com.trozovka.wxlite.chart.StormPath
import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.RouteFile

/**
 * The chart on the phone: it can be moved with one finger and zoomed with
 * two. What is drawn, and how, is in [ChartRenderer]; this view only holds
 * what to show, follows the fingers and hands the renderer an Android canvas.
 *
 * Not a map made of downloaded pictures: moving and zooming is plain
 * arithmetic over the weather already on the phone. Nothing is fetched by it.
 */
class MapCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private var transform = MapTransform(scale = INITIAL_DP_PER_DEGREE * density, translateX = 0.0, translateY = 0.0)
    private var pendingCenter: Pair<Double, Double>? = null

    /** The coastline, set once by the screen that owns this chart. */
    var land: List<LandShape> = emptyList()
        set(value) { field = value; invalidate() }
    private var model: ChartModel? = null
    private var anyWeather = false
    private var forecastHour: Int? = null
    private var lowTracks: List<LowTrack> = emptyList()
    private var stormPaths: List<StormPath> = emptyList()
    private var route: List<AreaPoint> = emptyList()

    /** Called whenever the chart is moved or zoomed, so the position under the crosshair can be shown anew. */
    var onViewportChanged: (() -> Unit)? = null

    /** Day chart (ink on paper, like a weather fax) or night chart (light on dark). */
    var nightMode: Boolean = false
        set(value) { field = value; invalidate() }

    /** A route opened from a file, shown as it is; null = none. */
    var fileRoute: RouteFile? = null
        set(value) { field = value; invalidate() }

    /** Units for wind speed and pressure on the chart (Settings). */
    var units: ChartUnits = ChartUnits.DEFAULT
        set(value) { field = value; invalidate() }

    /** The legend box is open (true) or only its small button shows (false). A tap on the button changes it. */
    var legendOpen: Boolean = false
        set(value) { field = value; invalidate() }

    /** Shown on the chart, where there is no weather, while a download runs or the weather is read; may have two lines. */
    var progressText: String? = null
        set(value) { field = value; invalidate() }

    private val surface = AndroidSurface()
    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())
    private val panDetector = GestureDetector(context, PanListener())

    /** The weather of the shown time ([newModel] null = none for this time). [any] false = no weather on the phone at all. */
    fun setWeather(newModel: ChartModel?, any: Boolean, hour: Int?) {
        model = newModel
        anyWeather = any
        forecastHour = hour
        invalidate()
    }

    fun setTracks(lows: List<LowTrack>, storms: List<StormPath>) {
        lowTracks = lows
        stormPaths = storms
        invalidate()
    }

    fun setRoute(points: List<AreaPoint>) {
        route = points
        invalidate()
    }

    /** The position under the crosshair in the middle of the chart. */
    fun currentCenterLatLon(): Pair<Double, Double> {
        val (worldX, worldY) = transform.screenToWorld(width / 2.0, height / 2.0)
        return Pair(-worldY, MapTransform.normLon(worldX))
    }

    /**
     * The part of the world in the chart box: south, north, west, east.
     * West and east may run on past 180 (the chart repeats).
     */
    fun visibleBounds(): DoubleArray {
        val (west, northY) = transform.screenToWorld(0.0, 0.0)
        val (east, southY) = transform.screenToWorld(width.toDouble(), height.toDouble())
        return doubleArrayOf(-southY, -northY, west, east)
    }

    /** Applies a new view and keeps it on the world: zoom-out limit, poles, repeat east and west. */
    private fun setView(t: MapTransform) {
        transform = t.keptOnWorld(width.toDouble(), height.toDouble())
    }

    /** Puts (lat, lon) under the crosshair without changing the zoom. */
    fun centerOn(latDeg: Double, lonDeg: Double) {
        if (width == 0 || height == 0) {
            pendingCenter = Pair(latDeg, lonDeg)
            return
        }
        applyCenter(latDeg, lonDeg)
    }

    private fun applyCenter(latDeg: Double, lonDeg: Double) {
        setView(transform.centeredOn(lonDeg, -latDeg, width.toDouble(), height.toDouble()))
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

    private fun chartView() = ChartView(width.toFloat(), height.toFloat(), transform, density = density)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        surface.canvas = canvas
        ChartRenderer.draw(
            surface,
            chartView(),
            ChartContent(
                model = model,
                anyWeather = anyWeather,
                forecastHour = forecastHour,
                lowTracks = lowTracks,
                stormPaths = stormPaths,
                route = route,
                land = land,
                palette = if (nightMode) ChartPalette.NIGHT else ChartPalette.DAY,
                legendOpen = legendOpen,
                progress = progressText,
                units = units,
                fileRoute = fileRoute,
            ),
        )
        surface.canvas = null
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
                maxScale = MAX_DP_PER_DEGREE * density,
            ))
            invalidate()
            onViewportChanged?.invoke()
            return true
        }
    }

    private inner class PanListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            // a tap on the Legend button, or on the open legend, opens or closes it
            if (model != null && ChartRenderer.isLegendTap(surface, chartView(), legendOpen, e.x, e.y, units)) {
                legendOpen = !legendOpen
                playSoundEffect(android.view.SoundEffectConstants.CLICK)
            }
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            // The distance is how far the finger moved since the last call, opposite to how the chart should move.
            setView(transform.panned(-distanceX.toDouble(), -distanceY.toDouble()))
            invalidate()
            onViewportChanged?.invoke()
            return true
        }
    }

    /** [ChartSurface] on an Android canvas. Paints and the path are made once and used again. */
    private class AndroidSurface : ChartSurface {
        var canvas: Canvas? = null
        private val path = Path()
        private val fill = Paint().apply { style = Paint.Style.FILL }
        private val stroke = Paint().apply { style = Paint.Style.STROKE; isAntiAlias = true; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val text = Paint().apply { isAntiAlias = true }
        private val halo = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
        private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        private val dashes = HashMap<Long, DashPathEffect>()

        override fun pathStart() = path.rewind()
        override fun pathMove(x: Float, y: Float) = path.moveTo(x, y)
        override fun pathLine(x: Float, y: Float) = path.lineTo(x, y)
        override fun pathClose() = path.close()

        override fun pathFill(color: Int, antiAlias: Boolean) {
            fill.color = color; fill.isAntiAlias = antiAlias
            canvas?.drawPath(path, fill)
        }

        override fun pathStroke(color: Int, width: Float, dash: FloatArray?) {
            stroke.color = color; stroke.strokeWidth = width
            stroke.pathEffect = dash?.let { d ->
                dashes.getOrPut(d[0].toBits().toLong() shl 32 or (d[1].toBits().toLong() and 0xFFFFFFFFL)) { DashPathEffect(d, 0f) }
            }
            canvas?.drawPath(path, stroke)
            stroke.pathEffect = null
        }

        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
            stroke.color = color; stroke.strokeWidth = width
            canvas?.drawLine(x1, y1, x2, y2, stroke)
        }

        override fun circle(cx: Float, cy: Float, radius: Float, color: Int, fill: Boolean, width: Float) {
            if (fill) {
                this.fill.color = color; this.fill.isAntiAlias = true
                canvas?.drawCircle(cx, cy, radius, this.fill)
            } else {
                stroke.color = color; stroke.strokeWidth = width
                canvas?.drawCircle(cx, cy, radius, stroke)
            }
        }

        override fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int, fill: Boolean, width: Float) {
            if (fill) {
                this.fill.color = color; this.fill.isAntiAlias = false
                canvas?.drawRect(left, top, right, bottom, this.fill)
            } else {
                stroke.color = color; stroke.strokeWidth = width
                canvas?.drawRect(left, top, right, bottom, stroke)
            }
        }

        override fun text(text: String, x: Float, y: Float, size: Float, color: Int, align: Int, bold: Boolean, halo: Int) {
            val a = when (align) { 0 -> Paint.Align.LEFT; 2 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
            val face = if (bold) this.bold else Typeface.DEFAULT
            if (halo != 0) {
                this.halo.color = halo; this.halo.textSize = size; this.halo.textAlign = a; this.halo.typeface = face
                this.halo.strokeWidth = size * 0.32f
                canvas?.drawText(text, x, y, this.halo)
            }
            this.text.color = color; this.text.textSize = size; this.text.textAlign = a; this.text.typeface = face
            canvas?.drawText(text, x, y, this.text)
        }

        override fun textWidth(text: String, size: Float, bold: Boolean): Float {
            this.text.textSize = size; this.text.typeface = if (bold) this.bold else Typeface.DEFAULT
            return this.text.measureText(text)
        }
    }

    companion object {
        // About 27 degrees across a phone screen at first open: a regional passage view.
        private const val INITIAL_DP_PER_DEGREE = 15.0
        private const val MAX_DP_PER_DEGREE = 76.0
    }
}
