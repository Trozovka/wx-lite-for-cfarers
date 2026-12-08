package com.trozovka.wxlite.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** One weather file on the phone. */
data class WeatherFileRef(val tileId: String, val hour: Int, val validTimeSeconds: Long) {
    /** The model run this file comes from (unix seconds). */
    val runSeconds: Long get() = validTimeSeconds - hour * 3600L
}

/**
 * What weather is on the phone, by the time it is valid for. The chart steps
 * through [times]; EARLIER and LATER have something to do only when there is
 * more than one.
 */
class WeatherIndex(files: List<WeatherFileRef>) {
    private val byTime: Map<Long, List<WeatherFileRef>> = files.groupBy { it.validTimeSeconds }
        .mapValues { (_, list) ->
            // one file per sea area: if an older run is still on the phone, the newer forecast wins
            list.groupBy { it.tileId }.map { (_, same) -> same.minByOrNull { it.hour }!! }
        }

    /** Valid times, earliest first. */
    val times: List<Long> = byTime.keys.sorted()

    val isEmpty: Boolean get() = times.isEmpty()

    val tileIds: Set<String> = files.map { it.tileId }.toSet()

    private val byTile: Map<String, List<WeatherFileRef>> = files.groupBy { it.tileId }

    /**
     * The model run of the sea area whose weather is oldest (each area counted by its newest file).
     * Areas can differ: a refresh of the route or the screen leaves the other areas as they were.
     */
    val oldestRunSeconds: Long? = byTile.values.minOfOrNull { list -> list.maxOf { it.runSeconds } }

    /** Sea areas whose forecast ends before [nowSeconds]: they have no weather for now (the chart hatches them). */
    fun tilesEndedBefore(nowSeconds: Long): List<String> =
        byTile.filter { (_, list) -> list.maxOf { it.validTimeSeconds } < nowSeconds }.keys.sorted()

    /** The newest model run on the phone. */
    val runSeconds: Long? = files.maxOfOrNull { it.runSeconds }

    val lastTime: Long? get() = times.lastOrNull()

    /** Length of the forecast in hours, from the newest run to the last valid time. */
    val spanHours: Int get() {
        val run = runSeconds ?: return 0
        val last = lastTime ?: return 0
        return ((last - run) / 3600L).toInt().coerceAtLeast(0)
    }

    fun filesAt(timeSeconds: Long): List<WeatherFileRef> = byTime[timeSeconds].orEmpty()

    /** Hours after the newest run, for the chart header. */
    fun forecastHourAt(timeSeconds: Long): Int? = runSeconds?.let { ((timeSeconds - it) / 3600L).toInt() }

    /** The time to open the chart at: the one nearest to now. */
    fun indexNearest(nowSeconds: Long): Int {
        if (times.isEmpty()) return 0
        var best = 0
        for (i in times.indices) if (abs(times[i] - nowSeconds) < abs(times[best] - nowSeconds)) best = i
        return best
    }

    companion object {
        /** "f006.wxl" -> 6, anything else -> null. */
        fun hourOfFileName(name: String): Int? =
            if (name.length == 8 && name.startsWith("f") && name.endsWith(".wxl")) name.substring(1, 4).toIntOrNull() else null

        fun fileName(hour: Int): String = "f%03d.wxl".format(Locale.US, hour)

        /** The run time written in the published list of files ("2026-12-06T06:00:00+00:00", always UTC). */
        fun parseRunTime(text: String?): Long? {
            if (text == null || text.length < 19) return null
            return runCatching {
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
                    .parse(text.substring(0, 19))!!.time / 1000L
            }.getOrNull()
        }
    }
}
