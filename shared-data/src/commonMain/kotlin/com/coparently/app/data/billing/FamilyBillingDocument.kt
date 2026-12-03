package com.coparently.app.data.billing

import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.billing.FamilyBilling
import com.coparently.app.domain.billing.FamilySubscription
import com.coparently.app.domain.billing.SubscriptionState

/**
 * `family_billing/{familyId}` as the phone reads it. Cloud Functions alone write it
 * (`functions/billing.js`); a member reads it by id. A field the phone cannot read is read as its
 * most cautious value, never as a reason to fail the read.
 */
object FamilyBillingDocument {
    /** The collection. */
    const val COLLECTION = "family_billing"

    /** The family's billing, or null when [doc] does not exist. */
    fun read(doc: StoredDocument): FamilyBilling? {
        val data = doc.data ?: return null
        return FamilyBilling(
            members = (data["members"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
            trialEndsAtMillis = millisOf(data["trialEndsAt"]) ?: 0L,
            comped = data["comped"] == true,
            subscription = (data["subscription"] as? Map<*, *>)?.let(::subscriptionOf),
            otherActiveSubscriptions = (data["otherActiveSubscriptions"] as? Number)?.toInt() ?: 0
        )
    }

    private fun subscriptionOf(map: Map<*, *>): FamilySubscription = FamilySubscription(
        plan = map["plan"] as? String ?: "",
        state = SubscriptionState.fromWire(map["state"] as? String),
        expiresAtMillis = millisOf(map["expiresAt"]) ?: 0L,
        autoRenewing = map["autoRenewing"] == true,
        purchaserUid = map["purchaserUid"] as? String ?: ""
    )

    private fun millisOf(value: Any?): Long? = when (value) {
        is FirestoreTimestamp -> value.toEpochMillis()
        is Number -> value.toLong()
        else -> null
    }
}
