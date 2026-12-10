package com.coparently.app.presentation.billing

import com.coparently.app.data.billing.BillingRepository
import com.coparently.app.data.billing.FamilyEntitlementSource
import com.coparently.app.data.billing.VerifyOutcome
import com.coparently.app.data.billing.WithdrawOutcome
import com.coparently.app.data.family.FamilyView
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.platform.Analytics
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.domain.billing.SubscriptionState
import com.coparently.app.presentation.common.UiText
import com.coparently.app.presentation.platform.PurchaseResult
import com.coparently.app.presentation.platform.StoreBilling
import com.coparently.app.presentation.platform.StorePlan
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_error_wrong_account
import com.coparently.app.resources.billing_payment_pending
import com.coparently.app.resources.billing_withdraw_period_over
import com.coparently.app.resources.billing_withdrawn
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BillingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = mockk<BillingRepository>()
    private val analytics = mockk<Analytics>(relaxed = true)
    private val signedIn = mockk<SignedInUser> { every { getCurrentUid() } returns "alice" }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(): BillingViewModel {
        val entitlements = mockk<FamilyEntitlementSource> { every { onScreen() } returns flowOf(Entitlement.Unknown) }
        val views = mockk<FamilyViewSource> {
            every { observe() } returns flowOf(FamilyView(me = "alice", onScreen = "alice__bob", others = emptySet()))
        }
        return BillingViewModel(entitlements, repository, signedIn, analytics, views)
    }

    private class FakeStore(
        private val result: PurchaseResult = PurchaseResult.Purchased("t1"),
        private val owned: List<String> = emptyList()
    ) : StoreBilling {
        override val available = true
        val hashes = mutableListOf<String>()
        override suspend fun plans() = listOf(StorePlan(StorePlanId.MONTHLY, "149 Kč", 149_000_000, "CZK"))
        override suspend fun purchase(plan: StorePlanId, accountHash: String): PurchaseResult {
            hashes += accountHash
            return result
        }
        override suspend fun ownedPurchaseTokens() = owned
        override fun manageUrl(): String? = null
    }

    @Test
    fun myUidIsTheSignedInParentSoTheScreenTellsThePurchaserApart() {
        assertEquals("alice", viewModel().myUid)
    }

    @Test
    fun guardRunsTheActionWhileOpen() {
        var ran = false
        var paywall: PaidFeature? = null
        PaidActionGate({ Entitlement.Trial(1) }, { paywall = it }).guard(PaidFeature.EVENTS) { ran = true }
        assertTrue(ran)
        assertEquals(null, paywall)
    }

    @Test
    fun guardOpensThePaywallWhileLocked() {
        var ran = false
        var paywall: PaidFeature? = null
        PaidActionGate({ Entitlement.Locked(null) }, { paywall = it }).guard(PaidFeature.EXPENSES) { ran = true }
        assertFalse(ran)
        assertEquals(PaidFeature.EXPENSES, paywall)
    }

    @Test
    fun aPurchaseVerifiesItsTokenOnce() = runTest(dispatcher) {
        coEvery { repository.verifyPlay("t1", true) } returns VerifyOutcome.Verified(SubscriptionState.ACTIVE)
        val store = FakeStore()
        val vm = viewModel()
        vm.purchase(store, StorePlanId.YEARLY)
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.verifyPlay("t1", true) }
        assertEquals(PurchaseUiState.Done, vm.purchaseState.value)
        assertEquals(listOf(BillingViewModel.accountHash("alice")), store.hashes)
        assertEquals(
            "2bd806c97f0e00af1a1fc3328fa763a9269723c8db8fac4f93af71db186d6e90",
            BillingViewModel.accountHash("alice")
        )
        verify { analytics.log("purchase_completed", mapOf("plan" to "yearly")) }
    }

    @Test
    fun aRefusedVerificationIsShown() = runTest(dispatcher) {
        coEvery { repository.verifyPlay("t1", true) } returns VerifyOutcome.Refused("wrong-account")
        val vm = viewModel()
        vm.purchase(FakeStore(), StorePlanId.MONTHLY)
        advanceUntilIdle()
        assertEquals(PurchaseUiState.Failed(UiText.Res(Res.string.billing_error_wrong_account)), vm.purchaseState.value)
    }

    @Test
    fun aPendingPaymentIsNotShownAsActive() = runTest(dispatcher) {
        coEvery { repository.verifyPlay("t1", true) } returns VerifyOutcome.Verified(SubscriptionState.PENDING)
        val vm = viewModel()
        vm.purchase(FakeStore(), StorePlanId.MONTHLY)
        advanceUntilIdle()
        assertEquals(PurchaseUiState.Failed(UiText.Res(Res.string.billing_payment_pending)), vm.purchaseState.value)
    }

    @Test
    fun restoreVerifiesEveryOwnedToken() = runTest(dispatcher) {
        coEvery { repository.verifyPlay(any()) } returns VerifyOutcome.Verified(SubscriptionState.ACTIVE)
        val vm = viewModel()
        vm.restore(FakeStore(owned = listOf("a", "b")))
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.verifyPlay("a") }
        coVerify(exactly = 1) { repository.verifyPlay("b") }
        assertEquals(PurchaseUiState.Done, vm.purchaseState.value)
    }

    @Test
    fun aCancelledPurchaseChangesNothing() = runTest(dispatcher) {
        val vm = viewModel()
        vm.purchase(FakeStore(result = PurchaseResult.Cancelled), StorePlanId.MONTHLY)
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.verifyPlay(any()) }
        assertEquals(PurchaseUiState.Idle, vm.purchaseState.value)
    }

    @Test
    fun aWithdrawalWithinTheFourteenDaysSaysItIsDone() = runTest(dispatcher) {
        coEvery { repository.withdraw() } returns WithdrawOutcome.WITHDRAWN
        val vm = viewModel()
        vm.withdraw()
        advanceUntilIdle()
        assertEquals(WithdrawUiState.Answered(true, UiText.Res(Res.string.billing_withdrawn)), vm.withdrawal.value)
    }

    @Test
    fun aWithdrawalTooLateSaysSoAndChangesNothing() = runTest(dispatcher) {
        coEvery { repository.withdraw() } returns WithdrawOutcome.PERIOD_OVER
        val vm = viewModel()
        vm.withdraw()
        advanceUntilIdle()
        assertEquals(
            WithdrawUiState.Answered(false, UiText.Res(Res.string.billing_withdraw_period_over)),
            vm.withdrawal.value
        )
    }

    @Test
    fun theYearlyPlanSavesOnlyByTheStoresOwnPrices() {
        val monthly = StorePlan(StorePlanId.MONTHLY, "149 Kč", 149_000_000, "CZK")
        assertTrue(yearlySaves(monthly, StorePlan(StorePlanId.YEARLY, "1 490 Kč", 1_490_000_000, "CZK")))
        assertFalse(yearlySaves(monthly, StorePlan(StorePlanId.YEARLY, "1 690 Kč", 1_690_000_000, "CZK")))
        assertFalse(yearlySaves(monthly, StorePlan(StorePlanId.YEARLY, "59 €", 59_000_000, "EUR")))
    }
}
