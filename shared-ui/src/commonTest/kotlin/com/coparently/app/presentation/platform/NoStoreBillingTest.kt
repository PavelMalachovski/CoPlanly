package com.coparently.app.presentation.platform

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoStoreBillingTest {

    @Test
    fun noStoreOffersNothing() = runTest {
        assertFalse(NoStoreBilling.available)
        assertTrue(NoStoreBilling.plans().isEmpty())
        assertTrue(NoStoreBilling.ownedPurchaseTokens().isEmpty())
        assertNull(NoStoreBilling.manageUrl())
        assertEquals(PurchaseResult.Failed(-1), NoStoreBilling.purchase(StorePlanId.MONTHLY, "h"))
    }

    @Test
    fun basePlansAreTheStoresIds() {
        assertEquals(listOf("monthly", "yearly"), StorePlanId.entries.map { it.basePlanId })
        assertEquals("family", STORE_PRODUCT_ID)
    }
}
