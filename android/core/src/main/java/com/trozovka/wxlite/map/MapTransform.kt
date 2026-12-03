package com.trozovka.wxlite.map

/**
 * A minimal 2D affine transform (uniform scale + translate) mapping world
 * coordinates to screen pixels: screen = world * scale + translate.
 *
 * Deliberately not android.graphics.Matrix — that class can't be exercised
 * in a plain JVM unit test (same category of problem as org.json elsewhere
 * in this codebase, confirmed empirically), and the actual pan/zoom math
 * needed here is simple enough not to need it. Keeping it as pure data
 * lets the pinch-zoom-around-focal-point and pan math be unit tested
 * without a device or emulator.
 */
data class MapTransform(
    val scale: Double,
    val translateX: Double,
    val translateY: Double,
) {
    fun worldToScreen(worldX: Double, worldY: Double): Pair<Double, Double> =
        Pair(worldX * scale + translateX, worldY * scale + translateY)

    fun screenToWorld(screenX: Double, screenY: Double): Pair<Double, Double> =
        Pair((screenX - translateX) / scale, (screenY - translateY) / scale)

    /** Shifts the view by ([dx], [dy]) screen pixels — a drag/scroll pan. */
    fun panned(dx: Double, dy: Double): MapTransform = copy(translateX = translateX + dx, translateY = translateY + dy)

    /** Returns a transform (same scale) that puts the given world point
     * exactly at the center of a [viewWidth] x [viewHeight] screen — the
     * math behind "recenter the camera on this location." Pulled out of
     * the (untestable) View layer specifically so this can be locked down
     * with a real test, independent of whether the caller remembers to
     * invoke it at the right time. */
    fun centeredOn(worldX: Double, worldY: Double, viewWidth: Double, viewHeight: Double): MapTransform =
        copy(
            translateX = viewWidth / 2.0 - worldX * scale,
            translateY = viewHeight / 2.0 - worldY * scale,
        )

    /**
     * Scales by [factor] around the screen point ([focusX], [focusY]) —
     * standard pinch-zoom behavior: whatever world point is currently under
     * the fingers stays under the fingers, clamped to [minScale]..[maxScale].
     */
    fun zoomed(factor: Double, focusX: Double, focusY: Double, minScale: Double, maxScale: Double): MapTransform {
        val newScale = (scale * factor).coerceIn(minScale, maxScale)
        val actualFactor = newScale / scale
        val newTranslateX = focusX - (focusX - translateX) * actualFactor
        val newTranslateY = focusY - (focusY - translateY) * actualFactor
        return copy(scale = newScale, translateX = newTranslateX, translateY = newTranslateY)
    }

    /**
     * Keeps the view on the world (same rule as the PassPlan map):
     *  - zoom out stops when the whole world fills the box, so there is never
     *    empty space above, below or beside the map;
     *  - north and south stop at the poles;
     *  - east and west the world repeats, so the view is only brought back to
     *    the copy of the world whose centre longitude lies between 180 W and 180 E.
     * World units are degrees: x = longitude, y = minus latitude.
     */
    fun keptOnWorld(viewWidth: Double, viewHeight: Double): MapTransform {
        if (viewWidth <= 0.0 || viewHeight <= 0.0) return this
        var t = this
        val min = minScaleFor(viewWidth, viewHeight)
        if (t.scale < min) t = t.zoomed(min / t.scale, viewWidth / 2.0, viewHeight / 2.0, min, Double.MAX_VALUE)
        // poles: world y runs from -90 (north, top) to +90 (south, bottom)
        val maxTy = 90.0 * t.scale                  // north pole on the top edge
        val minTy = viewHeight - 90.0 * t.scale     // south pole on the bottom edge
        t = t.copy(translateY = if (minTy > maxTy) (minTy + maxTy) / 2.0 else t.translateY.coerceIn(minTy, maxTy))
        // east and west: stay on the nearest copy of the world
        val centreLon = (viewWidth / 2.0 - t.translateX) / t.scale
        val turns = Math.floor((centreLon + 180.0) / 360.0)
        if (turns != 0.0) t = t.copy(translateX = t.translateX + turns * 360.0 * t.scale)
        return t
    }

    companion object {
        /** The smallest scale (pixels per degree) at which the whole world fills the box. */
        fun minScaleFor(viewWidth: Double, viewHeight: Double): Double = maxOf(viewWidth / 360.0, viewHeight / 180.0)

        /** A longitude brought into 180 W .. 180 E. */
        fun normLon(lon: Double): Double {
            var l = (lon + 180.0) % 360.0
            if (l < 0) l += 360.0
            return l - 180.0
        }

        /** The copies of the world (0 = the plain one, 1 = one turn east, -1 = one turn west) seen between two longitudes. */
        fun worldCopies(leftLon: Double, rightLon: Double): IntRange =
            Math.floor((leftLon + 180.0) / 360.0).toInt()..Math.floor((rightLon + 180.0) / 360.0).toInt()
    }
}
