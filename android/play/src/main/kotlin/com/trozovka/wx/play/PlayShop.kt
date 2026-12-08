package com.trozovka.wx.play

import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.trozovka.wxlite.ProShop
import java.util.concurrent.CopyOnWriteArrayList

/** The Google Play build: puts the Google Play shop in place before any screen opens. */
class WxPlayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ProShop.current = PlayShop(this)
    }
}

/**
 * Pro unlock (one-time product [PRODUCT_ID]) through Google Play Billing. The app opens straight on the
 * chart; this works in the background. Pro, once confirmed by Google Play, is kept on the phone so it
 * holds at sea with no connection, and is taken back only when Google Play answers that it is not owned.
 */
class PlayShop(private val app: Application) : ProShop {
    private val prefs = app.getSharedPreferences("wx_gate", Application.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<(Boolean) -> Unit>()
    private var buyAnswer: ((String) -> Unit)? = null
    private val waiting = ArrayList<(Boolean) -> Unit>()
    private var connecting = false

    override val isPro: Boolean get() = prefs.getBoolean(KEY_PRO_SEEN, false)

    private fun setPro(pro: Boolean) {
        val was = isPro
        prefs.edit().putBoolean(KEY_PRO_SEEN, pro).apply()
        if (was != pro) main.post { for (l in listeners) l(pro) }
    }

    override fun addListener(listener: (Boolean) -> Unit) { listeners.add(listener) }
    override fun removeListener(listener: (Boolean) -> Unit) { listeners.remove(listener) }

    private val purchases = PurchasesUpdatedListener { result, list ->
        val say: String = when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val mine = list?.firstOrNull { PRODUCT_ID in it.products }
                when (mine?.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> { acknowledge(mine); setPro(true); "Pro is on: 10-day forecast" }
                    Purchase.PurchaseState.PENDING -> "Payment pending. Pro turns on when Google Play confirms it."
                    else -> "Google Play did not finish the purchase. Please try again."
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> "Purchase cancelled"
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> { setPro(true); "You already have Pro: 10-day forecast" }
            else -> "Google Play could not finish the purchase (code ${result.responseCode}). Please try again later."
        }
        val answer = buyAnswer
        buyAnswer = null
        main.post { answer?.invoke(say) }
    }

    private val client: BillingClient = BillingClient.newBuilder(app)
        .setListener(purchases)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    /** Runs [block] with true once Google Play is connected, false when it cannot be. Answers on the main thread. */
    private fun connected(block: (Boolean) -> Unit) {
        main.post {
            if (client.isReady) { block(true); return@post }
            waiting.add(block)
            if (connecting) return@post
            connecting = true
            try {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        finish(result.responseCode == BillingClient.BillingResponseCode.OK)
                    }
                    override fun onBillingServiceDisconnected() {}
                })
            } catch (e: Exception) {
                finish(false)       // a phone without Google Play
            }
        }
    }

    private fun finish(ok: Boolean) {
        main.post {
            connecting = false
            val blocks = ArrayList(waiting)
            waiting.clear()
            for (b in blocks) b(ok)
        }
    }

    private fun owned(answer: (ok: Boolean, owned: Purchase?) -> Unit) = connected { ok ->
        if (!ok) { answer(false, null); return@connected }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, list ->
            val mine = list.firstOrNull { PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            main.post { answer(result.responseCode == BillingClient.BillingResponseCode.OK, mine) }
        }
    }

    private fun acknowledge(p: Purchase) {
        // Unacknowledged one-time purchases are refunded by Google after 3 days.
        if (!p.isAcknowledged) {
            runCatching { client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {} }
        }
    }

    override fun check() = owned { ok, mine ->
        if (!ok) return@owned           // no answer: keep what was seen last time
        mine?.let { acknowledge(it) }
        setPro(mine != null)
    }

    override fun restore(answer: (String) -> Unit) = owned { ok, mine ->
        when {
            !ok -> answer("Could not reach Google Play. Try again with internet.")
            mine != null -> { acknowledge(mine); setPro(true); answer("Pro restored: 10-day forecast") }
            else -> { setPro(false); answer("No Pro purchase found on this Google account") }
        }
    }

    private fun details(answer: (ProductDetails?) -> Unit) = connected { ok ->
        if (!ok) { answer(null); return@connected }
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.INAPP).build()),
        ).build()
        client.queryProductDetailsAsync(params) { _, result ->
            val d = result.productDetailsList.firstOrNull()
            main.post { answer(d) }
        }
    }

    @Suppress("DEPRECATION")
    override fun price(answer: (String?) -> Unit) = details { d -> answer(d?.oneTimePurchaseOfferDetails?.formattedPrice) }

    override fun buy(activity: Activity, answer: (String) -> Unit) = details { d ->
        if (d == null) { answer("Could not reach Google Play. Check the internet and that the Play Store is signed in."); return@details }
        if (activity.isFinishing || activity.isDestroyed) return@details
        buyAnswer = answer
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()),
        ).build())
        if (result.responseCode != BillingClient.BillingResponseCode.OK && result.responseCode != BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            buyAnswer = null
            answer("Google Play could not open the purchase (code ${result.responseCode}).")
        }
    }

    companion object {
        /** Must match the one-time product created in Play Console. */
        const val PRODUCT_ID = "pro_unlock"
        /** The same key the 1.0.8 start page used, so Pro already seen stays seen. */
        private const val KEY_PRO_SEEN = "pro_seen"
    }
}
