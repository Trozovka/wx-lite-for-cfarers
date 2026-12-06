package com.trozovka.wxlite.chart

/**
 * Cuts shapes down to the box of the screen before they are drawn. Zoomed
 * in, a continent is tens of thousands of pixels wide; some phones cannot
 * draw a shape that large, so only the part in the box is handed over.
 */
object ScreenClip {
    /** Bits telling on which sides of the box a point lies outside (0 = inside). */
    fun outcode(x: Float, y: Float, left: Float, top: Float, right: Float, bottom: Float): Int {
        var code = 0
        if (x < left) code = code or 1 else if (x > right) code = code or 2
        if (y < top) code = code or 4 else if (y > bottom) code = code or 8
        return code
    }

    /**
     * Cuts a closed shape ([n] points in [xs], [ys]) to the box. The result goes to [outXs], [outYs]
     * (each at least 2 * n + 8 long); the number of points is returned (0 = nothing in the box).
     */
    fun polygon(
        xs: FloatArray, ys: FloatArray, n: Int,
        left: Float, top: Float, right: Float, bottom: Float,
        outXs: FloatArray, outYs: FloatArray, tmpXs: FloatArray, tmpYs: FloatArray,
    ): Int {
        // one side of the box at a time; a/b swap roles as source and target
        var count = side(xs, ys, n, tmpXs, tmpYs, 0, left)
        count = side(tmpXs, tmpYs, count, outXs, outYs, 1, right)
        count = side(outXs, outYs, count, tmpXs, tmpYs, 2, top)
        count = side(tmpXs, tmpYs, count, outXs, outYs, 3, bottom)
        return count
    }

    private fun inside(x: Float, y: Float, edge: Int, limit: Float): Boolean = when (edge) {
        0 -> x >= limit
        1 -> x <= limit
        2 -> y >= limit
        else -> y <= limit
    }

    private fun side(xs: FloatArray, ys: FloatArray, n: Int, outXs: FloatArray, outYs: FloatArray, edge: Int, limit: Float): Int {
        var count = 0
        if (n == 0) return 0
        var px = xs[n - 1]; var py = ys[n - 1]
        var pIn = inside(px, py, edge, limit)
        for (i in 0 until n) {
            val x = xs[i]; val y = ys[i]
            val isIn = inside(x, y, edge, limit)
            if (isIn != pIn) {
                // the point where the side of the box is crossed
                if (edge < 2) {
                    val t = (limit - px) / (x - px)
                    outXs[count] = limit; outYs[count] = py + (y - py) * t
                } else {
                    val t = (limit - py) / (y - py)
                    outXs[count] = px + (x - px) * t; outYs[count] = limit
                }
                count++
            }
            if (isIn) { outXs[count] = x; outYs[count] = y; count++ }
            px = x; py = y; pIn = isIn
        }
        return count
    }
}
