package com.trozovka.wxlite.chart

/**
 * One contour line as a chain of points. [rows] and [cols] are grid positions
 * (fractional). Columns run on past the last column when the line crosses
 * longitude 180, so the line is never broken there.
 */
class ContourLine(val level: Double, val rows: FloatArray, val cols: FloatArray, val closed: Boolean) {
    val size: Int get() = rows.size
    val colMin: Float = cols.minOrNull() ?: 0f
    val colMax: Float = cols.maxOrNull() ?: 0f
    val rowMin: Float = rows.minOrNull() ?: 0f
    val rowMax: Float = rows.maxOrNull() ?: 0f
}

/**
 * Contour lines (isobars, wind speed limits) from a grid, as joined chains
 * instead of loose pieces: a chain can be drawn as one smooth line, labelled
 * along its length, and a closed chain is known to be closed.
 *
 * Squares with a missing corner (NaN) are skipped, so a line simply stops at
 * the edge of the downloaded weather.
 */
object Contours {
    /** [value] gives the grid value at (row, col) or NaN. With [wrap] the columns join round the world. */
    fun trace(
        nRows: Int,
        nCols: Int,
        wrap: Boolean,
        levels: DoubleArray,
        value: (row: Int, col: Int) -> Float,
    ): List<ContourLine> {
        val out = ArrayList<ContourLine>()
        if (nRows < 2 || nCols < 2 || levels.isEmpty()) return out
        val cellCols = if (wrap) nCols else nCols - 1
        // One list of pieces per level. A piece joins two square edges; an edge is known by a
        // number so that the same edge reached from two squares is one and the same point.
        val pieces = HashMap<Double, ArrayList<LongArray>>()
        for (r in 0 until nRows - 1) {
            for (c in 0 until cellCols) {
                val c1 = if (wrap) (c + 1) % nCols else c + 1
                val a = value(r, c); val b = value(r, c1)
                val d = value(r + 1, c); val e = value(r + 1, c1)
                if (a.isNaN() || b.isNaN() || d.isNaN() || e.isNaN()) continue
                val lo = minOf(minOf(a, b), minOf(d, e))
                val hi = maxOf(maxOf(a, b), maxOf(d, e))
                for (level in levels) {
                    if (level < lo || level >= hi) continue
                    var case = 0
                    if (a > level) case = case or 8
                    if (b > level) case = case or 4
                    if (e > level) case = case or 2
                    if (d > level) case = case or 1
                    if (case == 0 || case == 15) continue
                    // edges of this square: bottom (row r), right, top (row r+1), left
                    val bottom = edgeId(r, c, horizontal = true)
                    val top = edgeId(r + 1, c, horizontal = true)
                    val left = edgeId(r, c, horizontal = false)
                    val right = edgeId(r, c1, horizontal = false)
                    val list = pieces.getOrPut(level) { ArrayList() }
                    when (case) {
                        1, 14 -> list.add(longArrayOf(left, top))
                        2, 13 -> list.add(longArrayOf(top, right))
                        3, 12 -> list.add(longArrayOf(left, right))
                        4, 11 -> list.add(longArrayOf(bottom, right))
                        6, 9 -> list.add(longArrayOf(bottom, top))
                        7, 8 -> list.add(longArrayOf(left, bottom))
                        else -> { // 5 and 10: saddle, two pieces
                            list.add(longArrayOf(left, bottom))
                            list.add(longArrayOf(top, right))
                        }
                    }
                }
            }
        }
        for (level in levels) {
            val list = pieces[level] ?: continue
            chain(list, level, nCols, wrap, value, out)
        }
        return out
    }

    private fun edgeId(row: Int, col: Int, horizontal: Boolean): Long =
        (row.toLong() shl 21 or col.toLong()) shl 1 or (if (horizontal) 1L else 0L)

    private fun chain(
        list: ArrayList<LongArray>,
        level: Double,
        nCols: Int,
        wrap: Boolean,
        value: (Int, Int) -> Float,
        out: MutableList<ContourLine>,
    ) {
        // edge -> the (at most two) pieces that end on it
        val at = HashMap<Long, IntArray>(list.size * 2)
        for ((i, piece) in list.withIndex()) {
            for (edge in piece) {
                val slot = at.getOrPut(edge) { intArrayOf(-1, -1) }
                if (slot[0] < 0) slot[0] = i else slot[1] = i
            }
        }
        val used = BooleanArray(list.size)

        fun walk(startEdge: Long, firstPiece: Int): ContourLine {
            val rows = ArrayList<Float>()
            val cols = ArrayList<Float>()
            var prevCol = Float.NaN
            fun add(edge: Long) {
                val horizontal = edge and 1L == 1L
                val rc = edge shr 1
                val row = (rc shr 21).toInt()
                val col = (rc and 0x1FFFFF).toInt()
                var pr: Float; var pc: Float
                if (horizontal) {
                    val c1 = if (wrap) (col + 1) % nCols else col + 1
                    val v1 = value(row, col); val v2 = value(row, c1)
                    pr = row.toFloat(); pc = col + ((level - v1) / (v2 - v1)).toFloat()
                } else {
                    val v1 = value(row, col); val v2 = value(row + 1, col)
                    pr = row + ((level - v1) / (v2 - v1)).toFloat(); pc = col.toFloat()
                }
                if (wrap && !prevCol.isNaN()) {
                    while (pc - prevCol > nCols / 2f) pc -= nCols
                    while (prevCol - pc > nCols / 2f) pc += nCols
                }
                prevCol = pc
                rows.add(pr); cols.add(pc)
            }
            var edge = startEdge
            var piece = firstPiece
            add(edge)
            var closed = false
            while (piece >= 0 && !used[piece]) {
                used[piece] = true
                val p = list[piece]
                edge = if (p[0] == edge) p[1] else p[0]
                if (edge == startEdge) { closed = true; break }
                add(edge)
                val slot = at[edge]!!
                piece = if (slot[0] == piece) slot[1] else slot[0]
            }
            return ContourLine(level, rows.toFloatArray(), cols.toFloatArray(), closed)
        }

        // open lines first: start from an edge where only one piece ends
        for ((edge, slot) in at) {
            if (slot[1] >= 0) continue
            if (used[slot[0]]) continue
            out.add(walk(edge, slot[0]))
        }
        // what is left are closed rings
        for (i in list.indices) {
            if (used[i]) continue
            out.add(walk(list[i][0], i))
        }
    }

    /** Rounds the corners of a line once (Chaikin), keeping the end points of an open line. */
    fun smooth(line: ContourLine): ContourLine {
        val n = line.size
        if (n < 3) return line
        val rows = ArrayList<Float>(n * 2)
        val cols = ArrayList<Float>(n * 2)
        val last = if (line.closed) n else n - 1
        if (!line.closed) { rows.add(line.rows[0]); cols.add(line.cols[0]) }
        for (i in 0 until last) {
            val j = (i + 1) % n
            val r0 = line.rows[i]; val c0 = line.cols[i]
            val r1 = line.rows[j]; val c1 = line.cols[j]
            rows.add(r0 * 0.75f + r1 * 0.25f); cols.add(c0 * 0.75f + c1 * 0.25f)
            rows.add(r0 * 0.25f + r1 * 0.75f); cols.add(c0 * 0.25f + c1 * 0.75f)
        }
        if (!line.closed) { rows.add(line.rows[n - 1]); cols.add(line.cols[n - 1]) }
        return ContourLine(line.level, rows.toFloatArray(), cols.toFloatArray(), line.closed)
    }
}
