package com.trozovka.wxlite

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.trozovka.wxlite.chart.CenterType
import com.trozovka.wxlite.chart.Coordinates
import com.trozovka.wxlite.chart.LowPressureTracker
import com.trozovka.wxlite.chart.PressureCenters
import com.trozovka.wxlite.chart.TrackedLow
import com.trozovka.wxlite.data.AreaStore
import com.trozovka.wxlite.data.ForecastRepository
import com.trozovka.wxlite.data.ForecastTier
import com.trozovka.wxlite.data.Tiles
import com.trozovka.wxlite.data.WxlFile
import com.trozovka.wxlite.map.MapCanvasView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen pan/zoom map (MapCanvasView) with a fixed center crosshair
 * (its exact lat/lon shown above the date/time bar), a passage-plan area
 * outline (up to 10 waypoints, set on a separate screen), and forecast
 * date/time controls at the bottom. Offline-first flow unchanged
 * underneath: read from local cache -> explicit sync updates the cache ->
 * render. Everything shown here works with zero connectivity except the
 * Sync button itself.
 *
 * Lives in :core (not the free app's own module) so both wx-lite's free
 * app and the Google Play build launch the exact same screen instead of
 * maintaining two copies -- the only difference between tiers is the
 * [EXTRA_TIER] intent extra, defaulting to FREE when absent (the free
 * app's manifest launches this directly, with no extras). The Google Play build
 * launches it explicitly with EXTRA_TIER=PAID after its own license gate.
 */
class MainActivity : Activity() {
    private lateinit var areaStore: AreaStore
    private lateinit var repository: ForecastRepository
    private lateinit var introView: TextView
    private lateinit var statusView: TextView
    private lateinit var mapView: MapCanvasView
    private lateinit var crosshairLabel: TextView
    private lateinit var hourLabel: TextView
    private lateinit var prevHourBtn: Button
    private lateinit var nextHourBtn: Button

    private var availableHours: List<Int> = emptyList()
    private var currentHourIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val tier = when (intent.getStringExtra(EXTRA_TIER)) {
            "PAID" -> ForecastTier.PAID
            else -> ForecastTier.FREE
        }

        areaStore = AreaStore(this)
        repository = ForecastRepository(this, tier)

        // Portrait's tall-narrow layout (control panel stacked above the
        // map) doesn't fit landscape's short-wide aspect ratio -- reported
        // as the panel eating nearly the whole screen there. The Activity
        // is recreated fresh on every rotation (no configChanges declared),
        // so checking orientation once here and branching layout accordingly
        // is sufficient; no onConfigurationChanged handling needed.
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val root = FrameLayout(this).apply {
            // Newer Android draws apps under the system bars; keep content clear of them.
            fitsSystemWindows = true
            setBackgroundColor(TEAL_BAR)
        }

        mapView = MapCanvasView(this)
        root.addView(mapView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        mapView.onViewportChanged = { updateCrosshairLabel() }
        mapView.nightMode = getSharedPreferences("wx_prefs", MODE_PRIVATE).getBoolean("chart_night", false)

        // Top control panel: opens the passage-plan area screen, syncs,
        // About. Portrait: stacked vertically (was already fine). Landscape:
        // one compact horizontal row instead, so it stays a thin strip
        // rather than consuming most of a short screen's height.
        val topPanel = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setPadding(if (isLandscape) 16 else 24, 12, 16, 12)
            setBackgroundColor(PANEL)
        }

        // Teal header: app name + version, gear opens How to use / About.
        val versionName = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(TEAL_BAR)
            setPadding(32, 18, 16, 18)
            addView(TextView(this@MainActivity).apply {
                text = "${applicationInfo.loadLabel(packageManager)}  v$versionName"
                setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(this@MainActivity).apply {
                text = "\u2699"; textSize = 26f; setTextColor(Color.WHITE); setPadding(24, 0, 24, 0)
                contentDescription = "Settings"
                setOnClickListener { showSettingsMenu() }
            })
        }

        val setAreaBtn = Button(this).apply {
            text = if (isLandscape) "1. Route" else "1. Set your route (up to 10 waypoints)"
            setOnClickListener {
                startActivityForResult(Intent(this@MainActivity, AreaWaypointActivity::class.java), REQUEST_SET_AREA)
            }
        }
        topPanel.addView(setAreaBtn)

        // Syncs every tile that contains a passage-plan waypoint (or the tile
        // under the crosshair if no area is set). Not the centroid: the mean of
        // a spread-out route can fall in open ocean. Not the whole bounding box:
        // that pulls in tiles the route barely touches.
        val syncBtn = Button(this).apply {
            text = SYNC_LABEL
            setOnClickListener {
                val tileIds = tileIdsToSync()
                if (tileIds.isEmpty()) {
                    statusView.text = "Crosshair is outside covered range (60°S-60°N)."
                } else {
                    syncTiles(this, tileIds)
                }
            }
        }
        topPanel.addView(syncBtn)

        // First thing a new user reads: what the app is and the three steps.
        // Shown until the first weather is downloaded, then it makes room for the chart.
        introView = TextView(this).apply {
            textSize = 14f
            setTextColor(ON_DARK)
            setPadding(8, 12, 8, 12)
            text = "Weather chart for your voyage, made for slow internet at sea.\n" +
                "One small download, a few hundred KB, brings wind, pressure and tropical storms for your route. " +
                "After that it works offline and reads like a weather fax.\n" +
                "Why: weather websites do not open on a ship's connection. This shows the next days' weather on your route " +
                "for the cost of one small email attachment.\n" +
                "1. Set your route.  2. Tap Get the weather while you have any internet.  3. Read it offline.\n" +
                "The gear (top right) has How to use."
        }
        if (!isLandscape) topPanel.addView(introView)


        statusView = TextView(this).apply { textSize = 12f; setTextColor(ON_DARK) }
        if (isLandscape) {
            topPanel.addView(
                statusView,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.CENTER_VERTICAL },
            )
        } else {
            topPanel.addView(statusView)
        }

        val topBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(topPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        // Tell the map how much of its top is covered by the panel, so its labels sit below it.
        topBlock.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> mapView.topInsetPx = v.height.toFloat() }
        root.addView(
            topBlock,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.START
            },
        )

        // Bottom bar: crosshair position, then forecast date/time.
        // Portrait: two stacked rows (was already fine). Landscape: the
        // crosshair and hour labels share ONE row instead of stacking, so
        // this panel doesn't also eat vertical space on a short screen.
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, if (isLandscape) 8 else 16, 16, if (isLandscape) 12 else 20)
            setBackgroundColor(PANEL)
        }

        if (isLandscape) {
            val infoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            crosshairLabel = TextView(this).apply { textSize = 12f; gravity = Gravity.CENTER; setTextColor(ON_DARK) }
            hourLabel = TextView(this).apply { textSize = 12f; gravity = Gravity.CENTER; setTextColor(ON_DARK) }
            infoRow.addView(crosshairLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            infoRow.addView(hourLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            bottomBar.addView(infoRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            crosshairLabel = TextView(this).apply { textSize = 14f; gravity = Gravity.CENTER; setTextColor(ON_DARK) }
            bottomBar.addView(crosshairLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

            hourLabel = TextView(this).apply { textSize = 14f; gravity = Gravity.CENTER; setTextColor(ON_DARK) }
            bottomBar.addView(hourLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val hourButtonsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        prevHourBtn = Button(this).apply {
            text = "< Earlier"
            setOnClickListener { stepHour(-1) }
        }
        nextHourBtn = Button(this).apply {
            text = "Later >"
            setOnClickListener { stepHour(1) }
        }
        hourButtonsRow.addView(prevHourBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hourButtonsRow.addView(nextHourBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottomBar.addView(hourButtonsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        root.addView(
            bottomBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM
            },
        )

        setContentView(root)
        loadArea(recenterOnPointOne = true)
        updateCrosshairLabel()
        refreshStatus()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SET_AREA) {
            loadArea(recenterOnPointOne = true)
            // loadArea only updates the area overlay + camera position -- it
            // never touches mapView's rendered wind/pressure tiles. If the
            // user cleared the cache on the Area screen, the map would keep
            // showing whatever WxlFile objects were already loaded into
            // memory (parsed data, unaffected by deleting the underlying
            // files) until something explicitly re-reads the cache. That's
            // exactly the reported bug: cache was genuinely cleared on disk,
            // the screen just never found out. refreshStatus() re-reads the
            // cache and calls renderCurrentHour(), which re-sets mapView's
            // tiles from whatever's actually on disk now.
            refreshStatus()
        }
    }

    private fun loadArea(recenterOnPointOne: Boolean) {
        mapView.setArea(areaStore.get())
        if (recenterOnPointOne) {
            recenterOnFirstAreaPoint()
        }
    }

    /** Recenters on the first FILLED waypoint, not literally list index 0
     * -- if point #1's row was left blank but #2 onward are filled, the
     * area is still valid and should still recenter, on #2. */
    private fun recenterOnFirstAreaPoint() {
        // Open at the first waypoint inside the weather coverage (60 S to 60 N); a route that starts
        // further north (e.g. Murmansk) would otherwise open on an empty part of the chart.
        val points = areaStore.get().filterNotNull()
        (points.firstOrNull { it.lat in -60.0..60.0 } ?: points.firstOrNull())?.let { mapView.centerOn(it.lat, it.lon) }
    }

    private fun updateCrosshairLabel() {
        val (lat, lon) = mapView.currentCenterLatLon()
        crosshairLabel.text = "Lat = ${Coordinates.formatLat(lat)}, Lon = ${Coordinates.formatLon(lon)}"
    }

    /** The distinct tile(s) each passage-plan waypoint actually falls in;
     * falls back to the tile under the crosshair if no area is set. */
    private fun tileIdsToSync(): List<String> {
        val points = areaStore.get().filterNotNull()
        if (points.isNotEmpty()) {
            val tileIds = Tiles.tilesFor(points.map { Pair(it.lat, it.lon) })
            if (tileIds.isNotEmpty()) return tileIds
        }
        val (lat, lon) = mapView.currentCenterLatLon()
        return listOfNotNull(Tiles.tileForPosition(lat, lon))
    }

    private fun syncTiles(button: Button, tileIds: List<String>) {
        button.isEnabled = false
        val total = tileIds.size
        var completed = 0
        button.text = if (total > 1) "Getting the weather 0/$total..." else "Getting the weather..."
        for (tileId in tileIds) {
            repository.sync(tileId) {
                runOnUiThread {
                    completed++
                    if (completed < total) {
                        button.text = "Getting the weather $completed/$total..."
                    } else {
                        button.text = SYNC_LABEL
                        button.isEnabled = true
                        // Recenter on the area's first point once sync
                        // finishes -- previously this only happened when
                        // the area was first saved, so panning away
                        // afterward (or a route spanning several tiles at
                        // once) left the camera showing whatever it
                        // happened to be showing, unrelated to what was
                        // just synced. A no-op when no area is set (falls
                        // back to a no-op empty list).
                        recenterOnFirstAreaPoint()
                        refreshStatus()
                    }
                }
            }
        }
    }

    private fun showSettingsMenu() {
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(arrayOf("How to use", if (mapView.nightMode) "Chart: switch to Day (fax, white)" else "Chart: switch to Night (dark)", "About")) { _, which ->
                when (which) {
                    0 -> showHowTo()
                    1 -> {
                        mapView.nightMode = !mapView.nightMode
                        getSharedPreferences("wx_prefs", MODE_PRIVATE).edit().putBoolean("chart_night", mapView.nightMode).apply()
                    }
                    else -> showAboutDialog()
                }
            }
            .show()
    }

    private fun showHowTo() {
        val days = if (intent.getStringExtra(EXTRA_TIER) == "PAID") "10 days" else "1 day; Pro gives 10 days"
        val text = """
WHAT IT IS
A weather chart for your voyage that works on very slow internet at sea. One small download (a few hundred KB) gives wind, pressure and tropical cyclones, then it works offline.

SET UP (once per voyage)
1. Tap SET YOUR ROUTE. Enter up to 10 waypoints of your route in degrees and minutes. Tap N/S and E/W to switch hemisphere.
2. Tap SAVE AND BACK TO MAIN. The chart opens at your first waypoint inside the weather coverage.
3. Tap GET THE WEATHER while you have any internet. Only the areas your waypoints touch are downloaded.

EVERY DAY
- Tap Get the weather again for a fresh forecast (new data about every 6 hours).
- < EARLIER and LATER > step through the forecast ($days).
- Move the chart with one finger, zoom with two. The crosshair position is shown at the bottom.

READING THE CHART (like a weather fax)
- Lines = isobars every 4 hPa. Labels give the last two digits: 08 = 1008, 12 = 1012.
- H = high, L = low. X marks the centre, the underlined number is the central pressure.
- Wind barbs: the line points to where the wind comes FROM. Half feather 5 kt, full feather 10 kt, flag 50 kt. Only Force 5 (17 kt) and above are drawn.
- Thick arrow from an L = where the low is heading, with its speed in knots.
- L with a small arrow at the 60 N or 60 S edge = a deep low whose centre is beyond the data limit.
- GALE 34-47 kt, STORM 48-63 kt, HURCN or TYPHOON 64 kt and more = strongest wind near that low.
- Ring with two arms = tropical cyclone, worldwide (NHC: Atlantic and East/Central Pacific; JTWC: West Pacific typhoons, Indian Ocean, Southern Hemisphere).
- Box at the top left = valid time (UTC) and forecast step.
- Not shown: weather fronts and waves (not in this data).

DAY AND NIGHT
Settings > Chart: Day (white, like a fax) or Night (dark, easy on the eyes on the bridge at night).

GOOD TO KNOW
- Coverage 60 S to 60 N. Waypoints further north or south are kept, but there is no weather data there.
- Data: NOAA GFS model and NHC. This is a planning aid. Always use official forecasts and warnings (NAVTEX, SafetyNET) for safety decisions.
""".trimIndent()
        AlertDialog.Builder(this)
            .setTitle("How to use")
            .setMessage(text)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showAboutDialog() {
        val tierLabel = if (intent.getStringExtra(EXTRA_TIER) == "PAID") "Pro (10-day forecast)" else "Free (1-day forecast)"
        val versionName = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val message = "${applicationInfo.loadLabel(packageManager)} v$versionName\n$tierLabel\n\n" +
            "Offline marine weather chart for slow internet at sea. Wind, pressure and tropical cyclones " +
            "from NOAA (GFS model and NHC), drawn on your phone from one small file: no map pictures are downloaded.\n\n" +
            "Made by a Master Mariner for seafarers.\nDeveloper: John Winsome Munar\n" +
            "Website: captainmunar.com\nEmail: hello@captainmunar.com\nGitHub: github.com/Trozovka\n\n" +
            "Planning aid only. Not a replacement for official forecasts or warnings."
        // The website and the email can be tapped: browser and mail app.
        val linked = android.text.SpannableString(message)
        fun link(shown: String, uri: String) {
            val at = message.indexOf(shown)
            if (at >= 0) linked.setSpan(android.text.style.URLSpan(uri), at, at + shown.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        link("hello@captainmunar.com", "mailto:hello@captainmunar.com")
        link("captainmunar.com", "https://captainmunar.com")
        val dialog = AlertDialog.Builder(this)
            .setTitle("About")
            .setMessage(linked)
            .setPositiveButton("Close", null)
            .show()
        dialog.findViewById<android.widget.TextView>(android.R.id.message)?.movementMethod =
            android.text.method.LinkMovementMethod.getInstance()
    }

    private fun stepHour(delta: Int) {
        if (availableHours.isEmpty()) return
        currentHourIndex = (currentHourIndex + delta).coerceIn(0, availableHours.size - 1)
        renderCurrentHour()
    }

    private fun refreshStatus() {
        availableHours = repository.availableHoursAnyTile()
        currentHourIndex = currentHourIndex.coerceIn(0, (availableHours.size - 1).coerceAtLeast(0))

        val lastSync = repository.lastSyncedAtMillis()
        val syncText = if (lastSync > 0) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(lastSync))
        } else {
            "never"
        }
        val areas = repository.cachedTileIds().size
        statusView.text = if (areas == 0) {
            "No weather downloaded yet."
        } else {
            "Weather for $areas sea area${if (areas == 1) "" else "s"} | Forecast hours: ${availableHours.size} | Got: $syncText"
        }
        if (::introView.isInitialized) introView.visibility = if (areas == 0) android.view.View.VISIBLE else android.view.View.GONE

        mapView.setStorms(repository.cachedStormsList())

        updateHourControlsEnabled()
        renderCurrentHour()
    }

    /** Matches each low-pressure center at the current hour to its
     * counterpart at the NEXT cached hour (same tile) to compute a
     * movement arrow -- this is what actually changes as the user steps
     * through forecast hours, per the operator's explicit ask, since a
     * low's direction of travel genuinely shifts hour to hour. Falls back
     * to no arrows if the next hour isn't cached for a given tile (can't
     * determine movement from a single snapshot). */
    private fun computeLowPressureTracks(tilesForHour: Map<String, WxlFile>): List<TrackedLow> {
        val nextHour = availableHours.getOrNull(currentHourIndex + 1) ?: return emptyList()
        val tilesForNextHour = repository.cachedFilesForHour(nextHour)

        val tracks = mutableListOf<TrackedLow>()
        for ((tileId, file) in tilesForHour) {
            val nextFile = tilesForNextHour[tileId] ?: continue
            val currentLows = PressureCenters.find(file.pressureGrid())
                .filter { it.type == CenterType.LOW }
                .map { file.latLonAt(it.row, it.col) }
            val nextLows = PressureCenters.find(nextFile.pressureGrid())
                .filter { it.type == CenterType.LOW }
                .map { nextFile.latLonAt(it.row, it.col) }
            val hour = availableHours[currentHourIndex]
            tracks.addAll(LowPressureTracker.track(currentLows, nextLows, hoursBetween = (nextHour - hour).toDouble()))
        }
        return tracks
    }

    private fun updateHourControlsEnabled() {
        prevHourBtn.isEnabled = availableHours.isNotEmpty() && currentHourIndex > 0
        nextHourBtn.isEnabled = availableHours.isNotEmpty() && currentHourIndex < availableHours.size - 1
    }

    private fun renderCurrentHour() {
        if (availableHours.isEmpty()) {
            hourLabel.text = "No weather yet: tap Get the weather"
            mapView.setTiles(emptyList())
            mapView.setLowPressureTracks(emptyList())
            updateHourControlsEnabled()
            return
        }

        val hour = availableHours[currentHourIndex]
        // Render every tile that's been synced for this hour, across the
        // whole world, not just whichever tile the crosshair is over.
        val tilesForHour = repository.cachedFilesForHour(hour)
        mapView.setTiles(tilesForHour.values.toList())
        mapView.setLowPressureTracks(computeLowPressureTracks(tilesForHour))
        mapView.forecastHour = hour

        // Every tile for a given hour shares the same forecast valid time
        // (same run), so any one of them gives the right date/time label.
        val anyFile = tilesForHour.values.firstOrNull()
        if (anyFile != null) {
            val validDate = SimpleDateFormat("MMM d, HH:mm 'UTC'", Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(Date(anyFile.validTimeSeconds * 1000))
            hourLabel.text = "+${hour}h — $validDate"
        } else {
            hourLabel.text = "+${hour}h (file missing)"
        }
        updateHourControlsEnabled()
    }

    companion object {
        /** Intent extra: "PAID" or "FREE" (default when absent). */
        const val EXTRA_TIER = "com.trozovka.wxlite.EXTRA_TIER"
        private const val SYNC_LABEL = "2. Get the weather (needs internet)"
        private val TEAL_BAR = Color.rgb(0, 105, 92)
        private val PANEL = Color.argb(230, 38, 50, 56)
        private val ON_DARK = Color.rgb(236, 239, 241)

        private const val REQUEST_SET_AREA = 1001
    }
}
