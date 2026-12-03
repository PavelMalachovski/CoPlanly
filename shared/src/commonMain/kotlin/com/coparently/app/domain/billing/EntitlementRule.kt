package com.coparently.app.domain.billing

/**
 * The family subscription's one rule, the Kotlin twin of `functions/billing.js`' `evaluate`. Both
 * are held to `functions/test/fixtures/entitlement-cases.json`: change the two and the fixture
 * together.
 */
object EntitlementRule {
    /** Fourteen days, counted from the moment the pair formed. */
    const val TRIAL_MILLIS: Long = 1_209_600_000L

    private val ENTITLING = setOf(SubscriptionState.ACTIVE, SubscriptionState.GRACE, SubscriptionState.CANCELED)

    /** Whether [sub] pays for the family now: entitling state and a paid period not yet over. */
    fun entitles(sub: FamilySubscription, nowMillis: Long): Boolean =
        sub.state in ENTITLING && sub.expiresAtMillis > nowMillis

    /**
     * The family's entitlement at [nowMillis]; the first that applies wins: not paired is
     * [Entitlement.Solo], no document [Entitlement.Unknown], then comped, subscribed, trial, locked.
     */
    fun evaluate(billing: FamilyBilling?, paired: Boolean, nowMillis: Long): Entitlement {
        if (!paired) return Entitlement.Solo
        if (billing == null) return Entitlement.Unknown
        if (billing.comped) return Entitlement.Comped
        val sub = billing.subscription
        if (sub != null && entitles(sub, nowMillis)) {
            return Entitlement.Subscribed(sub, billing.otherActiveSubscriptions)
        }
        if (nowMillis < billing.trialEndsAtMillis) return Entitlement.Trial(billing.trialEndsAtMillis)
        return Entitlement.Locked(sub)
    }
}
