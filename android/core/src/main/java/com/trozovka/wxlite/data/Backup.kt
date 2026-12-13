package com.trozovka.wxlite.data

import java.util.Locale

/**
 * Everything the user made in the app, in one plain text file: the settings, the waypoints typed for
 * the weather download and the route file shown on the chart. Not the weather (it is downloaded again),
 * and never the Pro purchase (Google Play keeps that, on the Google account).
 */
data class BackupData(
    /** Settings by name, as text ("true", "kt", "7"). Only the names in [Backup.SETTINGS] are kept. */
    val settings: Map<String, String>,
    val waypoints: List<AreaPoint>,
    val routeFile: RouteFile?,
)

object Backup {
    const val HEADER = "WX for Seafarers backup 1"

    /** The settings a backup holds, and whether each one is an on/off setting. */
    val SETTINGS: Map<String, Boolean> = linkedMapOf(
        "chart_night" to true,
        "wind_unit" to false,
        "pressure_unit" to false,
        "keep_weather_days" to false,
        "download_area" to false,
        "legend_shown" to true,
    )

    /** A backup file is a few KB; anything much bigger is not one. */
    const val MAX_BYTES = 5_000_000

    fun write(data: BackupData): String = buildString {
        append(HEADER).append('\n')
        for ((key, value) in data.settings) {
            if (key in SETTINGS) append("S\t").append(key).append('\t').append(value.replace('\t', ' ').replace('\n', ' ')).append('\n')
        }
        for (p in data.waypoints) append(String.format(Locale.US, "W\t%.6f\t%.6f\n", p.lat, p.lon))
        data.routeFile?.toText()?.lines()?.filter { it.isNotEmpty() }?.forEach { append("R\t").append(it).append('\n') }
    }

    /** The backup in [text], or null when it is not a backup of this app. Unknown lines are passed over. */
    fun read(text: String): BackupData? {
        val rows = text.removePrefix("﻿").lines()
        if (rows.firstOrNull()?.trimEnd() != HEADER) return null
        val settings = LinkedHashMap<String, String>()
        val waypoints = ArrayList<AreaPoint>()
        val route = StringBuilder()
        for (row in rows.drop(1)) {
            val f = row.split('\t', limit = 3)
            when (f[0]) {
                "S" -> if (f.size == 3 && f[1] in SETTINGS) settings[f[1]] = f[2].trimEnd('\r')
                "W" -> {
                    val lat = f.getOrNull(1)?.toDoubleOrNull()
                    val lon = f.getOrNull(2)?.trimEnd('\r')?.toDoubleOrNull()
                    if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0 && waypoints.size < WaypointList.MAX_WAYPOINTS) {
                        waypoints.add(AreaPoint(lat, lon))
                    }
                }
                "R" -> route.append(row.substring(2).trimEnd('\r')).append('\n')
            }
        }
        val routeFile = if (route.isEmpty()) null else RouteFile.fromText(route.toString())
        return BackupData(settings, waypoints, routeFile)
    }

    /** What a backup holds, in a few words, shown before it replaces anything. */
    fun describe(data: BackupData): String {
        val parts = ArrayList<String>()
        parts.add("${data.settings.size} setting${if (data.settings.size == 1) "" else "s"}")
        parts.add(if (data.waypoints.isEmpty()) "no typed waypoints" else "${data.waypoints.size} typed waypoint${if (data.waypoints.size == 1) "" else "s"}")
        val route = data.routeFile
        parts.add(if (route == null) "no route file" else "route file ${route.name.ifEmpty { "(no name)" }} with ${route.pointCount} waypoints")
        return parts.joinToString(", ") + "."
    }
}
