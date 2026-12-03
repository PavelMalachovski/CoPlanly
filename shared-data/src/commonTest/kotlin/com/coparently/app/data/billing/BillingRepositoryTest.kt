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
}
