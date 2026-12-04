package com.coparently.app.data.billing

/**
 * Whether the family subscription is live in this build: Android's `BuildConfig.BILLING`, the
 * iPhone's `CoplanlyBilling` Info.plist boolean. While it is off every family reads
 * [com.coparently.app.domain.billing.Entitlement.Solo] and nothing is offered or gated.
 */
fun interface BillingSwitch {
    /** Whether billing is on. */
    fun enabled(): Boolean
}
