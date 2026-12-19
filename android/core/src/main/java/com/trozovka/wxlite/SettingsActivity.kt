package com.trozovka.wxlite

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.trozovka.wxlite.chart.ChartUnits
import com.trozovka.wxlite.chart.PressureUnit
import com.trozovka.wxlite.chart.WindUnit
import com.trozovka.wxlite.data.AreaStore
import com.trozovka.wxlite.data.Backup
import com.trozovka.wxlite.data.BackupData
import com.trozovka.wxlite.data.ForecastRepository
import com.trozovka.wxlite.data.ForecastTier
import com.trozovka.wxlite.data.KeepWeather
import com.trozovka.wxlite.data.RouteFile
import com.trozovka.wxlite.data.StatusText
import com.trozovka.wxlite.data.UpdateLink

/**
 * Settings: a full page of button rows, the same as in the other apps of the series.
 * What changes the chart is told back to the chart page when this page closes.
 */
class SettingsActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(TabletFit.wrap(base))

    private val prefs by lazy { getSharedPreferences("wx_prefs", MODE_PRIVATE) }
    private lateinit var tier: ForecastTier
    private var deleted = false
    /** Settings, waypoints or route file were replaced: the chart page reads them again. */
    private var restored = false

    private val proListener: (Boolean) -> Unit = { if (!isDestroyed) build() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deleted = savedInstanceState?.getBoolean(KEY_DELETED) ?: false
        restored = savedInstanceState?.getBoolean(KEY_RESTORED) ?: false
        tellChart()
        build()
        ProShop.current?.addListener(proListener)
    }

    override fun onDestroy() {
        ProShop.current?.removeListener(proListener)
        super.onDestroy()
    }

    /**
     * The page, top to bottom, in the order all the apps of the series use: How to use, Night chart,
     * units (Wind speed, Pressure), the weather on the phone (Delete downloaded weather, Delete old weather
     * by itself), Remove the route file, Backup everything, Restore, the forecast you have (Get Pro and
     * Restore purchase, or Pro), Check for updates, Suggest an improvement, About.
     * Each thing is said once: the version only under Check for updates, the email only under Suggest.
     */
    private fun build() {
        val shop = ProShop.current
        tier = if (intent.getStringExtra(MainActivity.EXTRA_TIER) == "PAID" || shop?.isPro == true) ForecastTier.PAID else ForecastTier.FREE
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val name = applicationInfo.loadLabel(packageManager).toString()
        val column = Pages.page(this, "Settings")

        Pages.row(this, column, "How to use", null) { openHowTo() }
        lateinit var nightLine: android.widget.TextView
        nightLine = Pages.row(this, column, "Night chart", nightText()) {
            val night = !prefs.getBoolean(KEY_NIGHT, false)
            prefs.edit().putBoolean(KEY_NIGHT, night).apply()
            nightLine.text = nightText()
            Toast.makeText(this, if (night) "Night chart on" else "Day chart on", Toast.LENGTH_SHORT).show()
        }
        lateinit var windLine: android.widget.TextView
        windLine = Pages.row(this, column, "Wind speed", units().wind.label) {
            pick("Wind speed", WindUnit.values().map { it.label }, units().wind.ordinal) { i ->
                prefs.edit().putString(KEY_WIND, WindUnit.values()[i].key).apply()
                windLine.text = units().wind.label
            }
        }
        lateinit var pressureLine: android.widget.TextView
        pressureLine = Pages.row(this, column, "Pressure", units().pressure.label) {
            pick("Pressure", PressureUnit.values().map { it.label }, units().pressure.ordinal) { i ->
                prefs.edit().putString(KEY_PRESSURE, PressureUnit.values()[i].key).apply()
                pressureLine.text = units().pressure.label
            }
        }
        val last = StatusText.lastDownloadText(ForecastRepository(applicationContext, tier).note(), null)
        Pages.row(this, column, "Delete downloaded weather", "Your route stays." + (last?.let { " $it" } ?: "")) { confirmDelete() }
        lateinit var keepLine: android.widget.TextView
        keepLine = Pages.row(this, column, "Delete old weather by itself", keep().label) {
            pick("Delete old weather by itself", KeepWeather.values().map { it.label }, keep().ordinal) { i ->
                prefs.edit().putString(KEY_KEEP, KeepWeather.values()[i].key).apply()
                keepLine.text = keep().label
            }
        }
        lateinit var routeLine: android.widget.TextView
        routeLine = Pages.row(this, column, "Remove the route file", routeFileText()) { confirmRemoveRoute { routeLine.text = routeFileText() } }
        Pages.row(this, column, "Backup everything", "Settings, typed waypoints and route file, in one file you save") { startBackup() }
        Pages.row(this, column, "Restore", "From a backup file. You see what it holds first.") { startRestore() }
        when {
            tier == ForecastTier.PAID -> Pages.panel(this, column, "Pro: 10-day forecast", "Thank you for your support")
            shop != null -> {
                val priceLine = Pages.row(this, column, "Get Pro", "You have Free: 1 day. Pro: 10 days, one payment.") {
                    Toast.makeText(this, "Opening Google Play", Toast.LENGTH_SHORT).show()
                    shop.buy(this) { said -> if (!isDestroyed) Toast.makeText(this, said, Toast.LENGTH_LONG).show() }
                }
                shop.price { price ->
                    if (price != null && !isDestroyed) priceLine.text = "You have Free: 1 day. Pro: 10 days, one payment of $price."
                }
                Pages.row(this, column, "Restore purchase", "Bought Pro before, on this Google account") {
                    Toast.makeText(this, "Asking Google Play", Toast.LENGTH_SHORT).show()
                    shop.restore { said -> if (!isDestroyed) Toast.makeText(this, said, Toast.LENGTH_LONG).show() }
                }
            }
            else -> Pages.panel(this, column, "Free: 1-day forecast", "The 10-day forecast is in the Google Play version")
        }
        Pages.row(this, column, "Check for updates", "You have v$version") { checkForUpdates() }
        Pages.row(this, column, "Suggest an improvement", "By email to $EMAIL") { suggest(name, version) }

        Pages.heading(this, column, "ABOUT", topDp = 16f)
        Pages.line(this, column, "Weather chart for your voyage, made for slow internet at sea. Wind, pressure and " +
            "tropical cyclones from NOAA (GFS, NHC) and JTWC, drawn on your phone from small data files.", 15f)
        val contact = "Made by a Master Mariner for seafarers.\nDeveloper: John Winsome Munar\nWebsite: $WEBSITE\nGitHub: github.com/Trozovka"
        val linked = SpannableString(contact).apply {
            val at = contact.indexOf(WEBSITE)
            if (at >= 0) setSpan(URLSpan(WEBSITE), at, at + WEBSITE.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        Pages.line(this, column, linked, 15f).apply {
            movementMethod = LinkMovementMethod.getInstance()
            setLinkTextColor(Pages.TEAL_TEXT)
        }
        Pages.line(this, column, "Planning aid only. Not a replacement for official forecasts or warnings.", 13f, Pages.QUIET)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_DELETED, deleted)
        outState.putBoolean(KEY_RESTORED, restored)
    }

    private fun units(): ChartUnits = unitsOf(prefs)

    private fun openHowTo() {
        startActivity(Intent(this, HowToActivity::class.java).putExtra(MainActivity.EXTRA_TIER, tier.name))
    }

    // ---------- backup and restore ----------

    /** What the app holds now: settings, typed waypoints, route file. Never the weather, never the Pro purchase. */
    private fun present(): BackupData = BackupData(
        settings = Backup.SETTINGS.keys.filter { prefs.contains(it) }.associateWith { prefs.all[it].toString() },
        waypoints = AreaStore(this).get(),
        routeFile = RouteFile.load(routeFileOf(this)),
    )

    private fun startBackup() {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val save = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
            .putExtra(Intent.EXTRA_TITLE, "wx-for-seafarers-backup-$day.txt")
        try {
            startActivityForResult(save, REQUEST_BACKUP)
        } catch (e: Exception) {
            Toast.makeText(this, "No way to save files on this phone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startRestore() {
        val open = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(open, REQUEST_RESTORE)
        } catch (e: Exception) {
            Toast.makeText(this, "No file picker on this phone.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_BACKUP && requestCode != REQUEST_RESTORE) return
        if (resultCode != RESULT_OK || uri == null) {
            Toast.makeText(this, if (requestCode == REQUEST_BACKUP) "No backup saved" else "Nothing restored", Toast.LENGTH_SHORT).show()
            return
        }
        if (requestCode == REQUEST_BACKUP) writeBackup(uri) else readBackup(uri)
    }

    /** Writes the backup off the screen's thread and says what went into it. */
    private fun writeBackup(uri: Uri) {
        Toast.makeText(this, "Saving the backup", Toast.LENGTH_SHORT).show()
        val holds = present()
        Thread {
            val said = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(Backup.write(holds).toByteArray()) }
                    ?: throw IllegalStateException("no output")
                "Backup saved: ${Backup.describe(holds)}"
            } catch (e: Exception) {
                "The backup could not be saved. Choose another place and try again."
            }
            runOnUiThread { if (!isDestroyed) Toast.makeText(this, said, Toast.LENGTH_LONG).show() }
        }.start()
    }

    /** Reads the picked file off the screen's thread, then shows what it holds and asks before replacing. */
    private fun readBackup(uri: Uri) {
        Toast.makeText(this, "Reading the backup", Toast.LENGTH_SHORT).show()
        Thread {
            val found = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = ByteArray(Backup.MAX_BYTES + 1)
                    var n = 0
                    while (n < bytes.size) {
                        val got = input.read(bytes, n, bytes.size - n)
                        if (got < 0) break
                        n += got
                    }
                    if (n > Backup.MAX_BYTES) null else Backup.read(String(bytes, 0, n, Charsets.UTF_8))
                }
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (found == null) {
                    AlertDialog.Builder(this).setTitle("Nothing restored")
                        .setMessage("This is not a backup of WX for Seafarers. Pick the file made with Backup everything.")
                        .setPositiveButton("OK", null).showFit()
                    return@runOnUiThread
                }
                AlertDialog.Builder(this)
                    .setTitle("Restore this backup?")
                    .setMessage("It holds ${Backup.describe(found)}\n\nIt replaces your present settings, typed waypoints and route file. " +
                        "A copy of them is kept first, and Undo puts them back.")
                    .setPositiveButton("Restore") { _, _ -> restore(found) }
                    .setNegativeButton("Cancel") { _, _ -> Toast.makeText(this, "Nothing restored", Toast.LENGTH_SHORT).show() }
                    .showFit()
            }
        }.start()
    }

    /** Replaces everything with [data], after a copy of the present data is kept. Undo puts the copy back. */
    private fun restore(data: BackupData) {
        val before = present()
        runCatching {
            val copy = java.io.File(filesDir, BEFORE_RESTORE)
            val tmp = java.io.File(filesDir, "$BEFORE_RESTORE.part")
            tmp.writeText(Backup.write(before))
            if (!tmp.renameTo(copy)) { copy.delete(); tmp.renameTo(copy) }
        }
        val ok = runCatching { apply(data) }.isSuccess
        build()
        if (!ok) {
            runCatching { apply(before) }
            build()
            Toast.makeText(this, "The backup could not be restored. Nothing was changed.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Restored")
            .setMessage(Backup.describe(data))
            .setPositiveButton("OK", null)
            .setNegativeButton("Undo") { _, _ ->
                apply(before)
                build()
                Toast.makeText(this, "Put back as before", Toast.LENGTH_SHORT).show()
            }
            .showFit()
    }

    private fun apply(data: BackupData) {
        val editor = prefs.edit()
        for ((key, onOff) in Backup.SETTINGS) {
            val value = data.settings[key]
            when {
                value == null -> editor.remove(key)
                onOff -> editor.putBoolean(key, value == "true")
                else -> editor.putString(key, value)
            }
        }
        editor.apply()
        AreaStore(this).save(data.waypoints)
        val file = routeFileOf(this)
        data.routeFile?.save(file) ?: file.delete()
        restored = true
        tellChart()
    }

    private fun keep(): KeepWeather = KeepWeather.ofKey(prefs.getString(KEY_KEEP, null))

    /** A short list to choose one from; the choice is kept at once and said in a short message. */
    private fun pick(title: String, rows: List<String>, current: Int, chosen: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(rows.toTypedArray(), current) { dialog, which ->
                chosen(which)
                Toast.makeText(this, "$title: ${rows[which]}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .showFit()
    }

    /** The route file shown on the chart, in a few words. Read once when the page opens: it is a small file. */
    private fun routeFileText(): String {
        val route = RouteFile.load(routeFileOf(this)) ?: return "No route file on the chart. Open one with Route on the chart page."
        val count = route.pointCount
        return "${route.name.ifEmpty { "Route file" }}, $count waypoint${if (count == 1) "" else "s"}. Your typed waypoints stay."
    }

    private fun confirmRemoveRoute(done: () -> Unit) {
        val file = routeFileOf(this)
        if (!file.exists()) {
            Toast.makeText(this, "No route file to remove. Open one with Route on the chart page.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Remove the route file from the chart?")
            .setMessage("The file itself stays where it is on the phone. Your typed waypoints stay.")
            .setPositiveButton("Remove") { _, _ ->
                file.delete()
                done()
                Toast.makeText(this, "Route file removed from the chart", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> Toast.makeText(this, "Nothing removed", Toast.LENGTH_SHORT).show() }
            .showFit()
    }

    private fun nightText() = if (prefs.getBoolean(KEY_NIGHT, false)) "On: light lines on dark" else "Off: dark lines on light"

    /** The chart page reads this when Settings closes. */
    private fun tellChart() {
        setResult(RESULT_OK, Intent().putExtra(RESULT_DELETED, deleted).putExtra(RESULT_RESTORED, restored))
    }

    private fun confirmDelete() {
        if (MainActivity.downloadRunning()) {
            Toast.makeText(this, "A download is running. Press Stop first.", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete downloaded weather?")
            .setMessage("Your route stays. You can download again at any time.")
            .setPositiveButton("Delete") { _, _ ->
                ForecastRepository(applicationContext, tier).clearCache()
                // deleted by hand: the world weather may come by itself again, as before
                prefs.edit().remove(KEY_AUTO_DELETED).apply()
                deleted = true
                tellChart()
                Toast.makeText(this, "Weather deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> Toast.makeText(this, "Nothing deleted", Toast.LENGTH_SHORT).show() }
            .showFit()
    }

    /** Opens the page where a newer version would be, outside the app. The app fetches nothing for this. */
    private fun checkForUpdates() {
        for (page in UpdateLink.pages(packageName)) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page)))
                Toast.makeText(this, "Opening the app page", Toast.LENGTH_SHORT).show()
                return
            } catch (e: Exception) {
                // no app for this address: try the next one
            }
        }
        Toast.makeText(this, "No browser found", Toast.LENGTH_LONG).show()
    }

    private fun suggest(name: String, version: String) {
        val subject = Uri.encode("$name $version")
        try {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL?subject=$subject")))
            Toast.makeText(this, "Opening your mail app", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "No mail app on this phone. Write to $EMAIL", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val RESULT_DELETED = "com.trozovka.wxlite.WEATHER_DELETED"
        const val RESULT_RESTORED = "com.trozovka.wxlite.RESTORED"
        private const val REQUEST_BACKUP = 2001
        private const val REQUEST_RESTORE = 2002
        /** The copy of the data from before the last Restore, kept in the app's own storage. */
        private const val BEFORE_RESTORE = "before-restore.txt"
        const val KEY_NIGHT = "chart_night"
        const val KEY_WIND = "wind_unit"
        const val KEY_PRESSURE = "pressure_unit"
        /** Days to keep downloaded weather ("7", "14", "30", "never"). */
        const val KEY_KEEP = "keep_weather_days"
        /** No longer set (from 1.2.10 the chart fetches by itself when all weather is old): only cleared, for phones that still have it. */
        const val KEY_AUTO_DELETED = "weather_auto_deleted"

        /** Where the route opened from a file is kept: the app's own storage, never backed up to the internet. */
        fun routeFileOf(context: android.content.Context): java.io.File = java.io.File(context.filesDir, "route-file.txt")

        /** The units chosen in Settings: knots and hPa until something else is chosen. */
        fun unitsOf(prefs: android.content.SharedPreferences): ChartUnits =
            ChartUnits(WindUnit.ofKey(prefs.getString(KEY_WIND, null)), PressureUnit.ofKey(prefs.getString(KEY_PRESSURE, null)))
        private const val KEY_DELETED = "deleted"
        private const val KEY_RESTORED = "restored"
        private const val EMAIL = "hello@captainmunar.com"
        private const val WEBSITE = "https://captainmunar.com"
    }
}
