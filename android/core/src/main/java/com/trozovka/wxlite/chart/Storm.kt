package com.trozovka.wxlite.chart

/**
 * A currently active tropical cyclone. Parsing from NHC's JSON (which uses
 * org.json — an Android-platform class that's stubbed out and throws in
 * plain JVM unit tests, confirmed empirically) lives in the repository
 * layer; this is the plain data type plus the pure, testable filtering
 * logic that doesn't need Android at all.
 */
data class Storm(
    val id: String,
    val name: String,
    val classification: String,
    val pressureHpa: Int?,
    val lat: Double,
    val lon: Double,
    /** Forecast positions from the warning centre, the reported position first. Empty when the file has none. */
    val track: List<StormFix> = emptyList(),
)

/** One position of a tropical cyclone at one time (unix seconds, UTC). */
data class StormFix(val timeSeconds: Long, val lat: Double, val lon: Double, val windKnots: Int? = null)

object Storms {
    fun withinBounds(
        storms: List<Storm>,
        latMin: Double,
        latMax: Double,
        lonMin: Double,
        lonMax: Double,
    ): List<Storm> = storms.filter { it.lat in latMin..latMax && it.lon in lonMin..lonMax }

    /** Every known position of every storm: where it is now and its forecast track. Bad numbers are left out. */
    fun positions(storms: List<Storm>): List<Pair<Double, Double>> = storms.flatMap { s ->
        listOf(Pair(s.lat, s.lon)) + s.track.map { Pair(it.lat, it.lon) }
    }.filter { !it.first.isNaN() && !it.second.isNaN() }
}
