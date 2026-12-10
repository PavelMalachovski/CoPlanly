package com.coparently.app.data.billing

import com.coparently.app.data.remote.firebase.CallableCode
import com.coparently.app.data.remote.firebase.CallableException
import com.coparently.app.data.remote.firebase.CallableFunctions
import com.coparently.app.domain.billing.SubscriptionState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BillingRepositoryTest {

    private class Answering(private val answer: suspend (Map<String, Any>) -> Any?) : CallableFunctions {
        val calls = mutableListOf<Pair<String, Map<String, Any>>>()
        override suspend fun call(name: String, payload: Map<String, Any>): Any? {
            calls += name to payload
            return answer(payload)
        }
    }

    @Test
    fun aVerifiedPurchaseAnswersItsState() = runTest {
        val functions = Answering { mapOf("state" to "active") }
        assertEquals(VerifyOutcome.Verified(SubscriptionState.ACTIVE), BillingRepository(functions).verifyPlay("t"))
        assertEquals("verifyPlaySubscription" to mapOf<String, Any>("purchaseToken" to "t"), functions.calls.single())
    }

    @Test
    fun aRefusalCarriesItsReason() = runTest {
        val functions = Answering {
            throw CallableException(CallableCode.PERMISSION_DENIED, mapOf("reason" to "wrong-account"), "no", null)
        }
        assertEquals(VerifyOutcome.Refused("wrong-account"), BillingRepository(functions).verifyPlay("t"))
    }

    @Test
    fun theStoreBeingDownIsUnavailable() = runTest {
        val functions = Answering {
            throw CallableException(CallableCode.UNAVAILABLE, mapOf("reason" to "store-unavailable"), "down", null)
        }
        assertEquals(VerifyOutcome.Unavailable, BillingRepository(functions).verifyPlay("t"))
    }

    @Test
    fun noConnectionIsUnavailable() = runTest {
        val functions = Answering { throw IllegalStateException("offline") }
        assertEquals(VerifyOutcome.Unavailable, BillingRepository(functions).verifyPlay("t"))
    }

    @Test
    fun aNewPurchaseCarriesTheConsentToStartAtOnce() = runTest {
        val functions = Answering { mapOf("state" to "active") }
        BillingRepository(functions).verifyPlay("t", immediateStartConsent = true)
        assertEquals(
            "verifyPlaySubscription" to mapOf<String, Any>("purchaseToken" to "t", "immediateStartConsent" to true),
            functions.calls.single()
        )
    }

    @Test
    fun aWithdrawalAnswersWithdrawn() = runTest {
        val functions = Answering { mapOf("state" to "expired") }
        assertEquals(WithdrawOutcome.WITHDRAWN, BillingRepository(functions).withdraw())
        assertEquals("withdrawPlaySubscription", functions.calls.single().first)
    }

    @Test
    fun aWithdrawalTooLateOrWithNothingToWithdrawSaysSo() = runTest {
        val late = Answering {
            throw CallableException(
                CallableCode.FAILED_PRECONDITION,
                mapOf("reason" to "withdrawal-period-over"),
                "late",
                null
            )
        }
        assertEquals(WithdrawOutcome.PERIOD_OVER, BillingRepository(late).withdraw())
        val nothing = Answering {
            throw CallableException(
                CallableCode.FAILED_PRECONDITION,
                mapOf("reason" to "nothing-to-withdraw"),
                "none",
                null
            )
        }
        assertEquals(WithdrawOutcome.NOTHING_TO_WITHDRAW, BillingRepository(nothing).withdraw())
    }

    @Test
    fun aWithdrawalOfflineIsUnavailable() = runTest {
        val functions = Answering { throw IllegalStateException("offline") }
        assertEquals(WithdrawOutcome.UNAVAILABLE, BillingRepository(functions).withdraw())
    }
}
