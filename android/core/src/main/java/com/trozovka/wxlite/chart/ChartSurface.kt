package com.trozovka.wxlite.chart

/**
 * The few drawing calls the chart needs. The chart is drawn through this,
 * not straight on an Android Canvas, so the very same drawing code can run
 * on the phone and in a test on a computer (where it is saved as a picture
 * and looked at). Colours are ARGB numbers. Sizes are screen pixels.
 */
interface ChartSurface {
    /** Starts a new, empty path. */
    fun pathStart()
    fun pathMove(x: Float, y: Float)
    fun pathLine(x: Float, y: Float)
    fun pathClose()
    /** Fills the path. It stays, so it can also be stroked. */
    fun pathFill(color: Int, antiAlias: Boolean = true)
    fun pathStroke(color: Int, width: Float, dash: FloatArray? = null)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float)
    fun circle(cx: Float, cy: Float, radius: Float, color: Int, fill: Boolean, width: Float = 1f)
    fun rect(left: Float, top: Float, right: Float, bottom: Float, color: Int, fill: Boolean, width: Float = 1f)

    /** [align]: 0 = x is the left end, 1 = the middle, 2 = the right end. y is the baseline. [halo] 0 = none. */
    fun text(text: String, x: Float, y: Float, size: Float, color: Int, align: Int = 1, bold: Boolean = true, halo: Int = 0)
    fun textWidth(text: String, size: Float, bold: Boolean = true): Float
}

/** Day chart (ink on paper, like a weather fax) and night chart (light on dark, for the bridge at night). */
class ChartPalette(
    val sea: Int,
    val land: Int,
    val coast: Int,
    val grid: Int,
    val gridLabel: Int,
    val isobar: Int,
    val ink: Int,
    val high: Int,
    val low: Int,
    val cyclone: Int,
    val gale: Int,
    val windLight: Int,
    val wind: Int,
    val route: Int,
    val hatch: Int,
    val quietText: Int,
    val box: Int,
    /** Colour of a low, lightest first: below 1000, 992, 984, 976 hPa. */
    val tint: IntArray,
    /** Colour laid over strong wind, see-through, once per limit: the areas over each other grow darker. */
    val windTint: Int = 0,
    /** A route opened from a file: a pink-red that no weather mark uses, clear on the day and the night chart. */
    val fileRoute: Int = rgb(216, 27, 96),
) {
    companion object {
        fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        val DAY = ChartPalette(
            sea = rgb(252, 252, 249),
            land = rgb(226, 222, 206),
            coast = rgb(150, 142, 120),
            grid = rgb(214, 216, 212),
            gridLabel = rgb(120, 122, 116),
            isobar = rgb(28, 44, 84),
            ink = rgb(17, 17, 17),
            high = rgb(20, 60, 150),
            low = rgb(190, 20, 20),
            cyclone = rgb(214, 0, 36),
            gale = rgb(130, 30, 160),
            windLight = rgb(128, 136, 142),
            wind = rgb(40, 48, 56),
            route = rgb(0, 121, 107),
            hatch = rgb(222, 224, 220),
            quietText = rgb(96, 100, 100),
            box = rgb(255, 255, 255),
            tint = intArrayOf(rgb(255, 240, 178), rgb(255, 213, 128), rgb(255, 171, 104), rgb(244, 124, 100)),
            windTint = (0x2A shl 24) or (130 shl 16) or (30 shl 8) or 160,
        )

        val NIGHT = ChartPalette(
            sea = rgb(15, 24, 31),
            land = rgb(46, 56, 60),
            coast = rgb(104, 116, 118),
            grid = rgb(36, 48, 56),
            gridLabel = rgb(120, 140, 150),
            isobar = rgb(214, 224, 234),
            ink = rgb(236, 239, 241),
            high = rgb(130, 177, 255),
            low = rgb(255, 110, 96),
            cyclone = rgb(255, 64, 80),
            gale = rgb(216, 150, 236),
            windLight = rgb(104, 120, 130),
            wind = rgb(190, 202, 210),
            route = rgb(77, 208, 190),
            hatch = rgb(34, 46, 54),
            quietText = rgb(150, 164, 172),
            box = rgb(24, 36, 44),
            tint = intArrayOf(rgb(74, 62, 24), rgb(104, 72, 22), rgb(134, 68, 26), rgb(156, 48, 44)),
            windTint = (0x30 shl 24) or (200 shl 16) or (120 shl 8) or 230,
        )
    }
}
