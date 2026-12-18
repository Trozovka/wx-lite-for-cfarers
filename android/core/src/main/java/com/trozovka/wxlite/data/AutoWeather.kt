package com.trozovka.wxlite.data

/**
 * What the chart fetches by itself when it opens. Once per opening of the app, never in a loop:
 * ship internet is paid by the byte.
 *
 * - No weather on the phone: the world weather.
 * - Weather on the phone, but all of it past its last forecast time: it is as good as none, so the
 *   same sea areas are fetched again (the world, if the phone had the world).
 * - Any weather still in date: nothing. Old areas beside it are hatched and wait for Download weather.
 */
object AutoWeather {
    sealed class Plan {
        object Nothing : Plan()
        object World : Plan()
        /** The sea areas already on the phone, fetched again, in the order of [Tiles.all]. */
        data class Again(val tileIds: List<String>) : Plan()
    }

    /**
     * [running] = a download is running now; [triedThisOpening] = the chart already fetched by itself
     * since the app was opened; [cancelled] = the user cancelled the world weather in this run.
     */
    fun plan(index: WeatherIndex, nowSeconds: Long, running: Boolean, triedThisOpening: Boolean, cancelled: Boolean): Plan {
        if (running || triedThisOpening || cancelled) return Plan.Nothing
        if (index.isEmpty) return Plan.World
        val last = index.lastTime ?: return Plan.World
        // a clock not set (before 2001) must not fetch at every opening
        if (nowSeconds < MIN_CLOCK_SECONDS || last >= nowSeconds) return Plan.Nothing
        val known = Tiles.all()
        val again = known.filter { it in index.tileIds }
        return when {
            again.isEmpty() -> Plan.World          // only unknown folders: treat as none
            again.size == known.size -> Plan.World
            else -> Plan.Again(again)
        }
    }

    private const val MIN_CLOCK_SECONDS = 1_000_000_000L
}
