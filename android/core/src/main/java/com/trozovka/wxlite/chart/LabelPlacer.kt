package com.trozovka.wxlite.chart

/**
 * Keeps chart labels off each other. Every label asks for its box first;
 * it gets it only if no label placed before overlaps. Labels are asked in
 * order of importance, so the less important one is the one left out.
 */
class LabelPlacer {
    private val boxes = ArrayList<FloatArray>()

    val placed: List<FloatArray> get() = boxes

    fun isFree(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        for (b in boxes) {
            if (left < b[2] && right > b[0] && top < b[3] && bottom > b[1]) return false
        }
        return true
    }

    /** Takes the box whatever is under it (for things that are always drawn). */
    fun reserve(left: Float, top: Float, right: Float, bottom: Float) {
        boxes.add(floatArrayOf(left, top, right, bottom))
    }

    /** Takes the box and returns true, or returns false and takes nothing. */
    fun tryPlace(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        if (!isFree(left, top, right, bottom)) return false
        reserve(left, top, right, bottom)
        return true
    }

    /**
     * Tries a box of [width] x [height] centred on each offset from ([x], [y]) in turn.
     * Returns the index of the first offset that fits (and takes it), or -1.
     */
    fun tryAround(x: Float, y: Float, width: Float, height: Float, offsets: Array<FloatArray>): Int {
        for ((i, o) in offsets.withIndex()) {
            val cx = x + o[0]; val cy = y + o[1]
            if (tryPlace(cx - width / 2f, cy - height / 2f, cx + width / 2f, cy + height / 2f)) return i
        }
        return -1
    }
}
