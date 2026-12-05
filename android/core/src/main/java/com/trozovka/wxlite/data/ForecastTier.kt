package com.trozovka.wxlite.data

/**
 * Free = 1-day forecast, Pro = 10-day forecast. MainActivity (also in this
 * module) picks the tier from an intent extra (EXTRA_TIER). The direct-download
 * build starts it with no extra and gets FREE. The Google Play build starts it
 * from PlayGateActivity with PAID once the Pro unlock is owned, else FREE.
 */
enum class ForecastTier(val maxHour: Int) {
    FREE(24),
    PAID(240),
}

fun List<Int>.filterByTier(tier: ForecastTier): List<Int> = filter { it <= tier.maxHour }
