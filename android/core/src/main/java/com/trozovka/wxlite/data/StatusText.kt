package com.trozovka.wxlite.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What the last download was for and whether it finished. Kept in a small text file beside the weather. */
data class DownloadNote(
    val area: WeatherArea?,
    val tileIds: List<String>,
    val complete: Boolean,
    val filesDone: Int = 0,
    val filesTotal: Int = 0,
) {
    fun toText(): String = listOf(
        "area=${area?.key ?: ""}",
        "tiles=${tileIds.joinToString(",")}",
        "complete=$complete",
        "done=$filesDone",
        "total=$filesTotal",
    ).joinToString("\n")

    companion object {
        fun parse(text: String?): DownloadNote? {
            if (text.isNullOrBlank()) return null
            val map = text.lines().mapNotNull { line ->
                val at = line.indexOf('=')
                if (at <= 0) null else line.substring(0, at).trim() to line.substring(at + 1).trim()
            }.toMap()
            return DownloadNote(
                area = WeatherArea.ofKey(map["area"]),
                tileIds = map["tiles"].orEmpty().split(',').filter { it.isNotBlank() },
                complete = map["complete"] == "true",
                filesDone = map["done"]?.toIntOrNull() ?: 0,
                filesTotal = map["total"]?.toIntOrNull() ?: 0,
            )
        }
    }
}

/** The status line: in plain words, what weather is on the phone. */
object StatusText {
    /** "06 UTC 7 Dec". */
    fun madeText(runSeconds: Long): String =
        SimpleDateFormat("HH 'UTC' d MMM", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(runSeconds * 1000L))

    /** "Sun 7 Dec, 12:00 UTC", for the time shown under the chart. */
    fun validText(timeSeconds: Long): String =
        SimpleDateFormat("EEE d MMM, HH:mm 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(timeSeconds * 1000L))

    fun describe(index: WeatherIndex, note: DownloadNote?, nowSeconds: Long, routeTiles: List<String> = emptyList()): String {
        val run = index.runSeconds
        if (index.isEmpty || run == null) {
            return if (note != null && !note.complete && note.filesTotal > 0) "Download not finished. Press Download weather." else "No weather on the phone."
        }
        // Counted, not taken from the last download: after a refresh of the route the other areas are still there.
        val areas = index.tileIds.size
        val what = if (areas >= Tiles.all().size) "all sea areas" else "$areas sea area${if (areas == 1) "" else "s"}"
        val line = "Weather for $what, ${DownloadPlan.spanText(index.spanHours)}, made ${madeText(run)}"
        // Areas of different ages: said in words, and an area with nothing left for now is hatched on the chart.
        val oldest = index.oldestRunSeconds
        val mixed = when {
            index.tilesEndedBefore(nowSeconds).isNotEmpty() -> "Some areas are out of date (hatched). Move there and press Download weather."
            oldest != null && oldest < run -> "Some areas are older, made ${madeText(oldest)}."
            else -> null
        }
        return when {
            note != null && !note.complete && note.filesTotal > 0 ->
                "Download not finished: ${note.filesDone} of ${note.filesTotal} files. Press Download weather.\n$line"
            (index.lastTime ?: 0L) < nowSeconds -> "$line\nThis weather is old. Press Download weather."
            routeTiles.any { it !in index.tileIds } -> "$line\nPart of your route has no weather. Press Download weather."
            mixed != null -> "$line\n$mixed"
            else -> line
        }
    }
}
