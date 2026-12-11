package com.trozovka.wxlite.data

import com.trozovka.wxlite.chart.Coordinates

/**
 * Reads the waypoints as typed on the route screen and says what Save should do.
 * Plain logic, no screen, so every case is tested without a phone.
 *
 * Rules: a waypoint with nothing typed in it is left out. Empty minutes count as 0.
 * A comma works as the decimal point ("12,5" is 12.5). Spaces around a number are ignored.
 */
object WaypointInput {

    /** One waypoint as typed: the four boxes and the two hemisphere buttons. */
    data class Typed(
        val latDeg: String,
        val latMin: String,
        val north: Boolean,
        val lonDeg: String,
        val lonMin: String,
        val east: Boolean,
    ) {
        val isEmpty: Boolean
            get() = latDeg.isBlank() && latMin.isBlank() && lonDeg.isBlank() && lonMin.isBlank()
    }

    enum class Box { LAT_DEG, LAT_MIN, LON_DEG, LON_MIN }

    sealed class Result {
        /** Save these points. Empty only when the list itself has no waypoints (Delete all, then Save). */
        data class Ok(val points: List<AreaPoint>) : Result()

        /** Do not save. [index] is the waypoint (0 = waypoint 1), [box] is where to put the cursor. */
        data class Problem(val index: Int, val box: Box, val message: String) : Result()
    }

    fun check(rows: List<Typed>): Result {
        if (rows.isNotEmpty() && rows.all { it.isEmpty }) {
            return Result.Problem(0, Box.LAT_DEG, "Nothing typed in yet. Type the latitude and longitude of waypoint 1, then Save.")
        }
        val points = ArrayList<AreaPoint>()
        for ((i, row) in rows.withIndex()) {
            if (row.isEmpty) continue
            val n = "Waypoint ${i + 1}"

            val latDeg = number(row.latDeg)?.toInt()
            if (row.latDeg.isBlank()) return Result.Problem(i, Box.LAT_DEG, "$n: type the latitude degrees.")
            if (latDeg == null || latDeg !in 0..90 || row.latDeg.contains('.') || row.latDeg.contains(',')) {
                return Result.Problem(i, Box.LAT_DEG, "$n: latitude degrees must be 0 to 90.")
            }
            val latMin = if (row.latMin.isBlank()) 0.0 else number(row.latMin)
            if (latMin == null || latMin < 0.0 || latMin > 59.9) {
                return Result.Problem(i, Box.LAT_MIN, "$n: latitude minutes must be 0 to 59.9.")
            }
            if (!Coordinates.isValidLat(latDeg, latMin)) {
                return Result.Problem(i, Box.LAT_MIN, "$n: at 90 degrees latitude the minutes must be 0.")
            }

            val lonDeg = number(row.lonDeg)?.toInt()
            if (row.lonDeg.isBlank()) return Result.Problem(i, Box.LON_DEG, "$n: type the longitude degrees.")
            if (lonDeg == null || lonDeg !in 0..180 || row.lonDeg.contains('.') || row.lonDeg.contains(',')) {
                return Result.Problem(i, Box.LON_DEG, "$n: longitude degrees must be 0 to 180.")
            }
            val lonMin = if (row.lonMin.isBlank()) 0.0 else number(row.lonMin)
            if (lonMin == null || lonMin < 0.0 || lonMin > 59.9) {
                return Result.Problem(i, Box.LON_MIN, "$n: longitude minutes must be 0 to 59.9.")
            }
            if (!Coordinates.isValidLon(lonDeg, lonMin)) {
                return Result.Problem(i, Box.LON_MIN, "$n: at 180 degrees longitude the minutes must be 0.")
            }

            points.add(
                AreaPoint(
                    Coordinates.degMinToDecimal(latDeg, latMin, row.north),
                    Coordinates.degMinToDecimal(lonDeg, lonMin, row.east),
                ),
            )
        }
        return Result.Ok(points)
    }

    /** What Save says when the route is kept. */
    fun savedMessage(count: Int): String = when (count) {
        0 -> "Route cleared. No waypoints."
        1 -> "Route saved: 1 waypoint."
        else -> "Route saved: $count waypoints."
    }

    /** A typed number, with a comma taken as the decimal point. Null when it is not a number. */
    fun number(text: String): Double? {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty() || t.any { !it.isDigit() && it != '.' } || t.count { it == '.' } > 1 || t == ".") return null
        return t.toDoubleOrNull()
    }
}
