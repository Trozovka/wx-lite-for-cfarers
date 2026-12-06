package com.trozovka.wxlite.data

import android.content.Context

/**
 * The waypoints of the route, in order, kept on the phone.
 *
 * Up to [MAX_POINTS] of them. Versions before the list screen kept exactly ten
 * numbered rows, some of them empty; those are read as they are and the empty
 * rows are simply left out, so a saved route survives the update.
 */
class AreaStore(context: Context) {
    private val prefs = context.getSharedPreferences("passage_area", Context.MODE_PRIVATE)

    fun save(points: List<AreaPoint>) {
        val editor = prefs.edit()
        for (i in 0 until MAX_POINTS) {
            val point = points.getOrNull(i)
            if (point != null) {
                editor.putFloat(latKey(i), point.lat.toFloat())
                editor.putFloat(lonKey(i), point.lon.toFloat())
            } else {
                editor.remove(latKey(i))
                editor.remove(lonKey(i))
            }
        }
        editor.apply()
    }

    fun get(): List<AreaPoint> = (0 until MAX_POINTS).mapNotNull { i ->
        if (prefs.contains(latKey(i)) && prefs.contains(lonKey(i))) {
            AreaPoint(prefs.getFloat(latKey(i), 0f).toDouble(), prefs.getFloat(lonKey(i), 0f).toDouble())
        } else {
            null
        }
    }

    private fun latKey(i: Int) = "lat_$i"
    private fun lonKey(i: Int) = "lon_$i"

    companion object {
        const val MAX_POINTS = WaypointList.MAX_WAYPOINTS
    }
}
