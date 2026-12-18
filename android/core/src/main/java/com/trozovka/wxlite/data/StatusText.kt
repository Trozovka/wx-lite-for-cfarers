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
    /** Bytes the phone sent and received for this download, as Android counted them; -1 = not known. */
    val bytes: Long = -1L,
    /** When the download ended (unix seconds); 0 = not known (notes from before version 1.2.9). */
    val endedSeconds: Long = 0L,
) {
    fun toText(): String = listOf(
        "area=${area?.key ?: ""}",
        "tiles=${tileIds.joinToString(",")}",
        "complete=$complete",
        "done=$filesDone",
        "total=$filesTotal",
        "bytes=$bytes",
        "ended=$endedSeconds",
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
                bytes = map["bytes"]?.toLongOrNull() ?: -1L,
                endedSeconds = map["ended"]?.toLongOrNull() ?: 0L,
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

    /** A measured size: "63 KB", "2.4 MB". */
    fun bytesText(bytes: Long): String = when {
        bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        else -> "${maxOf(1L, (bytes + 500L) / 1000L)} KB"
    }

    /**
     * The last download and the age of the weather, said where the user decides on the next one:
     * "Last download 63 KB, 13 Dec 07:40 UTC. Weather made 06 UTC 13 Dec." Null when nothing is known.
     */
    fun lastDownloadText(note: DownloadNote?, runSeconds: Long?): String? {
        val parts = ArrayList<String>()
        if (note != null && note.endedSeconds > 0L) {
            val at = SimpleDateFormat("d MMM HH:mm 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date(note.endedSeconds * 1000L))
            parts.add(if (note.bytes >= 0L) "Last download ${bytesText(note.bytes)}, $at." else "Last download $at.")
        }
        if (runSeconds != null) parts.add("Weather made ${madeText(runSeconds)}.")
        return if (parts.isEmpty()) null else parts.joinToString(" ")
    }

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
