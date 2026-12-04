package com.coparently.app.presentation.platform

import android.app.Activity
import android.util.Log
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/**
 * [StoreBilling] over Google Play Billing, on [activity], which Play's purchase sheet is launched on.
 * It starts purchases and lists the tokens the Google account owns; it never acknowledges a
 * purchase — the server does, after it has verified it (`verifyPlaySubscription`).
 */
class AndroidStoreBilling(private val activity: Activity) : StoreBilling, PurchasesUpdatedListener {

    override val available: Boolean = true

    private val client: BillingClient = BillingClient.newBuilder(activity.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    private val connecting = Mutex()
    private var pending: CompletableDeferred<PurchaseResult>? = null
    private var closeWhenAnswered = false

    /**
     * Ends the connection to Play, when the activity that holds this goes away. While Play's sheet
     * is open (the activity recreated by a rotation, a theme or a language change) the connection
     * stays until the sheet answers: the client is the application's, so its answer still reaches
     * the waiting purchase, whose view model outlives the activity, and is verified at once.
     */
    fun close() {
        if (pending != null) {
            closeWhenAnswered = true
            return
        }
        if (client.isReady) client.endConnection()
    }

    private suspend fun connected(): Boolean = connecting.withLock {
        if (client.isReady) return@withLock true
        suspendCancellableCoroutine { cont ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) cont.resume(false)
                }
            })
        }
    }

    private suspend fun productDetails(): ProductDetails? {
        if (!connected()) return null
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(STORE_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
            )
            .build()
        return suspendCancellableCoroutine { cont ->
            client.queryProductDetailsAsync(params) { result, details ->
                val found = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    details.productDetailsList.firstOrNull { it.productId == STORE_PRODUCT_ID }
                } else {
                    Log.w(TAG, "product details refused: ${result.responseCode}")
                    null
                }
                if (cont.isActive) cont.resume(found)
            }
        }
    }

    /** The base plan's own offer (no offer id), which is the plan's plain price. */
    private fun ProductDetails.basePlanOffer(plan: StorePlanId): ProductDetails.SubscriptionOfferDetails? =
        subscriptionOfferDetails?.firstOrNull { it.basePlanId == plan.basePlanId && it.offerId == null }

    override suspend fun plans(): List<StorePlan> {
        val details = productDetails() ?: return emptyList()
        return StorePlanId.entries.mapNotNull { plan ->
            val phase = details.basePlanOffer(plan)?.pricingPhases?.pricingPhaseList?.lastOrNull()
                ?: return@mapNotNull null
            StorePlan(plan, phase.formattedPrice, phase.priceAmountMicros, phase.priceCurrencyCode)
        }
    }

    override suspend fun purchase(plan: StorePlanId, accountHash: String): PurchaseResult {
        val details = productDetails()
            ?: return PurchaseResult.Failed(BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE)
        val offer = details.basePlanOffer(plan)
            ?: return PurchaseResult.Failed(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE)
        val flow = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .setOfferToken(offer.offerToken)
                        .build()
                )
            )
            .setObfuscatedAccountId(accountHash)
            .build()
        val answer = CompletableDeferred<PurchaseResult>()
        pending?.complete(PurchaseResult.Cancelled)
        pending = answer
        val launched = client.launchBillingFlow(activity, flow)
        if (launched.responseCode != BillingClient.BillingResponseCode.OK) {
            pending = null
            return resultOf(launched.responseCode, null)
        }
        return answer.await()
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val answer = pending ?: return
        pending = null
        answer.complete(resultOf(result.responseCode, purchases))
        if (closeWhenAnswered && client.isReady) client.endConnection()
    }

    private fun resultOf(code: Int, purchases: List<Purchase>?): PurchaseResult = when (code) {
        BillingClient.BillingResponseCode.OK ->
            purchases?.firstOrNull { STORE_PRODUCT_ID in it.products }
                ?.let { PurchaseResult.Purchased(it.purchaseToken) }
                ?: PurchaseResult.Failed(code)
        BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseResult.Cancelled
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseResult.AlreadyOwned
        else -> PurchaseResult.Failed(code)
    }

    override suspend fun ownedPurchaseTokens(): List<String> {
        if (!connected()) return emptyList()
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        return suspendCancellableCoroutine { cont ->
            client.queryPurchasesAsync(params) { result, purchases ->
                val tokens = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    purchases.filter { STORE_PRODUCT_ID in it.products }.map { it.purchaseToken }
                } else {
                    emptyList()
                }
                if (cont.isActive) cont.resume(tokens)
            }
        }
    }

    override fun manageUrl(): String =
        "https://play.google.com/store/account/subscriptions?sku=$STORE_PRODUCT_ID&package=${activity.packageName}"

    private companion object {
        const val TAG = "StoreBilling"
    }
}
