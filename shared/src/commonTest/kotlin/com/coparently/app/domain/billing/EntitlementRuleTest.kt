package com.coparently.app.domain.billing

import kotlin.test.Test
import kotlin.test.assertEquals

class EntitlementRuleTest {
    @Test
    fun `a paying family carries how many other subscriptions the server found`() {
        val sub = FamilySubscription("monthly", SubscriptionState.ACTIVE, 2_000L, true, "alice")
        val billing = FamilyBilling(listOf("alice", "bob"), 0L, false, sub, otherActiveSubscriptions = 1)
        assertEquals(Entitlement.Subscribed(sub, 1), EntitlementRule.evaluate(billing, paired = true, nowMillis = 1_000L))
    }
}
