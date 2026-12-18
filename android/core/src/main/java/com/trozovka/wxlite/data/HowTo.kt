package com.trozovka.wxlite.data

/** The How to use page: short sections of short lines. Plain data, so it is tested without a phone. */
object HowTo {
    /** [numbered] = steps in order (1, 2, 3); otherwise each line gets a bullet. */
    class Section(val title: String, val lines: List<String>, val numbered: Boolean = false) {
        /** The lines as shown: "1.  ..." or "\u2022  ...". */
        val shown: List<String> get() = lines.mapIndexed { i, line -> if (numbered) "${i + 1}.  $line" else "\u2022  $line" }
    }

    fun sections(tier: ForecastTier): List<Section> = listOf(
        Section("START", listOf(
            "Open the app with internet: the world weather loads by itself.",
            "ROUTE: add your waypoints, then SAVE.",
            "DOWNLOAD WEATHER: refresh Your route or This screen. The size is shown first.",
        ), numbered = true),
        Section("EVERY DAY", listOf(
            "Refresh with DOWNLOAD WEATHER. New forecast about every 6 hours.",
            if (tier == ForecastTier.PAID) "EARLIER and LATER step through 10 days." else "EARLIER and LATER step through 1 day. Pro gives 10 days.",
            "One finger moves the chart. Two fingers zoom.",
        )),
        Section("THE CHART", listOf(
            "Yellow to orange: low pressure, under 1000 hPa.",
            "Purple shade: wind 28 kt and more. Darker is stronger.",
            "Lines: isobars every 4 hPa.",
            "L low, H high. Dashed red line: where the low goes.",
            "Red symbol and line: tropical cyclone and its track.",
            "Wind barbs point to where the wind comes from. Long feather 10 kt, flag 50 kt.",
            "Hatched: no weather there for this time.",
            "LEGEND, bottom left, shows it all on the chart.",
        )),
        Section("GOOD TO KNOW", listOf(
            "Weather covers 60 S to 90 N, all the way round.",
            "Areas you do not refresh keep their older forecast. The status line says so.",
            "A route download also takes a tropical cyclone near your route.",
            "ROUTE also opens a route file (.gpx or .rtz) and draws it on the chart. That downloads nothing.",
            "Units and how long weather is kept: Settings, top right.",
            "Planning aid only. Use official forecasts and warnings (NAVTEX, SafetyNET).",
        )),
    )
}
