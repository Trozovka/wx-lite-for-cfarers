package com.trozovka.wxlite.pictures

import com.trozovka.wxlite.chart.ChartContent
import com.trozovka.wxlite.chart.ChartPalette
import com.trozovka.wxlite.chart.ChartRenderer
import com.trozovka.wxlite.chart.ChartUnits
import com.trozovka.wxlite.chart.PressureUnit
import com.trozovka.wxlite.chart.ChartView
import com.trozovka.wxlite.chart.Storm
import com.trozovka.wxlite.chart.StormFix
import com.trozovka.wxlite.chart.StormTracks
import com.trozovka.wxlite.chart.WindUnit
import com.trozovka.wxlite.data.AreaPoint
import com.trozovka.wxlite.data.RouteFile
import com.trozovka.wxlite.data.RoutePoint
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

    // A phone like the Galaxy A54 (1080 x 2340, 2.625 pixels per dp). The chart has the box between the
    // solid top panel and the bottom bar: upright 2340 - 460 (panel) - 290 (bar) - about 210 (system bars)
    // = 1080 x 1380; sideways 1080 - 110 - 110 - about 80 = 780 high, about 2200 wide.
    private val density = 2.625f

    private fun render(
        name: String, book: WeatherBook?, step: Int, width: Int, height: Int, centreLat: Double, centreLon: Double,
        dpPerDegree: Double?, night: Boolean = false, route: List<AreaPoint> = emptyList(), storms: List<Storm> = emptyList(),
        landscape: Boolean = false, legendOpen: Boolean = false, progress: String? = null,
        units: ChartUnits = ChartUnits.DEFAULT, fileRoute: RouteFile? = null,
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
            ChartView(width.toFloat(), height.toFloat(), transform, density = density),
            ChartContent(
                model = model,
                anyWeather = book != null && !book.index.isEmpty,
                forecastHour = time?.let { book.index.forecastHourAt(it) },
                lowTracks = tracks,
                stormPaths = StormTracks.resolve(storms, tracks, book?.index?.times.orEmpty()),
                route = route,
                land = land,
                palette = if (night) ChartPalette.NIGHT else ChartPalette.DAY,
                legendOpen = legendOpen,
                progress = progress,
                units = units,
                fileRoute = fileRoute,
            ),
        )
        surface.save(File(out, "$name.png"))
        return surface
    }

    @Test
    fun `small picture from the weather files kept with the tests`() {
        val book = SampleWeather.book(SampleWeather.bundled)
        assertTrue("sample weather missing", book.index.times.size >= 2)
        val s = render("sample-north-atlantic", book, 0, 1080, 1380, 45.0, -30.0, 9.0)
        assertTrue("isobar numbers are drawn", s.texts.any { it.toIntOrNull() in 940..1060 })
        assertTrue("the header is drawn", s.texts.any { it.startsWith("VALID ") })
        // not one flat colour: land, sea and lines are all there
        val colours = HashSet<Int>()
        for (y in 100 until 1300 step 7) for (x in 0 until 1080 step 7) colours.add(s.image.getRGB(x, y))
        assertTrue("the Legend button is drawn, the legend itself is closed", "LEGEND" in s.texts && s.texts.none { it.startsWith("Low: under") })
        assertTrue("picture looks empty", colours.size > 20)
    }

    @Test
    fun `route from a file and other units, day and night`() {
        val book = SampleWeather.book(SampleWeather.bundled)
        // an invented passage across the North Atlantic, with one waypoint not on the line
        val route = RouteFile("MV Example Star test passage",
            listOf(listOf(RoutePoint(49.0, -5.0, "A"), RoutePoint(47.0, -20.0, "B"), RoutePoint(44.0, -40.0, "C"), RoutePoint(42.0, -60.0, "D"))),
            listOf(RoutePoint(46.0, -30.0, "Mark")))
        val units = ChartUnits(WindUnit.MPS, PressureUnit.INHG)
        for (night in listOf(false, true)) {
            val s = render(if (night) "route-file-night" else "route-file-day", book, 0, 1080, 1380, 45.0, -30.0, 9.0,
                night = night, legendOpen = true, units = units, fileRoute = route)
            val pink = (if (night) ChartPalette.NIGHT else ChartPalette.DAY).fileRoute and 0xFFFFFF
            var found = 0
            for (y in 0 until 1380 step 2) for (x in 0 until 1080 step 2) if (s.image.getRGB(x, y) and 0xFFFFFF == pink) found++
            assertTrue("the route from the file is drawn", found > 200)
            assertTrue("isobars in inHg", s.texts.any { Regex("^(2[89]|3[01])\\.\\d\\d$").matches(it) })
            assertTrue("legend in the chosen units", s.texts.contains("Gale line, 17 m/s"))
        }
    }

    @Test
    fun `before the first download the chart says what to press`() {
        val s = render("empty-first-start", null, 0, 1080, 1380, 10.0, 100.0, 15.0)
        assertTrue(s.texts.contains("No weather on the phone."))
        assertTrue(s.texts.contains("Press Download weather."))
        assertTrue("no Legend button without weather", "LEGEND" !in s.texts)
        val d = render("empty-downloading", null, 0, 1080, 1380, 10.0, 100.0, 15.0, progress = "Downloading weather: 12 of 120 files")
        assertTrue(d.texts.contains("Downloading weather: 12 of 120 files"))
        assertTrue("Press Download weather." !in d.texts)
    }

    @Test
    fun `full set of pictures from a complete download`() {
        val dir = SampleWeather.full
        assumeTrue("WX_SAMPLE_DIR not set", dir != null)
        val world1 = SampleWeather.book(dir!!, maxHour = 24)
        val world10 = SampleWeather.book(dir, maxHour = 240)
        val bertrand = listOf(Storm("jtwc-sh0527", "Bertrand", "TC", 968, -5.1, 84.2))
        val route = listOf(AreaPoint(1.2, 103.8), AreaPoint(5.8, 95.0), AreaPoint(5.9, 80.5), AreaPoint(12.0, 51.5), AreaPoint(12.6, 43.4), AreaPoint(29.9, 32.5))

        render("01-world-portrait-day", world1, 1, 1080, 1380, 0.0, 80.0, null, storms = bertrand, route = route)
        render("02-world-landscape-day", world1, 1, 2200, 780, 0.0, 80.0, null, storms = bertrand, route = route, landscape = true)
        render("03-route-indian-ocean-day", world10, 1, 1080, 1380, 2.0, 84.0, 15.0, storms = bertrand, route = route)
        render("04-route-indian-ocean-later-48h", world10, 8, 1080, 1380, 2.0, 84.0, 15.0, storms = bertrand, route = route)
        render("05-route-indian-ocean-night", world10, 1, 1080, 1380, 2.0, 84.0, 15.0, night = true, storms = bertrand, route = route)
        for ((i, step) in listOf(1, 3, 5).withIndex()) {
            render("06-north-atlantic-step${i + 1}", world10, step, 1080, 1380, 50.0, -30.0, 11.0)
        }
        render("07-north-pacific-night", world10, 1, 1080, 1380, 45.0, 175.0, 11.0, night = true)
        render("08-southern-ocean-across-180", world10, 1, 2200, 780, -45.0, 178.0, 9.0, landscape = true)
        render("09-zoomed-in", world10, 1, 1080, 1380, 52.0, -20.0, 40.0)
        render("10-day-6-coarser-grid", world10, 18, 1080, 1380, 50.0, -30.0, 11.0)
        // the same cyclone with the warning centre's own forecast positions (JTWC warning 008, 6 December 2026),
        // as the storm file will carry them once the weather job with forecast tracks is published
        val day = 86400L; val t0 = 1796536800L      // 2026-12-06 06 UTC
        val official = listOf(Storm("jtwc-sh0527", "Bertrand", "TC", 968, -5.1, 84.2, track = listOf(
            StormFix(t0, -5.1, 84.2, 90), StormFix(t0 + day / 2, -4.9, 83.5, 90), StormFix(t0 + day, -5.1, 83.0, 90),
            StormFix(t0 + day * 3 / 2, -5.5, 82.4, 95), StormFix(t0 + day * 2, -6.1, 81.7, 105), StormFix(t0 + day * 5 / 2, -6.7, 81.1, 110),
            StormFix(t0 + day * 3, -7.4, 80.4, 110),
        )))
        render("13-cyclone-official-track", world10, 1, 1080, 1380, -4.0, 82.0, 34.0, storms = official, route = route)
        render("14-cyclone-official-track-later-36h", world10, 6, 1080, 1380, -4.0, 82.0, 34.0, storms = official, route = route)
        render("15-route-landscape-night", world10, 1, 2200, 780, 6.0, 84.0, 13.0, night = true, storms = bertrand, route = route, landscape = true)
        render("16-legend-open-portrait", world10, 1, 1080, 1380, 2.0, 84.0, 15.0, storms = bertrand, route = route, legendOpen = true)
        render("17-legend-open-landscape", world1, 1, 2200, 780, 0.0, 80.0, null, storms = bertrand, route = route, landscape = true, legendOpen = true)
        // as the app downloads it: the areas of the legs, and the area of a tropical cyclone near the route
        val legs = route.map { Pair(it.lat, it.lon) }
        val routeTiles = (Tiles.tilesForRoute(legs) + Tiles.cycloneTilesNearRoute(legs, com.trozovka.wxlite.chart.Storms.positions(bertrand))).toSet()
        val partial = SampleWeather.book(dir, maxHour = 24, tiles = routeTiles)
        render("11-route-only-download", partial, 1, 1080, 1380, 15.0, 70.0, 6.0, storms = bertrand, route = route)
        render("12-route-only-no-weather-here", partial, 1, 1080, 1380, 40.0, -30.0, 15.0, storms = bertrand, route = route)
        // north of 60 N: Norway and the Barents Sea; the areas 60 N to 90 N that are in the folder are drawn, the rest hatched
        val north = listOf(AreaPoint(58.0, 4.0), AreaPoint(62.5, 4.5), AreaPoint(70.5, 22.0), AreaPoint(69.2, 33.5))
        render("18-north-of-60-norway-barents", world1, 0, 1080, 1380, 66.0, 20.0, 9.0, route = north)
        render("19-north-whole-arctic", world1, 0, 2200, 780, 70.0, 0.0, null, landscape = true)
    }
}
