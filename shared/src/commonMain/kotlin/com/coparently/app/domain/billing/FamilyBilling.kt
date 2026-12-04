package com.coparently.app.domain.billing

/**
 * A store subscription's state, as `family_billing/{familyId}.subscription.state` stores it.
 * `functions/billing.js`' `stateFromPlay` writes these words; an unknown one reads as [EXPIRED].
 */
enum class SubscriptionState(val wire: String) {
    ACTIVE("active"),
    GRACE("grace"),
    CANCELED("canceled"),
    ON_HOLD("on_hold"),
    PAUSED("paused"),
    PENDING("pending"),
    EXPIRED("expired");

    companion object {
        /** The state a stored word names, [EXPIRED] for anything this build does not know. */
        fun fromWire(s: String?): SubscriptionState = entries.firstOrNull { it.wire == s } ?: EXPIRED
    }
}

/** The subscription that pays for a family: the payer's, wherever they bought it. */
data class FamilySubscription(
    val plan: String,
    val state: SubscriptionState,
    val expiresAtMillis: Long,
    val autoRenewing: Boolean,
    val purchaserUid: String
)

/**
 * `family_billing/{familyId}` as the phone reads it. Written only by Cloud Functions: the trial's
 * end, whether the family is comped (a tester's family), and the subscription that pays for it.
 * [otherActiveSubscriptions] counts the other parent's subscriptions the server found while this
 * one already pays, so a screen can say a second purchase is not needed.
 */
data class FamilyBilling(
    val members: List<String>,
    val trialEndsAtMillis: Long,
    val comped: Boolean,
    val subscription: FamilySubscription?,
    val otherActiveSubscriptions: Int
)

/** Whether a family may create and change, and why. */
sealed interface Entitlement {
    /** Every state but [Locked] lets a parent create and change. */
    val open: Boolean

    /** Not paired yet: a solo parent pays nothing. */
    data object Solo : Entitlement {
        override val open: Boolean get() = true
    }

    /** The billing document has not arrived; the app fails open rather than lock a parent out. */
    data object Unknown : Entitlement {
        override val open: Boolean get() = true
    }

    /** A tester's family, free for good. */
    data object Comped : Entitlement {
        override val open: Boolean get() = true
    }

    /**
     * Paid for by [subscription]; [otherActiveSubscriptions] counts the members' other entitled
     * purchases, so the screen can say one subscription is enough.
     */
    data class Subscribed(
        val subscription: FamilySubscription,
        val otherActiveSubscriptions: Int = 0
    ) : Entitlement {
        override val open: Boolean get() = true
    }

    /** Inside the fourteen days that start when the pair forms. */
    data class Trial(val endsAtMillis: Long) : Entitlement {
        override val open: Boolean get() = true
    }

    /** The trial is over and nothing pays: reading, chat and answering stay free. */
    data class Locked(val lastSubscription: FamilySubscription?) : Entitlement {
        override val open: Boolean get() = false
    }
}
