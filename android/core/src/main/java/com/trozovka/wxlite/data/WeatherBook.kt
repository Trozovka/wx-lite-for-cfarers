package com.trozovka.wxlite.data

import com.trozovka.wxlite.chart.ChartModel
import com.trozovka.wxlite.chart.LandMasks
import com.trozovka.wxlite.chart.LowTrack
import com.trozovka.wxlite.chart.LowTracks
import com.trozovka.wxlite.chart.PressureSystem
import com.trozovka.wxlite.chart.PressureSystems
import com.trozovka.wxlite.chart.WeatherField

/**
 * The downloaded weather opened for reading: the chart of each forecast time
 * (worked out when first asked for, the last few kept) and the tracks of the
 * lows through all the times. [fieldAt] reads the files of one time.
 *
 * Not tied to Android, so the picture test reads real downloaded files with it.
 */
class WeatherBook(
    val index: WeatherIndex,
    private val masks: LandMasks? = null,
    private val fieldAt: (timeSeconds: Long) -> WeatherField?,
) {
    private val models = object : LinkedHashMap<Long, ChartModel>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ChartModel>?): Boolean = size > KEEP_MODELS
    }
    private var tracks: List<LowTrack>? = null

    /** The chart of one time, or null when there is no weather for it. */
    @Synchronized
    fun modelAt(timeSeconds: Long): ChartModel? {
        models[timeSeconds]?.let { return it }
        val field = fieldAt(timeSeconds) ?: return null
        return ChartModel.build(field, masks?.forStep(field.stepDeg)).also { models[timeSeconds] = it }
    }

    /** Every low followed through all the forecast times. Worked out once, then kept. */
    @Synchronized
    fun lowTracks(): List<LowTrack> {
        tracks?.let { return it }
        val steps = ArrayList<Pair<Long, List<PressureSystem>>>()
        for (time in index.times) {
            val systems = models[time]?.systems
                ?: fieldAt(time)?.let { PressureSystems.find(it, mask = masks?.forStep(it.stepDeg)) } ?: continue
            steps.add(time to systems)
        }
        return LowTracks.build(steps).also { tracks = it }
    }

    companion object {
        private const val KEEP_MODELS = 4
    }
}
