package com.trozovka.wxlite

import android.app.Activity

/**
 * The Pro unlock (10-day forecast), as the screens see it. The Google Play build puts its Google Play
 * Billing shop in [current] when the app starts; the direct-download build has none (Free only).
 * Every answer comes on the screen's own thread. Nothing here ever makes the chart wait.
 */
interface ProShop {
    /** Pro as last confirmed by Google Play, kept on the phone, so it holds at sea with no connection. */
    val isPro: Boolean

    /** Told when Pro turns on or off (bought, restored, or found refunded). */
    fun addListener(listener: (Boolean) -> Unit)
    fun removeListener(listener: (Boolean) -> Unit)

    /** Asks Google Play in the background whether Pro is owned. */
    fun check()

    /** The price as Google Play shows it ("USD 4.99"), or null when Play cannot be reached. */
    fun price(answer: (String?) -> Unit)

    /** Opens the Google Play purchase. [answer] gets what happened, in words. */
    fun buy(activity: Activity, answer: (String) -> Unit)

    /** Looks again for a Pro purchase on this Google account. */
    fun restore(answer: (String) -> Unit)

    companion object {
        @Volatile var current: ProShop? = null
    }
}
