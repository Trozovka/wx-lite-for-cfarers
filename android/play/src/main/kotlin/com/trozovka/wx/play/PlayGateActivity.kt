package com.trozovka.wx.play

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.trozovka.wxlite.MainActivity

/**
 * Start screen of the Google Play build: one app, free 1-day forecast, Pro (one-time Google Play
 * purchase of [PRODUCT_ID]) = full 10-day forecast. If Pro is already owned it opens the chart at once.
 * The chart itself is the shared WX core; only the EXTRA_TIER extra differs (FREE / PAID).
 */
class PlayGateActivity : Activity() {

    private lateinit var status: TextView
    private var opened = false
    private val prefs by lazy { getSharedPreferences("wx_gate", MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())

    /** Pro was seen owned the last time Google Play answered: kept so Pro still opens at sea with no connection. */
    private var proSeen: Boolean
        get() = prefs.getBoolean(KEY_PRO_SEEN, false)
        set(value) { prefs.edit().putBoolean(KEY_PRO_SEEN, value).apply() }

    private val listener = PurchasesUpdatedListener { result, purchases ->
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.firstOrNull { owns(it) }?.let { acknowledgeThenOpen(it) }
            BillingClient.BillingResponseCode.USER_CANCELED -> say("Purchase cancelled. You can keep using the free 1-day forecast.")
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> { proSeen = true; open(paid = true) }
            else -> say("Google Play could not finish the purchase (code ${result.responseCode}). Please try again later.")
        }
    }

    private val billing by lazy {
        BillingClient.newBuilder(this)
            .setListener(listener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(SLATE)
        }
        root.addView(TextView(this).apply {
            text = "${getString(R.string.app_name)}\nv$version"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE); textSize = 20f; setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(TEAL_BAR); setPadding(24, 36, 24, 36)
        })
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        body.addView(text("Marine weather chart that works offline: wind, highs and lows with isobars, and tropical cyclones. One small download, then no internet needed.", 16f))
        body.addView(text("Free: 1-day forecast.\nPro (one payment): the full 10-day forecast.", 16f, bold = true))
        body.addView(Button(this).apply {
            text = "Buy Pro (10-day forecast)"
            setOnClickListener { buyPro() }
        })
        body.addView(Button(this).apply {
            text = "Continue with free (1-day)"
            setOnClickListener { open(paid = false) }
        })
        status = text("", 14f)
        body.addView(status)
        root.addView(body)
        setContentView(root)

        // Google Play may not answer at sea (no connection, Play Store not signed in). Pro bought earlier
        // then still opens from what was seen last time, after a short wait for a real answer.
        if (proSeen) main.postDelayed({ if (!opened && !isFinishing) open(paid = true) }, OFFLINE_WAIT_MS)

        try {
            billing.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        if (proSeen) open(paid = true)
                        return
                    }
                    billing.queryPurchasesAsync(
                        QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
                    ) { queried, list ->
                        if (queried.responseCode != BillingClient.BillingResponseCode.OK) {
                            if (proSeen) open(paid = true)
                            return@queryPurchasesAsync
                        }
                        val owned = list.firstOrNull { owns(it) }
                        if (owned != null) {
                            acknowledgeThenOpen(owned)
                        } else {
                            // Play answered and Pro is not owned (refunded, other account): stay on this page.
                            proSeen = false
                            runOnUiThread { main.removeCallbacksAndMessages(null) }
                        }
                    }
                }
                override fun onBillingServiceDisconnected() {}
            })
        } catch (e: Exception) {
            // a phone without Google Play: the free forecast still works
            say("Google Play is not available on this phone. You can use the free 1-day forecast.")
        }
    }

    private fun text(t: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(ON_DARK); setPadding(0, 12, 0, 24)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun say(msg: String) = runOnUiThread { status.text = msg }

    private fun owns(p: Purchase) = PRODUCT_ID in p.products && p.purchaseState == Purchase.PurchaseState.PURCHASED

    private fun acknowledgeThenOpen(p: Purchase) {
        proSeen = true
        if (!p.isAcknowledged) {
            // Unacknowledged one-time purchases are refunded by Google after 3 days.
            billing.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {}
        }
        open(paid = true)
    }

    private fun buyPro() {
        if (!billing.isReady) { say("Could not reach Google Play. Check that the Play Store app is signed in, then try again."); return }
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.INAPP).build()),
        ).build()
        say("Opening Google Play")
        billing.queryProductDetailsAsync(params) { _, result ->
            val details = result.productDetailsList.firstOrNull()
            if (details == null) { say("Pro is not available to buy right now. Please try again later."); return@queryProductDetailsAsync }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                billing.launchBillingFlow(this, BillingFlowParams.newBuilder().setProductDetailsParamsList(
                    listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()),
                ).build())
            }
        }
    }

    private fun open(paid: Boolean) = runOnUiThread {
        if (opened || isFinishing || isDestroyed) return@runOnUiThread
        opened = true
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TIER, if (paid) "PAID" else "FREE"))
        finish()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        runCatching { billing.endConnection() }
        super.onDestroy()
    }

    companion object {
        /** Must match the one-time product created in Play Console. */
        const val PRODUCT_ID = "pro_unlock"
        private const val KEY_PRO_SEEN = "pro_seen"
        /** How long to wait for Google Play before Pro opens from what was seen last time. */
        private const val OFFLINE_WAIT_MS = 4000L
        private val TEAL_BAR = Color.rgb(0, 105, 92)
        private val SLATE = Color.rgb(38, 50, 56)
        private val ON_DARK = Color.rgb(236, 239, 241)
    }
}
