package com.trozovka.wxlite

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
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
import com.trozovka.wxlite.data.AreaStore
import com.trozovka.wxlite.data.DownloadChoices
import com.trozovka.wxlite.data.DownloadPlan
import com.trozovka.wxlite.data.UpdateLink
import com.trozovka.wxlite.data.ForecastRepository
import com.trozovka.wxlite.data.ForecastTier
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
    private lateinit var areaStore: AreaStore
    private lateinit var repository: ForecastRepository
    private lateinit var tier: ForecastTier
    private lateinit var introView: View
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

        tier = if (intent.getStringExtra(EXTRA_TIER) == "PAID") ForecastTier.PAID else ForecastTier.FREE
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

        buildScreen()
        showRoute(recenter = true)
        updateCrosshairLabel()
        showNoWeatherYet()
        // A download keeps running when the phone is turned (the screen is built anew): take it over.
        Running.screen = this
        if (Running.job != null) {
            downloadBtn.text = "Stop"
            progressText = Running.progress
            mapView.progressText = Running.progress
        }
        // After a turn of the phone the weather already opened is used again, at the time that was shown.
        reloadWeather(keepTime = Kept.timeSeconds, fresh = false)
    }

    /** A turn of the phone does not restart the screen where the manifest says so: the panels are laid out anew here. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildScreen()
        updateCrosshairLabel()
        updateTimeControls()
        updateStatus()
        if (Running.job != null) downloadBtn.text = "Stop"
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
            setOnClickListener { showSettingsMenu() }
        }

        val topPanel = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (isLandscape) Gravity.CENTER_VERTICAL else Gravity.NO_GRAVITY
            setPadding(16, if (isLandscape) 0 else 12, 16, if (isLandscape) 0 else 12)
            setBackgroundColor(if (isLandscape) TEAL_BAR else PANEL)
        }

        val routeBtn = Button(this).apply {
            text = "Route"
            setOnClickListener { startActivityForResult(Intent(this@MainActivity, AreaWaypointActivity::class.java), REQUEST_SET_AREA) }
        }
        downloadBtn = Button(this).apply {
            text = DOWNLOAD_LABEL
            setOnClickListener { onDownloadPressed() }
        }
        statusView = TextView(this).apply { textSize = if (isLandscape) 12f else 13f; setTextColor(ON_DARK); setPadding(8, 4, 8, 4) }

        // First start: what the app is, in two lines, and the way to the steps. Gone once weather is on the phone.
        introView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                textSize = 14f
                setTextColor(ON_DARK)
                setPadding(8, 8, 8, 4)
                text = "Weather chart for your voyage, made for slow internet at sea.\nOne small download, then it works offline."
            })
            addView(Button(this@MainActivity).apply {
                text = "How to use"
                setOnClickListener { showHowTo() }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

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
            topPanel.addView(introView)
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
        if (Running.screen === this) Running.screen = null
        worker.shutdown()
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SET_AREA) {
            showRoute(recenter = resultCode == RESULT_OK)
            updateStatus()   // the route may now reach beyond the weather on the phone
        }
    }

    private fun showRoute(recenter: Boolean) {
        val points = areaStore.get()
        mapView.setRoute(points)
        if (recenter) recenterOnRoute()
    }

    /** Opens at the first waypoint inside the weather limits (60 S to 60 N); a route that starts
     * further north would otherwise open on a part of the chart with nothing on it. */
    private fun recenterOnRoute() {
        val points = areaStore.get()
        (points.firstOrNull { it.lat in -60.0..60.0 } ?: points.firstOrNull())?.let { mapView.centerOn(it.lat, it.lon) }
    }

    private fun updateCrosshairLabel() {
        val (lat, lon) = mapView.currentCenterLatLon()
        crosshairLabel.text = "Lat ${Coordinates.formatLat(lat)}   Lon ${Coordinates.formatLon(lon)}"
    }

    private fun routeTiles(): List<String> = Tiles.tilesForRoute(areaStore.get().map { Pair(it.lat, it.lon) })

    // ---------- the weather on the phone ----------

    private fun showNoWeatherYet() {
        hourLabel.text = "No weather on the phone"
        prevHourBtn.isEnabled = false
        nextHourBtn.isEnabled = false
        statusView.text = "No weather on the phone."
    }

    /**
     * Shows what is on the phone. [fresh] = read the storage again (after a download or a delete);
     * otherwise weather opened before in this run of the app is used as it is.
     */
    private fun reloadWeather(keepTime: Long?, fresh: Boolean = true) {
        val mine = ++reloadsAsked
        val kept = if (fresh || Kept.tier != tier) null else Kept.book
        val repo = repository
        val landMasks = masks
        worker.execute {
            val newBook = kept ?: repo.index().let { found -> WeatherBook(found, landMasks) { repo.fieldAt(found, it) } }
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
        nextHourBtn.isEnabled = times.isNotEmpty() && timeIndex < times.size - 1
        hourLabel.text = if (times.isEmpty()) {
            "No weather on the phone"
        } else {
            val time = times[timeIndex]
            val hour = index?.forecastHourAt(time)
            StatusText.validText(time) + (if (hour != null && hour > 0) "  (+$hour h)" else "")
        }
    }

    private fun updateStatus() {
        val index = book?.index ?: WeatherIndex(emptyList())
        introView.visibility = if (index.isEmpty) View.VISIBLE else View.GONE
        val status = StatusText.describe(index, repository.note(), System.currentTimeMillis() / 1000L, routeTiles())
        statusView.text = progressText ?: Kept.lastResult?.let { "$it\n$status" } ?: status
    }

    // ---------- download ----------

    private fun onDownloadPressed() {
        Running.job?.let {
            it.stop()
            onDownloadProgress("Stopping after this file")
            return
        }
        val b = mapView.visibleBounds()
        val choices = DownloadChoices(
            routeTiles(), Tiles.tilesForBox(b[0], b[1], b[2], b[3]), Tiles.all(), tier,
            WeatherArea.ofKey(prefs.getString("download_area", null)),
        )
        var tapped: Int? = null
        AlertDialog.Builder(this)
            .setTitle("Download weather, ${DownloadPlan.daysText(tier)}")
            .setSingleChoiceItems(choices.rows.map { it.label }.toTypedArray(), choices.first) { _, which -> tapped = which }
            .setPositiveButton("Download") { dialog, _ ->
                // The row is asked from the list itself at this moment, not taken from a remembered tap.
                val marked = (dialog as? AlertDialog)?.listView?.checkedItemPosition ?: -1
                val choice = choices.taken(marked, tapped)
                prefs.edit().putString("download_area", choice.area.key).apply()
                startDownload(choice.area, choice.tileIds)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startDownload(area: WeatherArea, tiles: List<String>) {
        val keepTime = book?.index?.times?.getOrNull(timeIndex)
        downloadBtn.text = "Stop"
        Kept.lastResult = null
        onDownloadProgress("Downloading weather")
        val main = Handler(Looper.getMainLooper())
        // Answers go to whichever screen is open then (Running.screen), not to this one: it may have been turned.
        Running.job = repository.download(
            tiles, area,
            onProgress = { done, total ->
                main.post {
                    if (Running.job != null) {
                        Running.screen?.onDownloadProgress(if (total == 0) "Downloading weather" else "Downloading weather: $done of $total files")
                    }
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
        downloadBtn.text = DOWNLOAD_LABEL
        val say = when (result) {
            is ForecastRepository.DownloadResult.Done ->
                if (result.files == 0) "The newest weather is already on the phone." else "Weather downloaded."
            is ForecastRepository.DownloadResult.Stopped -> "Download stopped. ${result.done} of ${result.total} files are on the phone."
            is ForecastRepository.DownloadResult.Failed -> "Download did not finish. Check the internet and press Download weather again."
        }
        // Said twice: a short message, and the first line of the status until the next download,
        // so the answer to the press is still there for someone who looked away.
        Kept.lastResult = say
        Toast.makeText(this, say, Toast.LENGTH_LONG).show()
        if (result is ForecastRepository.DownloadResult.Done && area == WeatherArea.ROUTE) recenterOnRoute()
        // a fresh forecast opens at the time nearest to now; a cut-off one stays where the user was
        reloadWeather(if (result is ForecastRepository.DownloadResult.Done) null else keepTime)
    }

    // ---------- settings ----------

    private fun showSettingsMenu() {
        // "Check for updates" with the installed version in small letters under it
        val updates = android.text.SpannableString("Check for updates\nYou have v${versionName()}").apply {
            val from = indexOf('\n') + 1
            setSpan(android.text.style.RelativeSizeSpan(0.75f), from, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val items = arrayOf<CharSequence>(
            "How to use",
            if (mapView.nightMode) "Day chart" else "Night chart",
            "Delete downloaded weather",
            updates,
            "Suggest an improvement",
            "About",
        )
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showHowTo()
                    1 -> {
                        mapView.nightMode = !mapView.nightMode
                        prefs.edit().putBoolean("chart_night", mapView.nightMode).apply()
                    }
                    2 -> confirmDeleteWeather()
                    3 -> checkForUpdates()
                    4 -> suggestImprovement()
                    else -> showAboutDialog()
                }
            }
            .show()
    }

    /** Opens the page where a newer version would be, outside the app. The app itself fetches nothing for this. */
    private fun checkForUpdates() {
        for (page in UpdateLink.pages(packageName)) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)))
                return
            } catch (e: Exception) {
                // no app for this address: try the next one
            }
        }
        Toast.makeText(this, "No browser found", Toast.LENGTH_LONG).show()
    }

    private fun confirmDeleteWeather() {
        if (Running.job != null) {
            Toast.makeText(this, "A download is running. Press Stop first.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete downloaded weather")
            .setMessage("All weather is removed from the phone. Your route stays. You can download the weather again at any time.")
            .setPositiveButton("Delete") { _, _ ->
                repository.clearCache()
                Toast.makeText(this, "Weather deleted.", Toast.LENGTH_SHORT).show()
                reloadWeather(keepTime = null)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun suggestImprovement() {
        val subject = Uri.encode("${applicationInfo.loadLabel(packageManager)} ${versionName()}")
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL?subject=$subject"))
        try {
            startActivity(mail)
        } catch (e: Exception) {
            Toast.makeText(this, "No mail app on this phone. Write to $EMAIL", Toast.LENGTH_LONG).show()
        }
    }

    private fun showHowTo() {
        val days = if (tier == ForecastTier.PAID) "10 days" else "1 day; Pro gives 10 days"
        val text = """
WHAT IT IS
A weather chart for your voyage that works on very slow internet at sea. One small download gives wind, pressure and tropical cyclones. After that it works offline.

SET UP (once per voyage)
1. Press ROUTE. Press ADD WAYPOINT for each waypoint (up to 50) and enter it in degrees and minutes. Press N/S and E/W to change hemisphere. Press SAVE.
2. Press DOWNLOAD WEATHER while you have any internet. Choose Your route, This screen or Whole world. The size is shown before you start.
3. Read the chart offline.

EVERY DAY
- Press DOWNLOAD WEATHER again for a fresh forecast (new about every 6 hours). Only new files are downloaded. You can press STOP and carry on later.
- < EARLIER and LATER > step through the forecast ($days). The chart opens at the time nearest to now.
- Move the chart with one finger, zoom with two. The position under the crosshair is shown at the bottom.

READING THE CHART
- Blue-black lines = isobars every 4 hPa, with the pressure written on them. 1000 and 1020 are thicker.
- L = low, H = high. X marks the centre, the number is the central pressure.
- Colour = low pressure only: yellow under 1000 hPa, then orange under 992, 984 and 976. Press LATER and watch the colour move.
- Dashed red line from an L = where the low goes in the next forecast times, with a dot at each time. Under the L: its course and speed.
- Red symbol with a red line = tropical cyclone and its track. Dots are the positions at each time; the day and hour (UTC) are written at 00. The symbol moves along the track as you press LATER. The track is the warning centre's forecast when the download has it. The coloured low beside it is the weather model's idea of the same storm, and the two can differ a little.
- Wind barbs: the line points to where the wind comes FROM. Short feather 5 kt, long feather 10 kt, flag 50 kt. Zoom in to see light winds too.
- Purple dashed line = wind of 34 kt and more (gale). Solid purple line = 48 kt and more (storm). The strongest wind is written inside.
- L with a small arrow at 60 N or 60 S = a deep low whose centre is beyond the weather limit.
- Light hatching = no weather downloaded there.
- Box at the top left = valid time (UTC).
- Not shown: weather fronts and waves (not in this data).

LEGEND
Press LEGEND at the bottom left of the chart to see what the colours and lines mean. Press it again to close.

SETTINGS (top right)
Day chart or Night chart. Delete downloaded weather. Check for updates. Suggest an improvement.

GOOD TO KNOW
- Weather is given from 60 S to 60 N. Waypoints further north or south are kept, but there is no weather there.
- Tropical cyclones: NHC (Atlantic, East and Central Pacific) and JTWC (West Pacific, Indian Ocean, Southern Hemisphere).
- Data: NOAA GFS model. This is a planning aid. Always use official forecasts and warnings (NAVTEX, SafetyNET) for safety decisions.
""".trimIndent()
        AlertDialog.Builder(this)
            .setTitle("How to use")
            .setMessage(text)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showAboutDialog() {
        val tierLabel = if (tier == ForecastTier.PAID) "Pro (10-day forecast)" else "Free (1-day forecast)"
        val message = "${applicationInfo.loadLabel(packageManager)} v${versionName()}\n$tierLabel\n\n" +
            "Offline marine weather chart for slow internet at sea. Wind, pressure and tropical cyclones " +
            "from NOAA (GFS model, NHC) and JTWC, drawn on your phone from small data files: no map pictures are downloaded.\n\n" +
            "Made by a Master Mariner for seafarers.\nDeveloper: John Winsome Munar\n" +
            "Website: https://captainmunar.com\nEmail: $EMAIL\nGitHub: github.com/Trozovka\n\n" +
            "Planning aid only. Not a replacement for official forecasts or warnings."
        // The website and the email can be tapped: browser and mail app.
        val linked = android.text.SpannableString(message)
        fun link(shown: String, uri: String) {
            val at = message.indexOf(shown)
            if (at >= 0) linked.setSpan(android.text.style.URLSpan(uri), at, at + shown.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        link(EMAIL, "mailto:$EMAIL")
        link("https://captainmunar.com", "https://captainmunar.com")
        val dialog = AlertDialog.Builder(this)
            .setTitle("About")
            .setMessage(linked)
            .setPositiveButton("Close", null)
            .show()
        dialog.findViewById<android.widget.TextView>(android.R.id.message)?.movementMethod =
            android.text.method.LinkMovementMethod.getInstance()
    }

    /** The download that is running, kept outside the screen so it lives on when the phone is turned. */
    private object Running {
        var job: ForecastRepository.Job? = null
        var progress: String? = null
        var screen: MainActivity? = null
    }

    /** The weather opened for reading, kept outside the screen so a turn of the phone does not read it all again. */
    private object Kept {
        var book: WeatherBook? = null
        var tier: ForecastTier? = null
        var timeSeconds: Long? = null
        /** What the last download ended with, in words. */
        var lastResult: String? = null
    }

    companion object {
        /** Intent extra: "PAID" or "FREE" (default when absent). */
        const val EXTRA_TIER = "com.trozovka.wxlite.EXTRA_TIER"
        private const val DOWNLOAD_LABEL = "Download weather"
        private const val EMAIL = "hello@captainmunar.com"
        private val TEAL_BAR = Color.rgb(0, 105, 92)
        private val PANEL = Color.rgb(38, 50, 56)
        private val ON_DARK = Color.rgb(236, 239, 241)

        private const val REQUEST_SET_AREA = 1001
    }
}
