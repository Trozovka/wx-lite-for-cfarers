package com.trozovka.wxlite

import android.content.Context
import android.content.res.Configuration

/**
 * Tablets: the pages were laid out for a phone, so on a big screen they looked thin and empty.
 * Here everything is drawn larger (as if the screen were about 480 dp wide), so a tablet shows
 * the same page as a phone, only bigger. Phones are not touched.
 */
object TabletFit {
    private const val TARGET_DP = 480f

    fun wrap(base: Context): Context {
        val c = base.resources.configuration
        val sw = c.smallestScreenWidthDp
        if (sw < 600 || sw == Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED) return base
        val k = (sw / TARGET_DP).coerceIn(1f, 1.7f)
        val delta = Configuration().apply { densityDpi = (c.densityDpi * k).toInt() }
        return base.createConfigurationContext(delta)
    }
}

/**
 * On a tablet the pages are drawn larger, but Android sizes a pop-up window by the real screen,
 * so its right side was cut off. Here the window is made 90 % of the screen width upright, 60 %
 * sideways, which fits the larger drawing. Phones: shown as before.
 */
fun android.app.AlertDialog.Builder.showFit(): android.app.AlertDialog {
    val d = show()
    val c = context.applicationContext.resources.configuration
    if (c.smallestScreenWidthDp >= 600) {
        val px = context.applicationContext.resources.displayMetrics.widthPixels
        val share = if (c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 0.6f else 0.9f
        d.window?.setLayout((px * share).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    return d
}
