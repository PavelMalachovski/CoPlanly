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

/**
 * The family subscription's one call: `verifyPlaySubscription`, which reads the purchase from
 * Google Play, records it under the caller and works out their families again (spec §7.3).
 */
class BillingRepository(private val callables: CallableFunctions) {

    /** Reports a Google Play purchase (a new one, or one restored). */
    suspend fun verifyPlay(token: String): VerifyOutcome = try {
        val answer = callables.call(VERIFY_PLAY, mapOf(KEY_TOKEN to token)) as? Map<*, *>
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

    private companion object {
        const val TAG = "Billing"
        const val VERIFY_PLAY = "verifyPlaySubscription"
        const val KEY_TOKEN = "purchaseToken"
        const val KEY_STATE = "state"
        const val KEY_REASON = "reason"
        const val STORE_UNAVAILABLE = "store-unavailable"
    }
}
