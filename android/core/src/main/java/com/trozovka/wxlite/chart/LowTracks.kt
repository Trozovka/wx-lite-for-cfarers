package com.trozovka.wxlite.chart

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

/** Where one low is at one forecast time. */
data class TrackPoint(val timeSeconds: Long, val lat: Double, val lon: Double, val hpa: Double)

/** The same low followed through the forecast times, oldest first. */
class LowTrack(val points: List<TrackPoint>) {
    /** Index of the point at [timeSeconds], or -1. */
    fun indexAt(timeSeconds: Long): Int = points.indexOfFirst { it.timeSeconds == timeSeconds }

    /** Position at [timeSeconds], between two points if needed; null outside the track. */
    fun positionAt(timeSeconds: Long): Pair<Double, Double>? {
        if (points.isEmpty() || timeSeconds < points.first().timeSeconds || timeSeconds > points.last().timeSeconds) return null
        for (i in 0 until points.size - 1) {
            val a = points[i]; val b = points[i + 1]
            if (timeSeconds in a.timeSeconds..b.timeSeconds) {
                val f = if (b.timeSeconds == a.timeSeconds) 0.0 else (timeSeconds - a.timeSeconds).toDouble() / (b.timeSeconds - a.timeSeconds)
                val lonB = a.lon + LowTracks.lonDiff(a.lon, b.lon)
                return Pair(a.lat + (b.lat - a.lat) * f, LowTracks.normLon(a.lon + (lonB - a.lon) * f))
            }
        }
        val p = points.last()
        return Pair(p.lat, p.lon)
    }
}

/**
 * Follows each low from one forecast time to the next, so the chart can show
 * where it is going. Worked out on the phone from the downloaded pressure,
 * nothing extra is downloaded.
 *
 * Two lows at neighbouring times are the same low when they are the nearest
 * pair and the distance is one a weather system can cover in that time.
 * Distances are taken the short way round, so a low crossing longitude 180
 * is followed like any other.
 */
object LowTracks {
    /** A low rarely moves faster than this; a tropical cyclone much slower. */
    const val MAX_SPEED_KNOTS = 50.0
    /** Slack for the grid: the centre is only known to the nearest grid point. */
    const val SLACK_NM = 120.0

    fun normLon(lon: Double): Double = MapLon.norm(lon)

    /** Longitude change from [from] to [to], the short way round (-180..180). */
    fun lonDiff(from: Double, to: Double): Double = normLon(to - from)

    /** Distance in nautical miles (flat-chart figure, good for a few hundred miles). */
    fun distanceNm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dy = (lat2 - lat1) * 60.0
        val dx = lonDiff(lon1, lon2) * 60.0 * cos(Math.toRadians((lat1 + lat2) / 2.0))
        return sqrt(dx * dx + dy * dy)
    }

    /** Course from one position to the other, degrees from north, the short way round. */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dx = lonDiff(lon1, lon2) * cos(Math.toRadians((lat1 + lat2) / 2.0))
        val dy = lat2 - lat1
        return (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
    }

    /**
     * [steps] = the lows found at each forecast time, in time order.
     * Returns one track per low; a low seen at one time only gives a track of one point.
     */
    fun build(steps: List<Pair<Long, List<PressureSystem>>>): List<LowTrack> {
        val open = ArrayList<ArrayList<TrackPoint>>()   // tracks that reached the previous time
        val done = ArrayList<ArrayList<TrackPoint>>()
        var prevTime = 0L
        for ((time, systems) in steps) {
            val lows = systems.filter { it.type == CenterType.LOW && !it.beyondEdge }
            val hours = if (open.isEmpty()) 0.0 else abs(time - prevTime) / 3600.0
            val reach = MAX_SPEED_KNOTS * hours + SLACK_NM
            // all possible pairs, nearest first; each low and each track is used once
            val pairs = ArrayList<Triple<Double, Int, Int>>()
            for ((ti, track) in open.withIndex()) {
                val last = track.last()
                for ((li, low) in lows.withIndex()) {
                    val d = distanceNm(last.lat, last.lon, low.lat, low.lon)
                    if (d <= reach) pairs.add(Triple(d, ti, li))
                }
            }
            pairs.sortBy { it.first }
            val trackTaken = BooleanArray(open.size)
            val lowTaken = BooleanArray(lows.size)
            for ((_, ti, li) in pairs) {
                if (trackTaken[ti] || lowTaken[li]) continue
                trackTaken[ti] = true; lowTaken[li] = true
                val low = lows[li]
                open[ti].add(TrackPoint(time, low.lat, low.lon, low.hpa))
            }
            val next = ArrayList<ArrayList<TrackPoint>>()
            for ((ti, track) in open.withIndex()) if (trackTaken[ti]) next.add(track) else done.add(track)
            for ((li, low) in lows.withIndex()) {
                if (!lowTaken[li]) next.add(arrayListOf(TrackPoint(time, low.lat, low.lon, low.hpa)))
            }
            open.clear(); open.addAll(next)
            prevTime = time
        }
        done.addAll(open)
        return done.map { LowTrack(it) }
    }

    /** The track that has a point at [timeSeconds] nearest to the given place, within [withinNm]. */
    fun nearest(tracks: List<LowTrack>, timeSeconds: Long, lat: Double, lon: Double, withinNm: Double): LowTrack? {
        var best: LowTrack? = null
        var bestD = withinNm
        for (t in tracks) {
            val i = t.indexAt(timeSeconds)
            if (i < 0) continue
            val d = distanceNm(lat, lon, t.points[i].lat, t.points[i].lon)
            if (d <= bestD) { bestD = d; best = t }
        }
        return best
    }
}
