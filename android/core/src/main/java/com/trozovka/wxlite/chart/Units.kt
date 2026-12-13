package com.trozovka.wxlite.chart

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Units for what the chart writes: wind speed and pressure. Display only: the weather files and every
 * calculation stay in knots and hPa, and the words are made from them at the last moment.
 * Wind barbs stay in knots (a long feather is 10 kt by definition), and the speed a low moves at stays
 * in knots, like a ship's speed.
 */
enum class WindUnit(val key: String, val label: String) {
    KNOTS("kt", "Knots"),
    MPS("mps", "Metres per second (m/s)"),
    KMH("kmh", "Kilometres per hour (km/h)"),
    BEAUFORT("bft", "Beaufort force");

    /** The number alone: "40", "21", "74", "8". */
    fun number(knots: Double): String = when (this) {
        KNOTS -> knots.roundToInt().toString()
        MPS -> (knots * MPS_PER_KNOT).roundToInt().toString()
        KMH -> (knots * KMH_PER_KNOT).roundToInt().toString()
        BEAUFORT -> Beaufort.forceForKnots(knots).toString()
    }

    /** A wind speed in words for the chart: "40 kt", "21 m/s", "74 km/h", "F8". */
    fun format(knots: Double): String = when (this) {
        KNOTS -> "${number(knots)} kt"
        MPS -> "${number(knots)} m/s"
        KMH -> "${number(knots)} km/h"
        BEAUFORT -> "F${number(knots)}"
    }

    /** Several limits in one line: "28, 34, 48, 64 kt", "F7, F8, F10, F12". */
    fun list(knots: List<Double>): String = when (this) {
        BEAUFORT -> knots.joinToString(", ") { format(it) }
        else -> knots.joinToString(", ") { number(it) } + " " + format(0.0).substringAfter(' ')
    }

    companion object {
        const val MPS_PER_KNOT = 1852.0 / 3600.0
        const val KMH_PER_KNOT = 1.852
        fun ofKey(key: String?): WindUnit = values().firstOrNull { it.key == key } ?: KNOTS
    }
}

enum class PressureUnit(val key: String, val label: String, val short: String) {
    HPA("hpa", "Hectopascal (hPa)", "hPa"),
    INHG("inhg", "Inches of mercury (inHg)", "inHg");

    /** The number alone, as an isobar or a centre is labelled: "1012", "29.88". */
    fun number(hpa: Double): String = when (this) {
        HPA -> hpa.roundToInt().toString()
        INHG -> String.format(Locale.US, "%.2f", hpa * INHG_PER_HPA)
    }

    fun format(hpa: Double): String = "${number(hpa)} $short"

    companion object {
        /** 1 hPa = 0.02953 inHg (at 0 degrees C, the usual barometer reduction). */
        const val INHG_PER_HPA = 0.0295300
        fun ofKey(key: String?): PressureUnit = values().firstOrNull { it.key == key } ?: HPA
    }
}

/** The units the chart is drawn with. */
data class ChartUnits(val wind: WindUnit = WindUnit.KNOTS, val pressure: PressureUnit = PressureUnit.HPA) {
    companion object {
        val DEFAULT = ChartUnits()
    }
}
