package com.coparently.app.presentation.platform

import androidx.compose.runtime.staticCompositionLocalOf

/** The family subscription's one product in both stores. */
const val STORE_PRODUCT_ID = "family"

/** The subscription's two base plans (149 CZK a month, 1,490 CZK a year in Czechia). */
enum class StorePlanId(val basePlanId: String) {
    MONTHLY("monthly"),
    YEARLY("yearly")
}

/**
 * A plan as the store sells it on this phone: its price in the store's own words and currency,
 * never a price of ours (the store converts and taxes it).
 */
data class StorePlan(
    val id: StorePlanId,
    val formattedPrice: String,
    val priceMicros: Long,
    val currencyCode: String
)

/** How a purchase flow ended. */
sealed interface PurchaseResult {
    /** Bought; [purchaseToken] goes to the server, which verifies and acknowledges it. */
    data class Purchased(val purchaseToken: String) : PurchaseResult

    /** The parent closed the store's sheet. */
    data object Cancelled : PurchaseResult

    /** This store account already holds the subscription: restore it instead. */
    data object AlreadyOwned : PurchaseResult

    /** The store refused, with its own response [code]. */
    data class Failed(val code: Int) : PurchaseResult
}

/**
 * The phone's store (spec §7.1): Google Play Billing on Android, StoreKit on the iPhone later. The
 * phone only starts purchases and lists the tokens it owns; the server (`verifyPlaySubscription`)
 * decides what a purchase is worth and acknowledges it, never the phone.
 */
interface StoreBilling : PlatformCapability {

    /** The plans the store sells to this account, priced; empty when the store cannot be reached. */
    suspend fun plans(): List<StorePlan>

    /**
     * Opens the store's purchase sheet for [plan], tying the purchase to [accountHash]
     * (`sha256hex(uid)`), which the server checks.
     */
    suspend fun purchase(plan: StorePlanId, accountHash: String): PurchaseResult

    /** The purchase tokens this store account holds for the product, for a restore. */
    suspend fun ownedPurchaseTokens(): List<String>

    /** Where the store manages (and cancels) the subscription, or null. */
    fun manageUrl(): String?
}

/** No store on this phone: nothing is offered. */
object NoStoreBilling : StoreBilling {
    override val available: Boolean = false
    override suspend fun plans(): List<StorePlan> = emptyList()
    override suspend fun purchase(plan: StorePlanId, accountHash: String): PurchaseResult = PurchaseResult.Failed(-1)
    override suspend fun ownedPurchaseTokens(): List<String> = emptyList()
    override fun manageUrl(): String? = null
}

/**
 * The store, provided by the shell beside the credential sheets: `MainActivity` on Android (Play
 * Billing launches its sheet on the activity), [NoStoreBilling] on the iPhone until StoreKit.
 */
val LocalStoreBilling = staticCompositionLocalOf<StoreBilling> {
    error("LocalStoreBilling was read outside the shell: MainActivity provides the store")
}
