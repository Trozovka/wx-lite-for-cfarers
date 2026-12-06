package com.trozovka.wxlite.pictures

import com.trozovka.wxlite.chart.ChartContent
import com.trozovka.wxlite.chart.ChartPalette
import com.trozovka.wxlite.chart.ChartRenderer
import com.trozovka.wxlite.chart.ChartView
import com.trozovka.wxlite.chart.Storm
import com.trozovka.wxlite.chart.StormFix
import com.trozovka.wxlite.chart.StormTracks
import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.Tiles
import com.trozovka.wxlite.data.WeatherBook
import com.trozovka.wxlite.map.MapTransform
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Draws the chart with the app's own drawing code into PNG files, from real
 * published weather, so it can be looked at without a phone.
 *
 * The small picture always runs (weather files kept with the tests).
 * The full set runs when WX_SAMPLE_DIR points at a complete download:
 *   WX_SAMPLE_DIR=/path/to/data ./gradlew :core:testDebugUnitTest --tests '*ChartPicturesTest*'
 * Pictures go to core/build/chart-pictures/.
 */
class ChartPicturesTest {
    private val out = File("build/chart-pictures")
    private val land = SampleWeather.land()

    // A phone like the Galaxy A54: 1080 x 2340, 2.625 pixels per dp; the panel and the bar cover top and bottom.
    private val density = 2.625f
    private val topInset = 380f
    private val bottomInset = 330f

    private fun render(
        name: String, book: WeatherBook?, step: Int, width: Int, height: Int, centreLat: Double, centreLon: Double,
        dpPerDegree: Double?, night: Boolean = false, route: List<AreaPoint> = emptyList(), storms: List<Storm> = emptyList(),
        landscape: Boolean = false,
    ): AwtSurface {
        val min = MapTransform.minScaleFor(width.toDouble(), height.toDouble())
        val scale = dpPerDegree?.let { maxOf(it * density, min) } ?: min
        val transform = MapTransform(scale, 0.0, 0.0).centeredOn(centreLon, -centreLat, width.toDouble(), height.toDouble())
            .keptOnWorld(width.toDouble(), height.toDouble())
        val time = book?.index?.times?.getOrNull(step)
        val model = time?.let { book.modelAt(it) }
        val tracks = book?.lowTracks().orEmpty()
        val surface = AwtSurface(width, height)
        ChartRenderer.draw(
            surface,
            ChartView(width.toFloat(), height.toFloat(), transform, if (landscape) 150f else topInset, if (landscape) 200f else bottomInset, density),
            ChartContent(
                model = model,
                anyWeather = book != null && !book.index.isEmpty,
                forecastHour = time?.let { book.index.forecastHourAt(it) },
                lowTracks = tracks,
                stormPaths = StormTracks.resolve(storms, tracks, book?.index?.times.orEmpty()),
                route = route,
                land = land,
                palette = if (night) ChartPalette.NIGHT else ChartPalette.DAY,
            ),
        )
        surface.save(File(out, "$name.png"))
        return surface
    }

    @Test
    fun `small picture from the weather files kept with the tests`() {
        val book = SampleWeather.book(SampleWeather.bundled)
        assertTrue("sample weather missing", book.index.times.size >= 2)
        val s = render("sample-north-atlantic", book, 0, 1080, 2340, 45.0, -30.0, 9.0)
        assertTrue("isobar numbers are drawn", s.texts.any { it.toIntOrNull() in 940..1060 })
        assertTrue("the header is drawn", s.texts.any { it.startsWith("VALID ") })
        // not one flat colour: land, sea and lines are all there
        val colours = HashSet<Int>()
        for (y in 400 until 2000 step 7) for (x in 0 until 1080 step 7) colours.add(s.image.getRGB(x, y))
        assertTrue("picture looks empty", colours.size > 20)
    }

    @Test
    fun `before the first download the chart says what to press`() {
        val s = render("empty-first-start", null, 0, 1080, 2340, 10.0, 100.0, 15.0)
        assertTrue(s.texts.contains("No weather on the phone."))
        assertTrue(s.texts.contains("Press Download weather."))
    }

    @Test
    fun `full set of pictures from a complete download`() {
        val dir = SampleWeather.full
        assumeTrue("WX_SAMPLE_DIR not set", dir != null)
        val world1 = SampleWeather.book(dir!!, maxHour = 24)
        val world10 = SampleWeather.book(dir, maxHour = 240)
        val bertrand = listOf(Storm("jtwc-sh0527", "Bertrand", "TC", 968, -5.1, 84.2))
        val route = listOf(AreaPoint(1.2, 103.8), AreaPoint(5.8, 95.0), AreaPoint(5.9, 80.5), AreaPoint(12.0, 51.5), AreaPoint(12.6, 43.4), AreaPoint(29.9, 32.5))

        render("01-world-portrait-day", world1, 1, 1080, 2340, 0.0, 80.0, null, storms = bertrand, route = route)
        render("02-world-landscape-day", world1, 1, 2340, 1080, 0.0, 80.0, null, storms = bertrand, route = route, landscape = true)
        render("03-route-indian-ocean-day", world10, 1, 1080, 2340, 2.0, 84.0, 15.0, storms = bertrand, route = route)
        render("04-route-indian-ocean-later-48h", world10, 8, 1080, 2340, 2.0, 84.0, 15.0, storms = bertrand, route = route)
        render("05-route-indian-ocean-night", world10, 1, 1080, 2340, 2.0, 84.0, 15.0, night = true, storms = bertrand, route = route)
        for ((i, step) in listOf(1, 3, 5).withIndex()) {
            render("06-north-atlantic-step${i + 1}", world10, step, 1080, 2340, 50.0, -30.0, 11.0)
        }
        render("07-north-pacific-night", world10, 1, 1080, 2340, 45.0, 175.0, 11.0, night = true)
        render("08-southern-ocean-across-180", world10, 1, 2340, 1080, -45.0, 178.0, 9.0, landscape = true)
        render("09-zoomed-in", world10, 1, 1080, 2340, 52.0, -20.0, 40.0)
        render("10-day-6-coarser-grid", world10, 18, 1080, 2340, 50.0, -30.0, 11.0)
        // the same cyclone with the warning centre's own forecast positions (JTWC warning 008, 6 December 2026),
        // as the storm file will carry them once the weather job with forecast tracks is published
        val day = 86400L; val t0 = 1796536800L      // 2026-12-06 06 UTC
        val official = listOf(Storm("jtwc-sh0527", "Bertrand", "TC", 968, -5.1, 84.2, track = listOf(
            StormFix(t0, -5.1, 84.2, 90), StormFix(t0 + day / 2, -4.9, 83.5, 90), StormFix(t0 + day, -5.1, 83.0, 90),
            StormFix(t0 + day * 3 / 2, -5.5, 82.4, 95), StormFix(t0 + day * 2, -6.1, 81.7, 105), StormFix(t0 + day * 5 / 2, -6.7, 81.1, 110),
            StormFix(t0 + day * 3, -7.4, 80.4, 110),
        )))
        render("13-cyclone-official-track", world10, 1, 1080, 2340, -4.0, 82.0, 34.0, storms = official, route = route)
        render("14-cyclone-official-track-later-36h", world10, 6, 1080, 2340, -4.0, 82.0, 34.0, storms = official, route = route)
        render("15-route-landscape-night", world10, 1, 2340, 1080, 6.0, 84.0, 13.0, night = true, storms = bertrand, route = route, landscape = true)
        val routeTiles = Tiles.tilesForRoute(route.map { Pair(it.lat, it.lon) }).toSet()
        val partial = SampleWeather.book(dir, maxHour = 24, tiles = routeTiles)
        render("11-route-only-download", partial, 1, 1080, 2340, 15.0, 70.0, 6.0, storms = bertrand, route = route)
        render("12-route-only-no-weather-here", partial, 1, 1080, 2340, 40.0, -30.0, 15.0, storms = bertrand, route = route)
    }
}
