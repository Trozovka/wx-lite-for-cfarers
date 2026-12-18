package com.trozovka.wxlite.chart

import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.map.MapTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chart drawn onto a surface that only writes down what it was asked to draw. */
class ChartRendererTest {

    private class Recorder : ChartSurface {
        class Text(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val halo: Boolean)
        val texts = ArrayList<Text>()
        var fills = 0
        var strokes = 0
        var maxCoordinate = 0f
        private fun see(x: Float, y: Float) { maxCoordinate = maxOf(maxCoordinate, Math.abs(x), Math.abs(y)) }
        override fun pathStart() {}
        override fun pathMove(x: Float, y: Float) = see(x, y)
        override fun pathLine(x: Float, y: Float) = see(x, y)
        override fun pathClose() {}
        override fun pathFill(color: Int, antiAlias: Boolean) { fills++ }
        override fun pathStroke(color: Int, width: Float, dash: FloatArray?) { strokes++ }
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {}
        override fun circle(cx: Float, cy: Float, radius: Float, color: Int, fill: Boolean, width: Float) {}
        override fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int, fill: Boolean, width: Float) {}
        override fun textWidth(text: String, size: Float, bold: Boolean): Float = text.length * size * 0.62f
        override fun text(text: String, x: Float, y: Float, size: Float, color: Int, align: Int, bold: Boolean, halo: Int) {
            val w = textWidth(text, size, bold)
            val left = when (align) { 0 -> x; 2 -> x - w; else -> x - w / 2f }
            texts.add(Text(text, left, y - size * 0.75f, left + w, y, halo != 0))
        }
    }

    private fun view(width: Float, height: Float, lat: Double, lon: Double, scale: Double) = ChartView(
        width, height,
        MapTransform(scale, 0.0, 0.0).centeredOn(lon, -lat, width.toDouble(), height.toDouble()).keptOnWorld(width.toDouble(), height.toDouble()),
        density = 1f,
    )

    private fun content(model: ChartModel?, any: Boolean = model != null, route: List<AreaPoint> = emptyList(), tracks: List<LowTrack> = emptyList(),
                        storms: List<StormPath> = emptyList(), legendOpen: Boolean = false, progress: String? = null) =
        ChartContent(model, any, 6, tracks, storms, route, emptyList(), ChartPalette.DAY, legendOpen, progress)

    /** A busy made-up chart: lows and highs close together, a long route with many waypoints. */
    private fun busyModel(): ChartModel {
        val f = TestFields.flat(1012f)
        var k = 0
        for (lat in -50..50 step 10) for (lon in -170..170 step 12) {
            TestFields.bump(f, lat.toDouble(), lon.toDouble(), if (k++ % 2 == 0) -22.0 else 12.0, widthDeg = 4.0)
        }
        return ChartModel.build(f)
    }

    @Test
    fun `labels on a crowded chart do not overlap, portrait and landscape, zoomed out and in`() {
        val model = busyModel()
        val route = (0 until 50).map { AreaPoint(-20.0 + it * 0.8, 40.0 + it * 1.1) }      // 50 waypoints close together
        for ((w, h) in listOf(400f to 800f, 800f to 400f)) {
            for (scale in listOf(MapTransform.minScaleFor(w.toDouble(), h.toDouble()), 8.0, 25.0)) {
                val r = Recorder()
                ChartRenderer.draw(r, view(w, h, 10.0, 60.0, scale), content(model, route = route))
                // every label with a halo went through the placer (grid numbers, header and legend have none)
                val labels = r.texts.filter { it.halo }
                assertTrue("no labels at $w x $h scale $scale", labels.size > 5)
                // H/L blocks are several lines one under the other; two lines of one block touch, so a small
                // overlap is allowed, but no label may sit on top of another
                for (a in labels.indices) for (b in a + 1 until labels.size) {
                    val x = minOf(labels[a].right, labels[b].right) - maxOf(labels[a].left, labels[b].left)
                    val y = minOf(labels[a].bottom, labels[b].bottom) - maxOf(labels[a].top, labels[b].top)
                    val overlap = x > 2f && y > 3f
                    assertFalse("'${labels[a].text}' and '${labels[b].text}' overlap at $w x $h scale $scale", overlap)
                }
            }
        }
    }

    @Test
    fun `nothing far outside the box is handed to the phone to draw, however far zoomed in`() {
        val r = Recorder()
        ChartRenderer.draw(r, view(400f, 800f, 10.0, 60.0, 200.0), content(busyModel()))
        assertTrue("a path point at ${r.maxCoordinate}", r.maxCoordinate < 2000f)
    }

    @Test
    fun `wind barbs thin out when zoomed out`() {
        assertEquals(1, ChartRenderer.barbStrideCells(100.0, 1, 100.0))      // zoomed in: every grid point
        assertEquals(4, ChartRenderer.barbStrideCells(25.0, 1, 100.0))
        assertEquals(20, ChartRenderer.barbStrideCells(5.0, 1, 100.0))       // whole world: one in twenty
        assertEquals(10, ChartRenderer.barbStrideCells(5.0, 2, 100.0))       // the 2-degree grid needs half the stride
        assertEquals(1, ChartRenderer.barbStrideCells(1000.0, 1, 100.0))     // never less than 1
    }

    @Test
    fun `before the first download the chart says what to press`() {
        val c = content(null, any = false)
        assertEquals(listOf("No weather on the phone.", "Press Download weather."), ChartRenderer.messageFor(c, 10.0, 100.0))
        val r = Recorder()
        ChartRenderer.draw(r, view(400f, 800f, 10.0, 100.0, 15.0), c)
        assertTrue(r.texts.any { it.text == "Press Download weather." })
        assertTrue("no header box without weather", r.texts.none { it.text.startsWith("VALID") })
    }

    @Test
    fun `where no weather is downloaded the chart says so, where there is weather it says nothing`() {
        val f = WeatherField.of(listOf(TestFields.tile(0, 60) { _, _ -> 1010f }))!!
        val c = content(ChartModel.build(f))
        assertNull(ChartRenderer.messageFor(c, 10.0, 80.0))
        assertEquals(listOf("No weather here.", "Press Download weather."), ChartRenderer.messageFor(c, 10.0, 130.0))
        assertEquals(listOf("No weather here.", "Press Download weather."), ChartRenderer.messageFor(c, 10.0, 130.0 + 360.0))
        // north of 60 N is a sea area like the others: not downloaded here, so it says so
        assertEquals(listOf("No weather here.", "Press Download weather."), ChartRenderer.messageFor(c, 70.0, 80.0))
        assertEquals(listOf("No weather south of 60 S."), ChartRenderer.messageFor(c, -70.0, 80.0))
    }

    @Test
    fun `while a download runs and there is no weather yet the chart shows how far it is`() {
        val c = content(null, any = false, progress = "Downloading weather: 3 of 120 files")
        assertEquals(listOf("Downloading weather: 3 of 120 files"), ChartRenderer.messageFor(c, 10.0, 100.0))
        val r = Recorder()
        ChartRenderer.draw(r, view(400f, 800f, 10.0, 100.0, 15.0), c)
        assertTrue(r.texts.any { it.text == "Downloading weather: 3 of 120 files" })
        assertTrue(r.texts.none { it.text == "Press Download weather." })
        // with weather on the chart the progress stays in the status line only
        val f = WeatherField.of(listOf(TestFields.tile(0, 60) { _, _ -> 1010f }))!!
        assertNull(ChartRenderer.messageFor(content(ChartModel.build(f), progress = "Downloading weather: 3 of 120 files"), 10.0, 80.0))
    }

    @Test
    fun `while the weather is read or comes in, no place on the chart says press Download`() {
        // the opening of the app, before the weather on the phone is read
        assertEquals(listOf("Getting the weather..."), ChartRenderer.messageFor(content(null, any = false, progress = "Getting the weather..."), 10.0, 100.0))
        // old weather on the chart, fresh weather coming: where an area has nothing, it says how far the download is
        val f = WeatherField.of(listOf(TestFields.tile(0, 60) { _, _ -> 1010f }))!!
        val coming = content(ChartModel.build(f), progress = "Downloading weather: 3 of 120 files")
        assertEquals(listOf("Downloading weather: 3 of 120 files"), ChartRenderer.messageFor(coming, 10.0, 130.0))
        assertNull(ChartRenderer.messageFor(coming, 10.0, 80.0))
        // a time with no weather at all while a download runs
        assertEquals(listOf("Downloading weather"), ChartRenderer.messageFor(content(null, any = true, progress = "Downloading weather"), 10.0, 100.0))
    }

    @Test
    fun `the no internet words are two lines, blank lines and spaces dropped`() {
        val c = content(null, any = false, progress = "Could not get the weather.\nCheck the internet, then press Try again.")
        assertEquals(listOf("Could not get the weather.", "Check the internet, then press Try again."), ChartRenderer.messageFor(c, 10.0, 100.0))
        assertEquals(listOf("A", "B"), ChartRenderer.messageFor(content(null, any = false, progress = " A \n\n B\n"), 10.0, 100.0))
        // nothing but blanks counts as no progress
        assertEquals(listOf("No weather on the phone.", "Press Download weather."), ChartRenderer.messageFor(content(null, any = false, progress = " \n "), 10.0, 100.0))
    }

    @Test
    fun `the legend is a small button, a tap opens the box, a tap on the box or the button closes it`() {
        val model = busyModel()
        for ((w, h) in listOf(400f to 520f, 840f to 300f)) {      // upright and sideways chart boxes at 1 pixel per dp
            val v = view(w, h, 10.0, 60.0, 8.0)
            val closed = Recorder()
            ChartRenderer.draw(closed, v, content(model))
            assertTrue(closed.texts.any { it.text == "LEGEND" })
            assertTrue("legend rows show while closed", closed.texts.none { it.text.startsWith("Low: under") })
            val open = Recorder()
            ChartRenderer.draw(open, v, content(model, legendOpen = true))
            assertTrue(open.texts.any { it.text.startsWith("Low: under") } && open.texts.any { it.text == "LEGEND" })

            val button = ChartRenderer.legendButtonBox(closed, v)
            val box = ChartRenderer.legendBox(closed, v)
            // the button is in the bottom left corner, inside the chart box, and finger sized
            assertTrue(button[0] >= 0f && button[3] <= h && button[1] > h * 0.75f && button[2] < w / 2f)
            assertTrue(button[3] - button[1] >= 28f)
            // the open box sits above the button, inside the chart box, and is small: under 30 % of the height sideways
            assertTrue(box[3] <= button[1] && box[1] >= 0f && box[2] <= w)
            assertTrue("legend ${box[3] - box[1]} of $h", box[3] - box[1] <= h * 0.3f)

            val bx = (button[0] + button[2]) / 2f; val by = (button[1] + button[3]) / 2f
            val lx = (box[0] + box[2]) / 2f; val ly = (box[1] + box[3]) / 2f
            assertTrue(ChartRenderer.isLegendTap(closed, v, open = false, x = bx, y = by))      // button opens
            assertTrue(ChartRenderer.isLegendTap(closed, v, open = true, x = bx, y = by))       // button closes
            assertTrue(ChartRenderer.isLegendTap(closed, v, open = true, x = lx, y = ly))       // box closes
            assertFalse("a tap where the closed legend would be is a tap on the chart", ChartRenderer.isLegendTap(closed, v, open = false, x = lx, y = ly))
            assertFalse(ChartRenderer.isLegendTap(closed, v, open = true, x = w - 5f, y = 5f))
        }
    }

    @Test
    fun `header box and legend button are inside the chart box, upright and sideways`() {
        val model = busyModel()
        for ((w, h) in listOf(411f to 526f, 838f to 297f)) {       // the A54 chart boxes in dp
            val r = Recorder()
            ChartRenderer.draw(r, view(w, h, 10.0, 60.0, MapTransform.minScaleFor(w.toDouble(), h.toDouble())), content(model))
            for (t in r.texts.filter { it.text.startsWith("VALID") || it.text.startsWith("SURFACE") || it.text == "LEGEND" }) {
                assertTrue("'${t.text}' outside the box $w x $h", t.left >= 0f && t.right <= w && t.top >= 0f && t.bottom <= h)
            }
        }
    }

    @Test
    fun `the header gives the valid time in UTC`() {
        // 2026-12-06 12:00 UTC
        assertEquals(listOf("SURFACE FORECAST +6 H", "VALID 12 UTC SUN 06 DEC 2026"), ChartRenderer.headerLines(1796558400L, 6))
        assertEquals("SURFACE ANALYSIS", ChartRenderer.headerLines(1796536800L, 0)[0])
    }

    @Test
    fun `course of a low in compass points`() {
        assertEquals("N", ChartRenderer.compassPoint(0.0))
        assertEquals("NE", ChartRenderer.compassPoint(44.0))
        assertEquals("E", ChartRenderer.compassPoint(90.0))
        assertEquals("SSW", ChartRenderer.compassPoint(200.0))
        assertEquals("N", ChartRenderer.compassPoint(359.0))
        assertEquals("W", ChartRenderer.compassPoint(-90.0))
    }

    @Test
    fun `a tropical cyclone is drawn with its name and the L under it is left out`() {
        val f = TestFields.flat(1012f)
        TestFields.bump(f, -10.0, 85.0, -25.0, widthDeg = 3.0)
        val model = ChartModel.build(f)
        val time = model.timeSeconds
        val storm = Storm("x", "Bertrand", "TC", 968, -10.0, 85.0, track = listOf(StormFix(time, -10.0, 85.0), StormFix(time + 86400, -14.0, 80.0)))
        val paths = StormTracks.resolve(listOf(storm), emptyList(), listOf(time))
        val r = Recorder()
        ChartRenderer.draw(r, view(400f, 800f, -10.0, 85.0, 15.0), content(model, storms = paths))
        assertTrue(r.texts.any { it.text == "BERTRAND" })
        assertTrue("the cyclone must not also be marked L", r.texts.none { it.text == "L" })
    }
}
