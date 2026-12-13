package com.trozovka.wxlite.data

/** One row of the download choice: what it is for, the sea areas it needs and the words on the row. */
class DownloadChoice(val area: WeatherArea, val tileIds: List<String>, val label: String)

/**
 * The rows of the "Download weather" choice and which one is taken. Plain logic,
 * no screen, so it is tested without a phone.
 */
class DownloadChoices(
    routeTiles: List<String>,
    screenTiles: List<String>,
    tier: ForecastTier,
    lastArea: WeatherArea?,
) {
    /**
     * Your route (only with a route inside the weather limits) and This screen (only with weather in it):
     * cheap refreshes at sea. All sea areas are asked for once, when the phone has no weather at all
     * ([AllAreas]), not here. Can be empty (no route, chart on land or south of 60 S).
     */
    val rows: List<DownloadChoice> = buildList {
        // the published data has bundles (two requests a sea area), so the size is worked out for them
        fun size(tiles: List<String>) = DownloadPlan.sizeText(DownloadPlan.estimateBytes(tiles.size, tier, bundled = true))
        if (routeTiles.isNotEmpty()) add(DownloadChoice(WeatherArea.ROUTE, routeTiles, "Your route (${size(routeTiles)})"))
        if (screenTiles.isNotEmpty()) add(DownloadChoice(WeatherArea.SCREEN, screenTiles, "This screen (${size(screenTiles)})"))
    }

    /** The row marked when the choice opens: what was taken last time, else the first row. */
    val first: Int = rows.indexOfFirst { it.area == lastArea }.takeIf { it >= 0 } ?: 0

    /**
     * The row to download when DOWNLOAD is pressed. [marked] is the row the list itself shows as marked
     * at that moment (asked from the list then, not remembered from an earlier tap); if the list gives
     * no usable answer, [tapped] (the last row a tap reported) is used, then the row marked at opening.
     */
    fun taken(marked: Int, tapped: Int? = null): DownloadChoice =
        rows.getOrNull(marked) ?: tapped?.let { rows.getOrNull(it) } ?: rows[first]
}

/** All sea areas: fetched by itself when the phone holds no weather at all (first start, after Delete). */
object AllAreas {
    fun tiles(): List<String> = Tiles.all()

    /** The line on the chart while it comes, with the size: "Getting the world weather, about 770 KB: 3 of 48 files". */
    fun progress(tier: ForecastTier, done: Int, total: Int): String {
        val line = "Getting the world weather, ${DownloadPlan.sizeText(DownloadPlan.estimateBytes(tiles().size, tier, bundled = true))}"
        return if (total == 0) "$line..." else "$line: $done of $total files"
    }
}
/** Where "Check for updates" goes. The app itself does not use the internet for it: it opens a page outside the app. */
object UpdateLink {
    const val RELEASES = "https://github.com/Trozovka/wx-lite-for-cfarers/releases/latest"

    /** The Google Play build (package name ends in ".play") goes to its Play page; every other build to the releases page. */
    fun isPlayBuild(packageName: String): Boolean = packageName.endsWith(".play")

    /** The addresses to try, in order; the first one some app on the phone can open is used. */
    fun pages(packageName: String): List<String> =
        if (isPlayBuild(packageName)) {
            listOf("market://details?id=$packageName", "https://play.google.com/store/apps/details?id=$packageName")
        } else {
            listOf(RELEASES)
        }
}
