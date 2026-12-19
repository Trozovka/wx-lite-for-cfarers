package com.trozovka.wxlite

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.util.Log
import com.trozovka.wxlite.chart.Coordinates
import com.trozovka.wxlite.chart.LandMasks
import com.trozovka.wxlite.chart.LandShape
import com.trozovka.wxlite.map.CoastlineData
import com.trozovka.wxlite.chart.StormTracks
import com.trozovka.wxlite.chart.WeatherField
import com.trozovka.wxlite.data.AllAreas
import com.trozovka.wxlite.data.AreaStore
import com.trozovka.wxlite.data.AutoWeather
import com.trozovka.wxlite.data.DownloadChoices
import com.trozovka.wxlite.data.DownloadPlan
import com.trozovka.wxlite.data.ForecastRepository
import com.trozovka.wxlite.data.ForecastTier
import com.trozovka.wxlite.data.KeepWeather
import com.trozovka.wxlite.data.RouteFile
import com.trozovka.wxlite.data.RouteFileReader
import com.trozovka.wxlite.data.StatusText
import com.trozovka.wxlite.data.Tiles
import com.trozovka.wxlite.data.WeatherArea
import com.trozovka.wxlite.data.WeatherBook
import com.trozovka.wxlite.data.WeatherIndex
import com.trozovka.wxlite.map.MapCanvasView
import java.util.concurrent.Executors

/**
 * The one main screen: the chart, full size, with a panel on top (Route,
 * Download weather, what is on the phone) and a bar below (position under
 * the crosshair, the time shown, Earlier and Later).
 *
 * Offline first: everything shown comes from the phone's own storage. Only
 * Download weather uses the internet.
 *
 * Lives in :core so the direct-download build and the Google Play build show
 * the same screen. The only difference is the [EXTRA_TIER] extra: absent or
 * FREE = 1-day forecast, PAID = 10-day forecast.
 */
class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(TabletFit.wrap(base))

    private lateinit var areaStore: AreaStore
    private lateinit var repository: ForecastRepository
    private lateinit var tier: ForecastTier
    private lateinit var statusView: TextView
    private lateinit var mapView: MapCanvasView
    private lateinit var crosshairLabel: TextView
    private lateinit var hourLabel: TextView
    private lateinit var prevHourBtn: Button
    private lateinit var nextHourBtn: Button
    private lateinit var downloadBtn: Button

    /** Reading files and working out the chart is done off the screen's own thread, one job at a time. */
    private val worker = Executors.newSingleThreadExecutor()
    private var book: WeatherBook? = null
    private var masks: LandMasks? = null
    private var timeIndex = 0
    /** Count up with every new thing asked of the worker, so a late answer to an old question is dropped. */
    private var reloadsAsked = 0
    private var stepsAsked = 0
    private var progressText: String? = null

    private val prefs by lazy { getSharedPreferences("wx_prefs", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Free or Pro from what is kept on the phone: the chart opens at once and never waits for Google Play.
        tier = if (intent.getStringExtra(EXTRA_TIER) == "PAID" || ProShop.current?.isPro == true) ForecastTier.PAID else ForecastTier.FREE
        areaStore = AreaStore(this)
        repository = ForecastRepository(applicationContext, tier)

        mapView = MapCanvasView(this)
        mapView.onViewportChanged = { updateCrosshairLabel() }
        val land = try {
            assets.open("coastline.bin").use { LandShape.of(CoastlineData.parse(it.readBytes())) }
        } catch (e: Exception) {
            Log.w("MainActivity", "Coastline could not be read", e)
            emptyList()
        }
        mapView.land = land
        masks = LandMasks(land)
        mapView.nightMode = prefs.getBoolean("chart_night", false)
        mapView.units = SettingsActivity.unitsOf(prefs)

        buildScreen()
        showRoute(recenter = true)
        loadRouteFile()
        updateCrosshairLabel()
        // A fresh opening of the app (not a screen made anew by Android) may fetch by itself once more.
        if (savedInstanceState == null) Kept.autoTried = false
        showReadingWeather()
        // A download keeps running when the phone is turned (the screen is built anew): take it over.
        Running.screen = this
        if (Running.job != null) {
            downloadBtn.text = downloadLabel()
            progressText = Running.progress
            mapView.progressText = Running.progress
        }
        // After a turn of the phone the weather already opened is used again, at the time that was shown.
        // No weather on the phone, or all of it past its last forecast time: it is fetched by itself (AutoWeather).
        // Weather saved longer ago than Settings keeps it is deleted first (never while a download runs).
        reloadWeather(keepTime = Kept.timeSeconds, fresh = false, autoFetch = true, pruneOld = Running.job == null)
        // Google Play is asked in the background; a change (bought elsewhere, refunded) comes to proListener.
        ProShop.current?.let { it.addListener(proListener); it.check() }
    }

    private val proListener: (Boolean) -> Unit = { pro -> applyTier(if (pro) ForecastTier.PAID else ForecastTier.FREE) }

    /** Pro turned on or off while the app is open: the chart is read again with the new length. */
    private fun applyTier(newTier: ForecastTier) {
        if (newTier == tier || isDestroyed) return
        tier = newTier
        repository = ForecastRepository(applicationContext, tier)
        reloadWeather(keepTime = Kept.timeSeconds)
        // nothing is downloaded by itself here: the weather on the phone stays until the user asks
        if (tier == ForecastTier.PAID) Toast.makeText(this, "Pro: 10-day forecast. Press Download weather for 10 days.", Toast.LENGTH_LONG).show()
    }

    /** A turn of the phone does not restart the screen where the manifest says so: the panels are laid out anew here. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildScreen()
        updateCrosshairLabel()
        updateTimeControls()
        updateStatus()
        downloadBtn.text = downloadLabel()
    }

    /**
     * Lays out the screen for the way the phone is held: the top panel, the chart, the bottom bar, one
     * under the other. The panels are solid and the chart has the whole space between them to itself,
     * so nothing of the chart is hidden under a panel. The chart view itself is kept, with all it shows.
     */
    private fun buildScreen() {
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Newer Android draws apps under the system bars; keep content clear of them.
            fitsSystemWindows = true
            setBackgroundColor(TEAL_BAR)
        }

        // Teal header: app name and version, Settings at the top right.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(TEAL_BAR)
            setPadding(32, if (isLandscape) 0 else 18, 16, if (isLandscape) 0 else 18)
            addView(TextView(this@MainActivity).apply {
                text = "${applicationInfo.loadLabel(packageManager)}  v${versionName()}"
                setTextColor(Color.WHITE); textSize = if (isLandscape) 15f else 18f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val gear = TextView(this).apply {
            text = "\u2699"; textSize = if (isLandscape) 22f else 26f; setTextColor(Color.WHITE); setPadding(24, 0, 24, 0)
            contentDescription = "Settings"
            setOnClickListener { openSettings() }
        }

        val topPanel = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (isLandscape) Gravity.CENTER_VERTICAL else Gravity.NO_GRAVITY
            setPadding(16, if (isLandscape) 0 else 12, 16, if (isLandscape) 0 else 12)
            setBackgroundColor(if (isLandscape) TEAL_BAR else PANEL)
        }

        val routeBtn = Button(this).apply {
            text = "Route"
            setOnClickListener { askRoute() }
        }
        downloadBtn = Button(this).apply {
            text = downloadLabel()
            setOnClickListener { onDownloadPressed() }
        }
        statusView = TextView(this).apply { textSize = if (isLandscape) 12f else 13f; setTextColor(ON_DARK); setPadding(8, 4, 8, 4) }

        if (isLandscape) {
            // Sideways the screen is short: one thin row holds the buttons, the status line and Settings.
            topPanel.addView(routeBtn)
            topPanel.addView(downloadBtn)
            topPanel.addView(statusView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            topPanel.addView(gear)
            root.addView(topPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            header.addView(gear)
            val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            buttons.addView(routeBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            buttons.addView(downloadBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f))
            topPanel.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            topPanel.addView(statusView)
            root.addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            root.addView(topPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        // The chart: all the space between the panels.
        (mapView.parent as? ViewGroup)?.removeView(mapView)
        root.addView(mapView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bottom bar: position under the crosshair, the time shown, Earlier and Later.
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, if (isLandscape) 0 else 12, 16, if (isLandscape) 0 else 16)
            setBackgroundColor(PANEL)
        }
        crosshairLabel = TextView(this).apply { textSize = if (isLandscape) 12f else 13f; gravity = Gravity.CENTER; setTextColor(ON_DARK) }
        hourLabel = TextView(this).apply {
            textSize = if (isLandscape) 13f else 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        prevHourBtn = Button(this).apply {
            text = "< Earlier"
            setOnClickListener { stepTime(-1) }
        }
        nextHourBtn = Button(this).apply {
            text = "Later >"
            setOnClickListener { stepTime(1) }
        }
        if (isLandscape) {
            // one row: Earlier, the two labels, Later
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(hourLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            labels.addView(crosshairLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(prevHourBtn)
            row.addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(nextHourBtn)
            bottomBar.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            bottomBar.addView(crosshairLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            bottomBar.addView(hourLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(prevHourBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(nextHourBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            bottomBar.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        root.addView(bottomBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        setContentView(root)
    }

    private fun versionName(): String = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"

    override fun onDestroy() {
        ProShop.current?.removeListener(proListener)
        if (Running.screen === this) Running.screen = null
        worker.shutdown()
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ROUTE_FILE) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) readRouteFile(uri)
            else Toast.makeText(this, "No route file opened", Toast.LENGTH_SHORT).show()
        } else if (requestCode == REQUEST_SET_AREA) {
            showRoute(recenter = resultCode == RESULT_OK)
            updateStatus()   // the route may now reach beyond the weather on the phone
        } else if (requestCode == REQUEST_SETTINGS) {
            mapView.nightMode = prefs.getBoolean(SettingsActivity.KEY_NIGHT, false)
            mapView.units = SettingsActivity.unitsOf(prefs)
            loadRouteFile()      // it may have been removed, or come back with Restore
            if (data?.getBooleanExtra(SettingsActivity.RESULT_RESTORED, false) == true) {
                showRoute(recenter = false)
                updateStatus()
            }
            if (data?.getBooleanExtra(SettingsActivity.RESULT_DELETED, false) == true) {
                Kept.lastResult = null
                reloadWeather(keepTime = null)
            }
        }
    }

    /** Route: two plain buttons. Type the waypoints (they also choose the weather download), or open a route file to draw. */
    private fun askRoute() {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0) }
        var dialog: AlertDialog? = null
        fun choice(label: String, about: String, action: () -> Unit) {
            box.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 17f
                setOnClickListener { dialog?.dismiss(); action() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            box.addView(TextView(this).apply { text = about; textSize = 14f; setPadding(pad / 4, 0, pad / 4, pad) })
        }
        choice("Type waypoints", "The weather is downloaded for the sea along your waypoints.") {
            startActivityForResult(Intent(this, AreaWaypointActivity::class.java), REQUEST_SET_AREA)
        }
        choice("Open a route file", "A .gpx or .rtz file from the ECDIS or a chart program. Its track is drawn on the chart.") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            try {
                startActivityForResult(pick, REQUEST_ROUTE_FILE)
            } catch (e: Exception) {
                Toast.makeText(this, "No file picker on this phone.", Toast.LENGTH_LONG).show()
            }
        }
        dialog = AlertDialog.Builder(this)
            .setTitle("Route")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .showFit()
    }

    /** The route file kept on the phone, read off the screen's thread. */
    private fun loadRouteFile() {
        val file = SettingsActivity.routeFileOf(this)
        worker.execute {
            val route = RouteFile.load(file)
            runOnUiThread { if (!isDestroyed) mapView.fileRoute = route }
        }
    }

    /** Reads the picked file off the screen's thread, keeps it on the phone and shows it. Nothing goes on the internet. */
    private fun readRouteFile(uri: android.net.Uri) {
        Toast.makeText(this, "Reading the route file", Toast.LENGTH_SHORT).show()
        val target = SettingsActivity.routeFileOf(this)
        worker.execute {
            var shown: RouteFileReader.Result.Ok? = null
            var problem: String? = null
            try {
                val name = runCatching {
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()
                when (val result = contentResolver.openInputStream(uri)?.use { RouteFileReader.read(name, it) }) {
                    null -> problem = "The file could not be opened. Try again."
                    is RouteFileReader.Result.Problem -> problem = result.message
                    is RouteFileReader.Result.Ok -> {
                        result.route.save(target)
                        shown = result
                    }
                }
            } catch (e: Exception) {
                Log.w("MainActivity", "Route file could not be read", e)
                problem = "The file could not be read. Copy it to the phone and try again."
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                val ok = shown
                if (ok == null) {
                    AlertDialog.Builder(this).setTitle("Route file not shown").setMessage(problem).setPositiveButton("OK", null).showFit()
                    return@runOnUiThread
                }
                val route = ok.route
                mapView.fileRoute = route
                (route.lines.firstOrNull()?.firstOrNull() ?: route.marks.firstOrNull())?.let { mapView.centerOn(it.lat, it.lon) }
                val count = route.pointCount
                var said = "Route shown: ${route.name.ifEmpty { "route file" }}, $count waypoint${if (count == 1) "" else "s"}."
                if (ok.skipped > 0) said += " ${ok.skipped} left out: no position."
                Toast.makeText(this, said, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showRoute(recenter: Boolean) {
        val points = areaStore.get()
        mapView.setRoute(points)
        if (recenter) recenterOnRoute()
    }

    /** Opens at the first waypoint inside the weather limits (60 S to 90 N); a route that starts
     * further north would otherwise open on a part of the chart with nothing on it. */
    private fun recenterOnRoute() {
        val points = areaStore.get()
        (points.firstOrNull { it.lat in WeatherField.LAT_MIN.toDouble()..WeatherField.LAT_MAX.toDouble() } ?: points.firstOrNull())?.let { mapView.centerOn(it.lat, it.lon) }
    }

    private fun updateCrosshairLabel() {
        val (lat, lon) = mapView.currentCenterLatLon()
        crosshairLabel.text = "Lat ${Coordinates.formatLat(lat)}   Lon ${Coordinates.formatLon(lon)}"
    }

    private fun routeTiles(): List<String> = Tiles.tilesForRoute(areaStore.get().map { Pair(it.lat, it.lon) })

    /** The sea areas of tropical cyclones near the route, from [storms]. */
    private fun cycloneTiles(storms: List<com.trozovka.wxlite.chart.Storm>): List<String> =
        Tiles.cycloneTilesNearRoute(areaStore.get().map { Pair(it.lat, it.lon) }, com.trozovka.wxlite.chart.Storms.positions(storms))

    // ---------- the weather on the phone ----------

    /** Until the weather on the phone is read (a moment): the chart says it is getting the weather, never "press Download". */
    private fun showReadingWeather() {
        hourLabel.text = ""
        prevHourBtn.isEnabled = false
        nextHourBtn.isEnabled = false
        statusView.text = ""
        if (Running.job == null) mapView.progressText = GETTING
    }

    /**
     * Shows what is on the phone. [fresh] = read the storage again (after a download or a delete);
     * otherwise weather opened before in this run of the app is used as it is.
     */
    private fun reloadWeather(keepTime: Long?, fresh: Boolean = true, autoFetch: Boolean = false, pruneOld: Boolean = false) {
        val mine = ++reloadsAsked
        val kept = if (fresh || Kept.tier != tier) null else Kept.book
        val repo = repository
        val landMasks = masks
        val keep = KeepWeather.ofKey(prefs.getString(SettingsActivity.KEY_KEEP, null))
        worker.execute {
            val pruned = if (pruneOld) runCatching { repo.deleteOlderThan(keep.days) }.getOrDefault(0) else 0
            val newBook = (if (pruned > 0) null else kept) ?: repo.index().let { found -> WeatherBook(found, landMasks) { repo.fieldAt(found, it) } }
            val index = newBook.index
            val at = keepTime?.let { index.times.indexOf(it) }?.takeIf { it >= 0 } ?: index.indexNearest(System.currentTimeMillis() / 1000L)
            val time = index.times.getOrNull(at)
            val model = time?.let { newBook.modelAt(it) }
            runOnUiThread {
                if (mine != reloadsAsked || isDestroyed) return@runOnUiThread
                book = newBook
                timeIndex = at
                Kept.book = newBook; Kept.tier = tier; Kept.timeSeconds = time
                mapView.setTracks(emptyList(), emptyList())
                mapView.setWeather(model, !index.isEmpty, time?.let { index.forecastHourAt(it) })
                // The very first time weather is shown the legend is open; after that it waits behind its button.
                if (model != null && !prefs.getBoolean("legend_shown", false)) {
                    mapView.legendOpen = true
                    prefs.edit().putBoolean("legend_shown", true).apply()
                }
                if (pruned > 0) {
                    Toast.makeText(this, "Weather saved more than ${keep.days} days ago was deleted.", Toast.LENGTH_LONG).show()
                }
                // Only when the app opens, once: no weather on the phone (first start, or all deleted) brings the
                // world weather; weather all past its last forecast time is as good as none and is fetched again
                // for the same sea areas. Weather still in date is never refreshed by itself: ship internet is
                // paid by the byte.
                if (autoFetch) {
                    val plan = AutoWeather.plan(index, System.currentTimeMillis() / 1000L, Running.job != null, Kept.autoTried, Kept.autoCancelled)
                    if (plan != AutoWeather.Plan.Nothing) Kept.autoTried = true
                    when (plan) {
                        AutoWeather.Plan.World -> startAllAreas()
                        is AutoWeather.Plan.Again -> startDownload(WeatherArea.SCREEN, plan.tileIds)
                        AutoWeather.Plan.Nothing -> Unit
                    }
                }
                // "Getting the weather" from the opening goes once the weather is read, unless a download now runs.
                if (Running.job == null && mapView.progressText == GETTING) {
                    mapView.progressText = if (Kept.noInternet && index.isEmpty) NO_INTERNET else null
                }
                updateStatus()
                updateTimeControls()
            }
            // The tracks of the lows take every forecast time, so they come a moment after the chart.
            val storms = repository.cachedStormsList()
            val lows = newBook.lowTracks()
            val paths = StormTracks.resolve(storms, lows, index.times)
            runOnUiThread {
                if (book === newBook && !isDestroyed) mapView.setTracks(lows, paths)
            }
        }
    }

    private fun stepTime(delta: Int) {
        val current = book ?: return
        val times = current.index.times
        if (times.isEmpty()) return
        // Free, at the end of its day: say what Pro gives instead of nothing
        if (delta > 0 && timeIndex >= times.size - 1 && tier == ForecastTier.FREE) {
            showProNote()
            return
        }
        timeIndex = (timeIndex + delta).coerceIn(0, times.size - 1)
        updateTimeControls()
        val time = times[timeIndex]
        Kept.timeSeconds = time
        val mine = ++stepsAsked
        worker.execute {
            val model = current.modelAt(time)
            runOnUiThread {
                if (mine == stepsAsked && book === current && !isDestroyed) mapView.setWeather(model, true, current.index.forecastHourAt(time))
            }
        }
    }

    /** Earlier and Later work only when there is a time to go to; before the first download both are off. */
    private fun updateTimeControls() {
        val index = book?.index
        val times = index?.times.orEmpty()
        prevHourBtn.isEnabled = times.isNotEmpty() && timeIndex > 0
        // Free keeps LATER on at its last time: a press there tells what Pro gives
        nextHourBtn.isEnabled = times.isNotEmpty() && (timeIndex < times.size - 1 || tier == ForecastTier.FREE)
        hourLabel.text = if (times.isEmpty()) {
            // while the first weather comes the chart says how far it is; nothing here says otherwise
            if (Running.job != null) "" else "No weather on the phone"
        } else {
            val time = times[timeIndex]
            val hour = index?.forecastHourAt(time)
            StatusText.validText(time) + (if (hour != null && hour > 0) "  (+$hour h)" else "")
        }
    }

    private fun updateStatus() {
        val index = book?.index ?: WeatherIndex(emptyList())
        val status = StatusText.describe(index, repository.note(), System.currentTimeMillis() / 1000L, routeTiles())
        statusView.text = progressText ?: Kept.lastResult?.let { "$it\n$status" } ?: status
        // With no weather the chart itself says what is going on (progress, no internet): said once, not here too.
        statusView.visibility = if (index.isEmpty && mapView.progressText != null) View.GONE else View.VISIBLE
    }

    // ---------- download ----------

    private fun onDownloadPressed() {
        Running.job?.let {
            it.stop()
            // the world weather cancelled: it does not start again by itself until the app is opened anew
            if (Running.area == WeatherArea.WORLD) Kept.autoCancelled = true
            onDownloadProgress("Stopping after this file")
            return
        }
        // No weather on the phone at all (or Try again after no internet): the world weather
        if (book?.index?.isEmpty != false) {
            startAllAreas()
            return
        }
        val b = mapView.visibleBounds()
        // The route row counts the cyclones near the route known so far; the download looks again at the fresh list.
        val route = routeTiles()
        val routeWithCyclones = if (route.isEmpty()) route else (route + cycloneTiles(repository.cachedStormsList())).distinct()
        val choices = DownloadChoices(
            routeWithCyclones, Tiles.tilesForBox(b[0], b[1], b[2], b[3]), tier,
            WeatherArea.ofKey(prefs.getString("download_area", null)),
        )
        if (choices.rows.isEmpty()) {
            Toast.makeText(this, "Move the chart over the sea, or add a route, then press again.", Toast.LENGTH_LONG).show()
            return
        }
        var tapped: Int? = null
        val ask = AlertDialog.Builder(this)
            .setCustomTitle(dialogTitle("Download weather, ${DownloadPlan.daysText(tier)}",
                StatusText.lastDownloadText(repository.note(), book?.index?.runSeconds)))
        // Free on Google Play: more days is one press away here
        if (tier == ForecastTier.FREE && ProShop.current != null) ask.setNeutralButton("Get Pro, 10 days") { _, _ -> buyPro() }
        ask
            .setSingleChoiceItems(choices.rows.map { it.label }.toTypedArray(), choices.first) { _, which -> tapped = which }
            .setPositiveButton("Download") { dialog, _ ->
                // The row is asked from the list itself at this moment, not taken from a remembered tap.
                val marked = (dialog as? AlertDialog)?.listView?.checkedItemPosition ?: -1
                val choice = choices.taken(marked, tapped)
                prefs.edit().putString("download_area", choice.area.key).apply()
                startDownload(choice.area, choice.tileIds)
            }
            .setNegativeButton("Cancel") { _, _ -> Toast.makeText(this, "Nothing downloaded", Toast.LENGTH_SHORT).show() }
            .showFit()
    }

    /** The title of the download choice, with the last download and the age of the weather under it. */
    private fun dialogTitle(title: String, under: String?): View {
        val pad = (24 * resources.displayMetrics.density).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 3)
            addView(TextView(this@MainActivity).apply {
                text = title; textSize = 20f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            if (under != null) addView(TextView(this@MainActivity).apply { text = under; textSize = 13f; alpha = 0.75f; setPadding(0, pad / 4, 0, 0) })
        }
    }

    /** The weather for all sea areas, with the size in the line the chart shows meanwhile. */
    private fun startAllAreas() {
        startDownload(WeatherArea.WORLD, AllAreas.tiles())
    }

    private fun progressWords(area: WeatherArea, done: Int, total: Int): String =
        if (area == WeatherArea.WORLD) AllAreas.progress(tier, done, total)
        else if (total == 0) "Downloading weather" else "Downloading weather: $done of $total files"

    /** Download weather, Stop (route, screen), Cancel (the world weather) or Try again (no internet). */
    private fun downloadLabel(): String = when {
        Running.job != null -> if (Running.area == WeatherArea.WORLD) "Cancel" else "Stop"
        Kept.noInternet -> "Try again"
        else -> DOWNLOAD_LABEL
    }

    private fun startDownload(area: WeatherArea, tiles: List<String>) {
        val keepTime = book?.index?.times?.getOrNull(timeIndex)
        Kept.lastResult = null
        Kept.noInternet = false
        Running.area = area
        onDownloadProgress(progressWords(area, 0, 0))
        val main = Handler(Looper.getMainLooper())
        // Answers go to whichever screen is open then (Running.screen), not to this one: it may have been turned.
        // A route download also takes the sea area of a tropical cyclone near the route.
        val routeNow = areaStore.get().map { Pair(it.lat, it.lon) }
        val extra: (List<com.trozovka.wxlite.chart.Storm>) -> List<String> = if (area == WeatherArea.ROUTE) {
            { storms -> Tiles.cycloneTilesNearRoute(routeNow, com.trozovka.wxlite.chart.Storms.positions(storms)) }
        } else {
            { emptyList() }
        }
        Running.job = repository.download(
            tiles, area,
            extraTiles = extra,
            onProgress = { done, total ->
                main.post {
                    if (Running.job != null) Running.screen?.let { it.onDownloadProgress(it.progressWords(area, done, total)) }
                }
            },
            onDone = { result ->
                main.post {
                    Running.job = null
                    Running.progress = null
                    Running.screen?.onDownloadDone(result, area, keepTime)
                }
            },
        )
        downloadBtn.text = downloadLabel()
    }

    private fun onDownloadProgress(text: String) {
        Running.progress = text
        progressText = text
        mapView.progressText = text
        updateStatus()
    }

    private fun onDownloadDone(result: ForecastRepository.DownloadResult, area: WeatherArea, keepTime: Long?) {
        progressText = null
        mapView.progressText = null
        // The world weather could not come and the phone has none: one plain line on the chart, and Try again.
        // At the next start it is tried again by itself.
        if (result is ForecastRepository.DownloadResult.Failed && area == WeatherArea.WORLD && book?.index?.isEmpty != false) {
            Kept.noInternet = true
            mapView.progressText = NO_INTERNET
        }
        downloadBtn.text = downloadLabel()
        val say = when (result) {
            is ForecastRepository.DownloadResult.Done ->
                if (result.notPublished > 0 && result.files == 0) "No weather is published for that area yet."
                else if (result.files == 0) "The newest weather is already on the phone." else "Weather downloaded."
            is ForecastRepository.DownloadResult.Stopped -> "Download stopped. ${result.done} of ${result.total} files are on the phone."
            is ForecastRepository.DownloadResult.Failed -> "Download did not finish. Check the internet and press Download weather again."
        }
        // Said twice: a short message, and the first line of the status until the next download,
        // so the answer to the press is still there for someone who looked away.
        Kept.lastResult = say
        if (result is ForecastRepository.DownloadResult.Done) prefs.edit().remove(SettingsActivity.KEY_AUTO_DELETED).apply()
        Toast.makeText(this, say, Toast.LENGTH_LONG).show()
        if (result is ForecastRepository.DownloadResult.Done && area == WeatherArea.ROUTE) recenterOnRoute()
        // a fresh forecast opens at the time nearest to now; a cut-off one stays where the user was
        reloadWeather(if (result is ForecastRepository.DownloadResult.Done) null else keepTime)
    }

    /** Free stepped past its 1 day: a short note, with Get Pro where Google Play is. */
    private fun showProNote() {
        val shop = ProShop.current
        val dialog = AlertDialog.Builder(this).setTitle("10-day forecast is Pro")
        if (shop == null) {
            dialog.setMessage("Free shows 1 day. The 10-day forecast is in WX for Seafarers on Google Play.")
                .setPositiveButton("OK", null)
        } else {
            dialog.setMessage("Free shows 1 day. Pro shows 10 days, for one payment.")
                .setPositiveButton("Get Pro") { _, _ -> buyPro() }
                .setNegativeButton("Not now", null)
        }
        dialog.showFit()
    }

    private fun buyPro() {
        val shop = ProShop.current ?: return
        Toast.makeText(this, "Opening Google Play", Toast.LENGTH_SHORT).show()
        shop.buy(this) { said -> if (!isDestroyed) Toast.makeText(this, said, Toast.LENGTH_LONG).show() }
    }

    // ---------- settings and how to use: full pages ----------

    private fun openSettings() {
        startActivityForResult(Intent(this, SettingsActivity::class.java).putExtra(EXTRA_TIER, tier.name), REQUEST_SETTINGS)
    }


    /** The download that is running, kept outside the screen so it lives on when the phone is turned. */
    private object Running {
        var job: ForecastRepository.Job? = null
        var progress: String? = null
        var screen: MainActivity? = null
        var area: WeatherArea? = null
    }

    /** The weather opened for reading, kept outside the screen so a turn of the phone does not read it all again. */
    private object Kept {
        var book: WeatherBook? = null
        var tier: ForecastTier? = null
        var timeSeconds: Long? = null
        /** What the last download ended with, in words. */
        var lastResult: String? = null
        /** The world weather was cancelled in this run of the app: it does not start again by itself. */
        var autoCancelled = false
        /** The world weather failed for want of internet and the phone has none. */
        var noInternet = false
        /** The chart already fetched by itself since the app was opened: once only, never a loop. */
        var autoTried = false
    }

    companion object {
        /** Intent extra: "PAID" or "FREE" (default when absent). */
        const val EXTRA_TIER = "com.trozovka.wxlite.EXTRA_TIER"
        private const val DOWNLOAD_LABEL = "Download weather"
        private const val NO_INTERNET = "Could not get the weather.\nCheck the internet, then press Try again."
        private const val GETTING = "Getting the weather..."
        private val TEAL_BAR = Color.rgb(0, 105, 92)
        private val PANEL = Color.rgb(38, 50, 56)
        private val ON_DARK = Color.rgb(236, 239, 241)

        private const val REQUEST_SET_AREA = 1001
        private const val REQUEST_SETTINGS = 1002
        private const val REQUEST_ROUTE_FILE = 1003

        /** True while a download runs (Settings asks before deleting the weather). */
        fun downloadRunning(): Boolean = Running.job != null
    }
}
