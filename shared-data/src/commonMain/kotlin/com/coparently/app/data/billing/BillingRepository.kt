package com.coparently.app.data.billing

import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.CallableException
import com.coparently.app.data.remote.firebase.CallableFunctions
import com.coparently.app.domain.billing.SubscriptionState
import kotlinx.coroutines.CancellationException

/** What the server answered about a store purchase the phone reported. */
sealed interface VerifyOutcome {
    /** Recorded under this parent; [state] is the purchase's state now. */
    data class Verified(val state: SubscriptionState) : VerifyOutcome

    /** Refused, for the [reason] the server gives (`wrong-account`, `already-bound`, …). */
    data class Refused(val reason: String) : VerifyOutcome

    /** The server or the store could not be reached: the phone keeps the purchase and asks again. */
    data object Unavailable : VerifyOutcome
}

/** What the server answered about a withdrawal within 14 days (terms §3a). */
enum class WithdrawOutcome {
    /** Withdrawn: Google Play ended the subscription and refunds the unused part. */
    WITHDRAWN,

    /** The 14 days have passed since the purchase. */
    PERIOD_OVER,

    /** This parent holds no live subscription to withdraw from. */
    NOTHING_TO_WITHDRAW,

    /** The server or Google Play could not be reached; nothing changed. */
    UNAVAILABLE
}

/**
 * The family subscription's calls: `verifyPlaySubscription`, which reads the purchase from Google
 * Play, records it under the caller and works out their families again (spec §7.3), and
 * `withdrawPlaySubscription`, the consumer's withdrawal within 14 days of buying.
 */
class BillingRepository(private val callables: CallableFunctions) {

    /**
     * Reports a Google Play purchase (a new one, or one restored). [immediateStartConsent] is true
     * for a new purchase, whose buyer ticked "start at once" before the store's sheet opened; the
     * server records when, as evidence for a later withdrawal (Civil Code § 1823).
     */
    suspend fun verifyPlay(token: String, immediateStartConsent: Boolean = false): VerifyOutcome = try {
        val payload = if (immediateStartConsent) {
            mapOf(KEY_TOKEN to token, KEY_IMMEDIATE_START to true)
        } else {
            mapOf<String, Any>(KEY_TOKEN to token)
        }
        val answer = callables.call(VERIFY_PLAY, payload) as? Map<*, *>
        VerifyOutcome.Verified(SubscriptionState.fromWire(answer?.get(KEY_STATE) as? String))
    } catch (e: CancellationException) {
        throw e
    } catch (e: CallableException) {
        val reason = (e.details as? Map<*, *>)?.get(KEY_REASON) as? String
        logger.w(TAG, "verifyPlaySubscription refused: ${e.code} ${reason.orEmpty()}")
        if (reason == null || reason == STORE_UNAVAILABLE) VerifyOutcome.Unavailable else VerifyOutcome.Refused(reason)
    } catch (
        // Offline, or a backend not deployed yet: the purchase stays with the store and is
        // reported again on the next start.
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "verifyPlaySubscription could not be reached", e)
        VerifyOutcome.Unavailable
    }

    /** Withdraws from this parent's subscription within 14 days of buying it. */
    suspend fun withdraw(): WithdrawOutcome = try {
        callables.call(WITHDRAW_PLAY, emptyMap())
        WithdrawOutcome.WITHDRAWN
    } catch (e: CancellationException) {
        throw e
    } catch (e: CallableException) {
        val reason = (e.details as? Map<*, *>)?.get(KEY_REASON) as? String
        logger.w(TAG, "withdrawPlaySubscription refused: ${e.code} ${reason.orEmpty()}")
        when (reason) {
            PERIOD_OVER -> WithdrawOutcome.PERIOD_OVER
            NOTHING_TO_WITHDRAW -> WithdrawOutcome.NOTHING_TO_WITHDRAW
            else -> WithdrawOutcome.UNAVAILABLE
        }
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "withdrawPlaySubscription could not be reached", e)
        WithdrawOutcome.UNAVAILABLE
    }

    private companion object {
        const val TAG = "Billing"
        const val VERIFY_PLAY = "verifyPlaySubscription"
        const val WITHDRAW_PLAY = "withdrawPlaySubscription"
        const val KEY_IMMEDIATE_START = "immediateStartConsent"
        const val PERIOD_OVER = "withdrawal-period-over"
        const val NOTHING_TO_WITHDRAW = "nothing-to-withdraw"
        const val KEY_TOKEN = "purchaseToken"
        const val KEY_STATE = "state"
        const val KEY_REASON = "reason"
        const val STORE_UNAVAILABLE = "store-unavailable"
    }
}
