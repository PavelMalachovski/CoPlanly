package com.coparently.app.data.billing

import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.billing.FamilySubscription
import com.coparently.app.domain.billing.SubscriptionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FamilyBillingDocumentTest {

    private val ends = FirestoreTimestamp.fromEpochMillis(1_800_000_000_000L)
    private val expires = FirestoreTimestamp.fromEpochMillis(1_900_000_000_000L)

    @Test
    fun readsAFullDocument() {
        val billing = FamilyBillingDocument.read(
            StoredDocument(
                "a__b",
                mapOf(
                    "members" to listOf("a", "b"),
                    "trialEndsAt" to ends,
                    "comped" to true,
                    "subscription" to mapOf(
                        "store" to "play",
                        "plan" to "yearly",
                        "state" to "grace",
                        "expiresAt" to expires,
                        "autoRenewing" to true,
                        "purchaserUid" to "b"
                    ),
                    "otherActiveSubscriptions" to 1L
                )
            )
        )
        assertEquals(listOf("a", "b"), billing?.members)
        assertEquals(1_800_000_000_000L, billing?.trialEndsAtMillis)
        assertEquals(true, billing?.comped)
        assertEquals(
            FamilySubscription("yearly", SubscriptionState.GRACE, 1_900_000_000_000L, true, "b"),
            billing?.subscription
        )
        assertEquals(1, billing?.otherActiveSubscriptions)
    }

    @Test
    fun aDocumentWithoutASubscriptionReadsNone() {
        val billing = FamilyBillingDocument.read(
            StoredDocument("a__b", mapOf("members" to listOf("a", "b"), "trialEndsAt" to ends, "subscription" to null))
        )
        assertNull(billing?.subscription)
        assertEquals(false, billing?.comped)
        assertEquals(0, billing?.otherActiveSubscriptions)
    }

    @Test
    fun aMissingDocumentIsNull() {
        assertNull(FamilyBillingDocument.read(StoredDocument("a__b", null)))
    }

    @Test
    fun anUnknownStateReadsExpired() {
        val billing = FamilyBillingDocument.read(
            StoredDocument(
                "a__b",
                mapOf(
                    "members" to listOf("a", "b"),
                    "trialEndsAt" to ends,
                    "subscription" to mapOf("state" to "teleported", "expiresAt" to expires)
                )
            )
        )
        assertEquals(SubscriptionState.EXPIRED, billing?.subscription?.state)
    }
}
