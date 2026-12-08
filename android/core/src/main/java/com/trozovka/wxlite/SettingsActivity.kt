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
import com.trozovka.wxlite.data.ForecastRepository
import com.trozovka.wxlite.data.ForecastTier
import com.trozovka.wxlite.data.UpdateLink

/**
 * Settings: a full page of button rows, the same as in the other apps of the series.
 * What changes the chart is told back to the chart page when this page closes.
 */
class SettingsActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("wx_prefs", MODE_PRIVATE) }
    private lateinit var tier: ForecastTier
    private var deleted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tier = if (intent.getStringExtra(MainActivity.EXTRA_TIER) == "PAID") ForecastTier.PAID else ForecastTier.FREE
        deleted = savedInstanceState?.getBoolean(KEY_DELETED) ?: false
        tellChart()
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val name = applicationInfo.loadLabel(packageManager).toString()
        val column = Pages.page(this, "Settings")

        Pages.row(this, column, "How to use", null) {
            startActivity(Intent(this, HowToActivity::class.java).putExtra(MainActivity.EXTRA_TIER, tier.name))
        }
        lateinit var nightLine: android.widget.TextView
        nightLine = Pages.row(this, column, "Night chart", nightText()) {
            val night = !prefs.getBoolean(KEY_NIGHT, false)
            prefs.edit().putBoolean(KEY_NIGHT, night).apply()
            nightLine.text = nightText()
            Toast.makeText(this, if (night) "Night chart on" else "Day chart on", Toast.LENGTH_SHORT).show()
        }
        Pages.row(this, column, "Delete downloaded weather", "Your route stays") { confirmDelete() }
        Pages.row(this, column, "Check for updates", "You have v$version") { checkForUpdates() }
        Pages.row(this, column, "Suggest an improvement", "By email to $EMAIL") { suggest(name, version) }

        Pages.heading(this, column, "ABOUT", topDp = 16f)
        val tierText = if (tier == ForecastTier.PAID) "Pro, 10-day forecast" else "Free, 1-day forecast"
        Pages.line(this, column, "$name v$version\n$tierText", 15f)
        Pages.line(this, column, "Wind, pressure and tropical cyclones from NOAA (GFS, NHC) and JTWC, drawn on your phone from small data files.", 15f)
        val contact = "Made by a Master Mariner for seafarers.\nDeveloper: John Winsome Munar\nWebsite: $WEBSITE\nEmail: $EMAIL\nGitHub: github.com/Trozovka"
        val linked = SpannableString(contact).apply {
            fun link(shown: String, uri: String) {
                val at = contact.indexOf(shown)
                if (at >= 0) setSpan(URLSpan(uri), at, at + shown.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            link(WEBSITE, WEBSITE)
            link(EMAIL, "mailto:$EMAIL")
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
    }

    private fun nightText() = if (prefs.getBoolean(KEY_NIGHT, false)) "On: light lines on dark" else "Off: dark lines on light"

    /** The chart page reads this when Settings closes. */
    private fun tellChart() {
        setResult(RESULT_OK, Intent().putExtra(RESULT_DELETED, deleted))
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
                deleted = true
                tellChart()
                Toast.makeText(this, "Weather deleted", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> Toast.makeText(this, "Nothing deleted", Toast.LENGTH_SHORT).show() }
            .show()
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
        const val KEY_NIGHT = "chart_night"
        private const val KEY_DELETED = "deleted"
        private const val EMAIL = "hello@captainmunar.com"
        private const val WEBSITE = "https://captainmunar.com"
    }
}
