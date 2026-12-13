package com.trozovka.wxlite.data

import java.io.File
import java.io.InputStream
import java.util.Locale

/** One point of a route read from a file. */
data class RoutePoint(val lat: Double, val lon: Double, val name: String = "")

/**
 * A route read from a .gpx or .rtz file, only to be shown on the chart. [lines] are joined point to
 * point (one per route in the file); [marks] are single waypoints shown as dots. Nothing is worked out
 * from it: courses, distances and times belong to the passage plan, not to the weather chart.
 */
data class RouteFile(val name: String, val lines: List<List<RoutePoint>>, val marks: List<RoutePoint>) {
    val pointCount: Int get() = lines.sumOf { it.size } + marks.size

    /** The plain text this route is kept in on the phone. */
    fun toText(): String = buildString {
        append(HEADER).append('\n')
        append("name\t").append(clean(name)).append('\n')
        lines.forEachIndexed { i, line -> for (p in line) append("P\t").append(i).append('\t').append(point(p)).append('\n') }
        for (p in marks) append("M\t").append(point(p)).append('\n')
    }

    /** Saved to a spare name first and then renamed, so a cut-off save never leaves half a file. */
    fun save(target: File) {
        val tmp = File(target.parentFile, target.name + ".part")
        tmp.writeText(toText())
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "Could not save the route" }
        }
    }

    companion object {
        private const val HEADER = "WX route 1"

        private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
        private fun point(p: RoutePoint) = String.format(Locale.US, "%.6f\t%.6f\t%s", p.lat, p.lon, clean(p.name))

        /** Reads the text written by [toText]; null when it is not that text. */
        fun fromText(text: String): RouteFile? {
            val rows = text.lines()
            if (rows.firstOrNull() != HEADER) return null
            var name = ""
            val lines = sortedMapOf<Int, MutableList<RoutePoint>>()
            val marks = ArrayList<RoutePoint>()
            for (row in rows.drop(1)) {
                val f = row.split('\t')
                when (f[0]) {
                    "name" -> name = f.getOrElse(1) { "" }
                    "P" -> {
                        val leg = f.getOrNull(1)?.toIntOrNull() ?: continue
                        val p = pointOf(f, 2) ?: continue
                        lines.getOrPut(leg) { ArrayList() }.add(p)
                    }
                    "M" -> pointOf(f, 1)?.let { marks.add(it) }
                }
            }
            return RouteFile(name, lines.values.toList(), marks)
        }

        private fun pointOf(f: List<String>, at: Int): RoutePoint? {
            val lat = f.getOrNull(at)?.toDoubleOrNull() ?: return null
            val lon = f.getOrNull(at + 1)?.toDoubleOrNull() ?: return null
            return RoutePoint(lat, lon, f.getOrElse(at + 2) { "" })
        }

        /** The route kept in [file], or null when there is none or it cannot be read. */
        fun load(file: File): RouteFile? = if (!file.exists()) null else runCatching { fromText(file.readText()) }.getOrNull()
    }
}

/**
 * Reads a route from a .gpx file (GPS exchange format: rte/rtept, wpt) or a .rtz file (IEC 61174, the
 * ECDIS route exchange format: waypoints/waypoint/position). The kind is told from the file itself,
 * not from its name. Pure Kotlin with a small tag reader of its own, so it is tested without a phone
 * and no outside library is needed.
 */
object RouteFileReader {
    /** Bigger files are refused: a route is a few KB, a track log can be many MB. */
    const val MAX_BYTES = 5_000_000
    const val MAX_POINTS = 10_000

    sealed class Result {
        /** [skipped] = points left out because their position was missing or wrong. */
        data class Ok(val route: RouteFile, val skipped: Int) : Result()
        data class Problem(val message: String) : Result()
    }

    const val NOT_A_ROUTE = "This is not a route file. Open a .gpx or .rtz file."
    const val NO_POINTS = "No route or waypoints with a position in this file."

    /** Reads at most [MAX_BYTES] from [input]; [fileName] gives the route a name when the file has none. */
    fun read(fileName: String?, input: InputStream): Result {
        val bytes = ByteArray(MAX_BYTES + 1)
        var n = 0
        while (n < bytes.size) {
            val got = input.read(bytes, n, bytes.size - n)
            if (got < 0) break
            n += got
        }
        if (n > MAX_BYTES) return Result.Problem("This file is too big. A route file can be up to ${MAX_BYTES / 1_000_000} MB.")
        return read(fileName, bytes.copyOf(n))
    }

    fun read(fileName: String?, bytes: ByteArray): Result {
        if (bytes.size > MAX_BYTES) return Result.Problem("This file is too big. A route file can be up to ${MAX_BYTES / 1_000_000} MB.")
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return Result.Problem("This file is packed (zip). Unpack it first, then open the .rtz or .gpx inside.")
        }
        val text = String(bytes, Charsets.UTF_8).removePrefix("﻿")
        val tags = Tags(text)
        val root = tags.firstElement() ?: return Result.Problem(NOT_A_ROUTE)
        val fallbackName = fileName?.substringBeforeLast('.')?.trim().orEmpty()
        return when (root) {
            "gpx" -> gpx(Tags(text), fallbackName)
            "route" -> rtz(Tags(text), fallbackName)
            else -> Result.Problem(NOT_A_ROUTE)
        }
    }

    private class Builder {
        var skipped = 0
        var count = 0
        fun point(lat: String?, lon: String?, name: String): RoutePoint? {
            val la = lat?.trim()?.toDoubleOrNull()
            var lo = lon?.trim()?.toDoubleOrNull()
            if (lo != null && lo > 180.0 && lo <= 360.0) lo -= 360.0
            if (la == null || lo == null || la.isNaN() || lo.isNaN() || la !in -90.0..90.0 || lo !in -180.0..180.0) {
                skipped++
                return null
            }
            count++
            return RoutePoint(la, lo, name.trim())
        }
        fun tooMany() = count > MAX_POINTS
    }

    private fun tooMany() = Result.Problem("This route has more than $MAX_POINTS points. That is the most the chart shows.")

    private fun gpx(tags: Tags, fallbackName: String): Result {
        val b = Builder()
        val lines = ArrayList<List<RoutePoint>>()
        val wpts = ArrayList<RoutePoint>()
        var routeName = ""
        var line: ArrayList<RoutePoint>? = null
        var open: Tag? = null           // the rtept or wpt being read
        var nameOf: String? = null      // "rte", "rtept" or "wpt" whose <name> is being read
        val nameText = StringBuilder()
        var hasTrack = false
        while (true) {
            val t = tags.next() ?: break
            when {
                t.text != null -> if (nameOf != null) nameText.append(t.text)
                t.end -> when (t.name) {
                    "name" -> {
                        if (nameOf == "rte" && routeName.isEmpty()) routeName = nameText.toString().trim()
                        if (nameOf == "rtept" || nameOf == "wpt") open = open?.withName(nameText.toString())
                        nameOf = null
                    }
                    "rtept" -> { open?.let { o -> b.point(o.attr("lat"), o.attr("lon"), o.pointName)?.let { line?.add(it) } }; open = null }
                    "wpt" -> { open?.let { o -> b.point(o.attr("lat"), o.attr("lon"), o.pointName)?.let { wpts.add(it) } }; open = null }
                    "rte" -> { line?.takeIf { it.isNotEmpty() }?.let { lines.add(it) }; line = null }
                }
                else -> when (t.name) {
                    "rte" -> line = ArrayList()
                    "rtept", "wpt" -> if (t.selfClosing) {
                        b.point(t.attr("lat"), t.attr("lon"), "")?.let { if (t.name == "wpt") wpts.add(it) else line?.add(it) }
                    } else {
                        open = t
                    }
                    "name" -> if (!t.selfClosing) {
                        nameOf = when {
                            open != null -> open.name
                            line != null -> "rte"
                            else -> null
                        }
                        nameText.setLength(0)
                    }
                    "trk" -> hasTrack = true
                }
            }
            if (b.tooMany()) return tooMany()
        }
        // Waypoints alone, with no route: they are the route, in the order the file gives them.
        val (shownLines, marks) = if (lines.isEmpty() && wpts.size >= 2) Pair(listOf<List<RoutePoint>>(wpts), emptyList<RoutePoint>()) else Pair(lines, wpts)
        if (shownLines.isEmpty() && marks.isEmpty()) {
            return Result.Problem(if (hasTrack && b.skipped == 0) "This file has a track only, not a route. Save the route itself as .gpx." else NO_POINTS)
        }
        return Result.Ok(RouteFile(routeName.ifEmpty { fallbackName }, shownLines, marks), b.skipped)
    }

    private fun rtz(tags: Tags, fallbackName: String): Result {
        val b = Builder()
        val line = ArrayList<RoutePoint>()
        var routeName = ""
        var waypoint: Tag? = null
        var hadPosition = false
        while (true) {
            val t = tags.next() ?: break
            if (t.text != null) continue
            when {
                t.end -> if (t.name == "waypoint") {
                    if (!hadPosition) b.skipped++
                    waypoint = null
                }
                t.name == "routeInfo" -> routeName = t.attr("routeName").orEmpty().trim()
                t.name == "waypoint" -> {
                    if (t.selfClosing) b.skipped++ else { waypoint = t; hadPosition = false }
                }
                t.name == "position" && waypoint != null && !hadPosition -> {
                    hadPosition = true
                    b.point(t.attr("lat"), t.attr("lon"), waypoint.attr("name").orEmpty())?.let { line.add(it) }
                }
            }
            if (b.tooMany()) return tooMany()
        }
        if (line.isEmpty()) return Result.Problem(NO_POINTS)
        return Result.Ok(RouteFile(routeName.ifEmpty { fallbackName }, listOf(line), emptyList()), b.skipped)
    }

    /** One piece of the XML: an element start or end (name without its prefix, attributes) or text. */
    private class Tag(val name: String, val attrs: Map<String, String>, val end: Boolean, val selfClosing: Boolean,
                      val text: String? = null, val pointName: String = "") {
        fun attr(key: String): String? = attrs[key]
        fun withName(n: String) = Tag(name, attrs, end, selfClosing, text, n.trim())
    }

    /** A small XML tag reader: enough for route files, which are plain XML. DTDs are skipped, never read. */
    private class Tags(private val s: String) {
        private var i = 0

        fun firstElement(): String? {
            while (true) {
                val t = next() ?: return null
                if (t.text != null) { if (t.text.isNotBlank()) return null else continue }
                return if (t.end) null else t.name
            }
        }

        fun next(): Tag? {
            while (i < s.length) {
                if (s[i] != '<') {
                    val at = s.indexOf('<', i).let { if (it < 0) s.length else it }
                    val text = s.substring(i, at)
                    i = at
                    return Tag("", emptyMap(), end = false, selfClosing = false, text = decode(text))
                }
                when {
                    s.startsWith("<!--", i) -> i = s.indexOf("-->", i).let { if (it < 0) s.length else it + 3 }
                    s.startsWith("<![CDATA[", i) -> {
                        val endAt = s.indexOf("]]>", i).let { if (it < 0) s.length else it }
                        val text = s.substring(i + 9, endAt)
                        i = minOf(s.length, endAt + 3)
                        return Tag("", emptyMap(), end = false, selfClosing = false, text = text)
                    }
                    s.startsWith("<?", i) -> i = s.indexOf("?>", i).let { if (it < 0) s.length else it + 2 }
                    s.startsWith("<!", i) -> i = skipDeclaration(i)
                    else -> {
                        val close = s.indexOf('>', i)
                        if (close < 0) { i = s.length; return null }
                        val body = s.substring(i + 1, close)
                        i = close + 1
                        val end = body.startsWith("/")
                        val selfClosing = body.endsWith("/")
                        val inner = body.removePrefix("/").removeSuffix("/").trim()
                        val nameEnd = inner.indexOfFirst { it.isWhitespace() }.let { if (it < 0) inner.length else it }
                        val name = inner.substring(0, nameEnd).substringAfter(':')
                        if (name.isEmpty()) continue
                        val attrs = HashMap<String, String>()
                        for (m in ATTR.findAll(inner.substring(nameEnd))) {
                            attrs[m.groupValues[1].substringAfter(':')] = decode(m.groupValues[3].ifEmpty { m.groupValues[4] })
                        }
                        return Tag(name, attrs, end, selfClosing)
                    }
                }
            }
            return null
        }

        /** Skips <!DOCTYPE ...> with any [...] part inside it. */
        private fun skipDeclaration(from: Int): Int {
            var depth = 0
            var j = from
            while (j < s.length) {
                when (s[j]) {
                    '[' -> depth++
                    ']' -> depth--
                    '>' -> if (depth <= 0) return j + 1
                }
                j++
            }
            return s.length
        }

        companion object {
            private val ATTR = Regex("""([\w:.-]+)\s*=\s*("([^"]*)"|'([^']*)')""")
            private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);")

            private fun char(code: Int?): String? = code?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }

            fun decode(t: String): String = if (!t.contains('&')) t else ENTITY.replace(t) { m ->
                val e = m.groupValues[1]
                when {
                    e == "amp" -> "&"; e == "lt" -> "<"; e == "gt" -> ">"; e == "quot" -> "\""; e == "apos" -> "'"
                    e.startsWith("#x") -> char(e.substring(2).toIntOrNull(16)) ?: m.value
                    else -> char(e.substring(1).toIntOrNull()) ?: m.value
                }
            }
        }
    }
}
