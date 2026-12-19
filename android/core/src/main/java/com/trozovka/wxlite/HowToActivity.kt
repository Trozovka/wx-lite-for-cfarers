package com.trozovka.wxlite

import android.app.Activity
import android.os.Bundle
import com.trozovka.wxlite.data.ForecastTier
import com.trozovka.wxlite.data.HowTo

/** How to use: a full page of short lines, with room between them. */
class HowToActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(TabletFit.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tier = if (intent.getStringExtra(MainActivity.EXTRA_TIER) == "PAID") ForecastTier.PAID else ForecastTier.FREE
        val column = Pages.page(this, "How to use")
        Pages.line(this, column, "Weather chart for your voyage. One small download, then it works offline.", 17f)
        for (section in HowTo.sections(tier)) {
            Pages.heading(this, column, section.title, topDp = 22f)
            for (line in section.shown) Pages.line(this, column, line)
        }
    }
}
