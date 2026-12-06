package com.trozovka.wxlite.data

import java.util.Locale

/** What the user asked the weather for. */
enum class WeatherArea(val key: String, val words: String) {
    ROUTE("route", "your route"),
    SCREEN("screen", "the chosen area"),
    WORLD("world", "the whole world");

    companion object {
        fun ofKey(key: String?): WeatherArea? = values().firstOrNull { it.key == key }
    }
}

/**
 * How much a download is, said before it starts: ship internet is slow and
 * costly, so the user sees the size first.
 *
 * The figures are measured on the published data (December 2026, as sent
 * compressed): a 1-degree file (days 1 to 3) is about 5.7 KB, a 2-degree
 * file (days 4 to 10) about 1.8 KB, and each request adds about 0.7 KB.
 */
object DownloadPlan {
    /** Forecast hours the weather job makes; the same list as backend/schedule.py. */
    val HOURS: List<Int> = (0..72 step 6).toList() + (84..240 step 12).toList()

    const val NEAR_FILE_BYTES = 5_700L
    const val FAR_FILE_BYTES = 1_750L
    const val REQUEST_BYTES = 700L
    /** The list of files and the tropical cyclone file, fetched once per download. */
    const val FIXED_BYTES = 2_500L

    fun hoursFor(tier: ForecastTier): List<Int> = HOURS.filterByTier(tier)

    /** About how many bytes come over the line for [tileCount] sea areas. */
    fun estimateBytes(tileCount: Int, tier: ForecastTier, bundled: Boolean = false): Long {
        if (tileCount <= 0) return 0L
        val hours = hoursFor(tier)
        val perTile = hours.sumOf { if (it <= 72) NEAR_FILE_BYTES else FAR_FILE_BYTES }
        val requestsPerTile = if (bundled) (if (hours.any { it > BUNDLE_SPLIT_HOUR }) 2 else 1) else hours.size
        return FIXED_BYTES + tileCount * (perTile + requestsPerTile * REQUEST_BYTES)
    }

    /** "about 60 KB", "about 2.4 MB". */
    fun sizeText(bytes: Long): String = when {
        bytes >= 1_000_000L -> String.format(Locale.US, "about %.1f MB", bytes / 1_000_000.0)
        bytes >= 100_000L -> "about ${(bytes + 5_000L) / 10_000L * 10L} KB"
        else -> "about ${maxOf(5L, (bytes + 2_500L) / 5_000L * 5L)} KB"
    }

    /** "1 day", "10 days". */
    fun daysText(tier: ForecastTier): String = spanText(tier.maxHour)

    fun spanText(hours: Int): String = when {
        hours < 24 -> "$hours hours"
        hours < 36 -> "1 day"
        else -> "${(hours + 12) / 24} days"
    }

    /** Hours up to this one are in the first bundle of a sea area, the later ones in the second. */
    const val BUNDLE_SPLIT_HOUR = 24
}
