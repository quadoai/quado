package com.quadrant.app.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.quadrant.core.account.Account
import com.quadrant.core.account.AccountClient
import com.quadrant.core.data.Plan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Buying in a copy from Google Play (7.20.1). Play's payments rules allow only Play's own checkout there,
 * so this copy never opens the website checkout: its buy buttons appear once Play's plans have loaded
 * (Play Console products `quado_plus` and `quado_ultra`, base plans `monthly` and `yearly`), and until
 * then there is nothing to tap. A purchase carries [Account.playTag] (a hash of the account), goes to our
 * server, which asks Google about it, puts the plan on the account and acknowledges it; the plan's pass
 * then arrives with the next check in, exactly like a website purchase. Copies from the website never
 * start this.
 */
object PlayBilling : PurchasesUpdatedListener {
    val PRODUCTS = mapOf(Plan.PLUS to "quado_plus", Plan.ULTRA to "quado_ultra")
    private fun basePlan(term: String) = if (term == "year") "yearly" else "monthly"

    /** Play's plans once loaded; reading it in a composable recomposes when they arrive. */
    var products by mutableStateOf<Map<String, ProductDetails>>(emptyMap())
        private set

    private var client: BillingClient? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Connects once, on a copy installed from Play. Safe to call again on every start. */
    fun start(context: Context) {
        if (client != null) return
        client = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection()
            .build()
            .also { c ->
                c.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (result.responseCode != BillingClient.BillingResponseCode.OK) return
                        load(c)
                        resend(c)
                    }
                    override fun onBillingServiceDisconnected() {}
                })
            }
    }

    private fun load(c: BillingClient) {
        val list = PRODUCTS.values.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build() }
        c.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(list).build()) { result, details ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) products = details.productDetailsList.associateBy { it.productId }
        }
    }

    /** The plain offer of a base plan (no introductory offer), or null while it isn't there. */
    private fun offer(plan: Plan, term: String): Pair<ProductDetails, ProductDetails.SubscriptionOfferDetails>? {
        val p = products[PRODUCTS[plan] ?: return null] ?: return null
        val o = p.subscriptionOfferDetails?.firstOrNull { it.basePlanId == basePlan(term) && it.offerId == null } ?: return null
        return p to o
    }

    /** True once both plans can be bought here. */
    fun ready(): Boolean = PRODUCTS.keys.all { offer(it, "month") != null }

    /** Play's price for the person's country ("$6.00", "6,49 €"), or null. */
    fun price(plan: Plan, term: String): String? = offer(plan, term)?.second?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice

    /** Opens Play's checkout for [plan] by the [term] ("month" or "year"). */
    fun buy(context: Context, plan: Plan, term: String) {
        val c = client ?: return AccountPhone.say("Google Play isn't ready yet. Try again in a moment")
        val activity = context.activity() ?: return
        val (details, o) = offer(plan, term) ?: return AccountPhone.say("That plan isn't available on Google Play right now")
        io.launch {
            val tag = AccountPhone.ensureAccount() ?: return@launch AccountPhone.say("The checkout didn't open. Try again in a moment")
            val params = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(o.offerToken).build()))
                .setObfuscatedAccountId(tag)
                .build()
            activity.runOnUiThread { c.launchBillingFlow(activity, params) }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty().forEach(::send)
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> client?.let(::resend)
            else -> AccountPhone.say("Google Play couldn't finish the purchase. Nothing was charged")
        }
    }

    /** Purchases Play still holds unacknowledged (the app closed before our server heard): sent again. */
    private fun resend(c: BillingClient) {
        c.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, list ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) list.filter { !it.isAcknowledged }.forEach(::send)
        }
    }

    private fun send(p: Purchase) {
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED) {
            if (p.purchaseState == Purchase.PurchaseState.PENDING) AccountPhone.say("Your payment is pending. The plan arrives once Google Play confirms it")
            return
        }
        io.launch { AccountPhone.playBought(p.purchaseToken) }
    }

    private fun Context.activity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }
}
