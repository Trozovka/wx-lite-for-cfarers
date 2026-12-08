package com.trozovka.wxlite.data

/** The How to use page: short sections of short lines. Plain data, so it is tested without a phone. */
object HowTo {
    class Section(val title: String, val lines: List<String>)

    fun sections(tier: ForecastTier): List<Section> = listOf(
        Section("START", listOf(
            "1.  ROUTE: add your waypoints, then SAVE.",
            "2.  DOWNLOAD WEATHER: choose Your route, This screen or Whole world. The size is shown first.",
            "3.  Read the chart. No internet needed.",
        )),
        Section("EVERY DAY", listOf(
            "Download again for a fresh forecast. New about every 6 hours.",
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
            "Hatched: no weather downloaded there.",
            "LEGEND, bottom left, shows it all on the chart.",
        )),
        Section("GOOD TO KNOW", listOf(
            "Weather covers 60 S to 60 N, all the way round.",
            "A route download also takes a tropical cyclone near your route.",
            "Planning aid only. Use official forecasts and warnings (NAVTEX, SafetyNET).",
        )),
    )
}
