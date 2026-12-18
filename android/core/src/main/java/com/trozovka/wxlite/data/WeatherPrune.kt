package com.trozovka.wxlite.data

import java.io.File

/** How long downloaded weather is kept before it is deleted by itself (Settings). */
enum class KeepWeather(val key: String, val days: Int?, val label: String) {
    DAYS_7("7", 7, "After 7 days"),
    DAYS_14("14", 14, "After 14 days"),
    DAYS_30("30", 30, "After 30 days"),
    NEVER("never", null, "Never");

    companion object {
        /** 7 days until something else is chosen. */
        fun ofKey(key: String?): KeepWeather = values().firstOrNull { it.key == key } ?: DAYS_7
    }
}

/**
 * Deletes downloaded weather files older than the chosen number of days, by the date each file was
 * saved on the phone. Plain java.io, no Android, so it is tested with files of made-up dates.
 *
 * Only weather files (f006.wxl and the like) and the tropical cyclone file are deleted. The list of
 * files and the note of the last download stay: they are small and the status line reads them.
 */
object WeatherPrune {
    private const val DAY_MS = 24L * 3600L * 1000L
    private const val STORM_FILE = "storms.json"

    /** True for a file older than [days] at [nowMs]. [days] null = keep for ever. */
    fun isOld(modifiedMs: Long, nowMs: Long, days: Int?): Boolean =
        days != null && modifiedMs > 0L && nowMs - modifiedMs > days * DAY_MS

    /** Deletes the old files under [weatherDir]; a sea area left empty loses its folder too. Returns how many files went. */
    fun deleteOld(weatherDir: File, nowMs: Long, days: Int?): Int {
        if (days == null) return 0
        var deleted = 0
        for (dir in weatherDir.listFiles { f -> f.isDirectory }.orEmpty()) {
            for (file in dir.listFiles().orEmpty()) {
                if (WeatherIndex.hourOfFileName(file.name) == null) continue
                if (isOld(file.lastModified(), nowMs, days) && file.delete()) deleted++
            }
            if (dir.listFiles().isNullOrEmpty()) dir.delete()
        }
        val storms = File(weatherDir, STORM_FILE)
        if (storms.exists() && isOld(storms.lastModified(), nowMs, days) && storms.delete()) deleted++
        return deleted
    }
}
