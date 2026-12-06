package com.trozovka.wxlite.chart

import kotlin.math.abs

/** A tropical cyclone with the positions the chart can show for it, oldest first. */
class StormPath(
    val storm: Storm,
    val fixes: List<StormFix>,
    /** true = positions from the warning centre's own forecast; false = the low followed in the model pressure. */
    val official: Boolean,
) {
    /** Where the cyclone is at [timeSeconds]; null when the time is after the last known position. */
    fun positionAt(timeSeconds: Long): Pair<Double, Double>? {
        if (fixes.isEmpty()) return Pair(storm.lat, storm.lon)   // only the reported position is known
        if (timeSeconds <= fixes.first().timeSeconds) return Pair(fixes.first().lat, fixes.first().lon)
        for (i in 0 until fixes.size - 1) {
            val a = fixes[i]; val b = fixes[i + 1]
            if (timeSeconds <= b.timeSeconds) {
                val f = (timeSeconds - a.timeSeconds).toDouble() / (b.timeSeconds - a.timeSeconds).coerceAtLeast(1)
                val dLon = LowTracks.lonDiff(a.lon, b.lon)
                return Pair(a.lat + (b.lat - a.lat) * f, LowTracks.normLon(a.lon + dLon * f))
            }
        }
        return null
    }
}

/**
 * Gives each tropical cyclone its track. The warning centre's forecast
 * positions are used when the downloaded storm file has them. If not, the
 * cyclone is matched to the low at its place in the downloaded pressure and
 * that low's track is used, so LATER still shows where it is going.
 */
object StormTracks {
    /** A cyclone and a model low are taken as the same system within this distance. */
    const val MATCH_NM = 300.0

    fun resolve(storms: List<Storm>, lowTracks: List<LowTrack>, times: List<Long>): List<StormPath> =
        storms.filter { !it.lat.isNaN() && !it.lon.isNaN() }.map { storm ->
            if (storm.track.size >= 2) {
                StormPath(storm, storm.track.sortedBy { it.timeSeconds }, official = true)
            } else {
                // the forecast time nearest to the report (or the first one when the report has no time)
                val reported = storm.track.firstOrNull()?.timeSeconds
                val at = if (reported == null) times.firstOrNull() else times.minByOrNull { abs(it - reported) }
                val low = at?.let { LowTracks.nearest(lowTracks, it, storm.lat, storm.lon, MATCH_NM) }
                if (low == null) {
                    StormPath(storm, emptyList(), official = false)
                } else {
                    val from = low.indexAt(at)
                    StormPath(storm, low.points.drop(from).map { StormFix(it.timeSeconds, it.lat, it.lon) }, official = false)
                }
            }
        }

    /** True when a low at this place and time is one of the cyclones (so it is not also marked L). */
    fun isCyclone(paths: List<StormPath>, timeSeconds: Long, lat: Double, lon: Double, withinNm: Double = 200.0): Boolean =
        paths.any { path ->
            val p = path.positionAt(timeSeconds) ?: return@any false
            LowTracks.distanceNm(lat, lon, p.first, p.second) <= withinNm
        }
}
