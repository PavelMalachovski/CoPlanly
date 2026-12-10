package com.coparently.app.presentation.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.coparently.app.data.billing.BillingRepository
import com.coparently.app.data.billing.FamilyEntitlementSource
import com.coparently.app.data.billing.VerifyOutcome
import com.coparently.app.data.billing.WithdrawOutcome
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.platform.Analytics
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.domain.billing.SubscriptionState
import com.coparently.app.domain.files.toHex
import com.coparently.app.domain.platform.Sha256
import com.coparently.app.presentation.common.UiText
import com.coparently.app.presentation.platform.PurchaseResult
import com.coparently.app.presentation.platform.StoreBilling
import com.coparently.app.presentation.platform.StorePlan
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_error_already_bound
import com.coparently.app.resources.billing_error_nothing_to_restore
import com.coparently.app.resources.billing_error_store
import com.coparently.app.resources.billing_error_unconfirmed
import com.coparently.app.resources.billing_error_wrong_account
import com.coparently.app.resources.billing_payment_pending
import com.coparently.app.resources.billing_withdraw_failed
import com.coparently.app.resources.billing_withdraw_nothing
import com.coparently.app.resources.billing_withdraw_period_over
import com.coparently.app.resources.billing_withdrawn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

/** Where the purchase flow stands. */
sealed interface PurchaseUiState {
    /** Nothing under way. */
    data object Idle : PurchaseUiState

    /** The store's sheet is open, or the server is verifying. */
    data object Working : PurchaseUiState

    /** The family's subscription is recorded. */
    data object Done : PurchaseUiState

    /** It did not go through, for [message]. */
    data class Failed(val message: UiText) : PurchaseUiState
}

/** Where a withdrawal within 14 days stands. */
sealed interface WithdrawUiState {
    /** Nothing asked. */
    data object Idle : WithdrawUiState

    /** The server and Google Play are working on it. */
    data object Working : WithdrawUiState

    /** Answered: [withdrawn] or not, and the sentence that says so. */
    data class Answered(val withdrawn: Boolean, val message: UiText) : WithdrawUiState
}

/** The plans as the store priced them: null while loading, empty when the store could not answer. */
typealias StorePlans = List<StorePlan>?

/**
 * The family subscription on this phone (spec §7–§9): the family on screen's entitlement, which the
 * app's [PaidActionGate] reads, and the purchase and restore flows. The store starts a purchase;
 * the server verifies it ([BillingRepository]) — the phone never decides a purchase is good.
 */
class BillingViewModel(
    entitlements: FamilyEntitlementSource,
    private val repository: BillingRepository,
    private val signedInUser: SignedInUser,
    private val analytics: Analytics,
    familyViewSource: FamilyViewSource
) : ViewModel() {

    /** The family on screen's entitlement; [Entitlement.Unknown] (open) until it is read. */
    val entitlement: StateFlow<Entitlement> = entitlements.onScreen()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), Entitlement.Unknown)

    /** The signed-in parent, to tell the purchaser from the co-parent. */
    val myUid: String? get() = signedInUser.getCurrentUid()

    /** Whether the parent has more than one family: the paywall says one subscription covers all. */
    val severalFamilies: StateFlow<Boolean> = familyViewSource.observe()
        .map { (setOfNotNull(it.onScreen) + it.others).size > 1 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), false)

    private val _purchaseState = MutableStateFlow<PurchaseUiState>(PurchaseUiState.Idle)

    /** Where the purchase flow stands. */
    val purchaseState: StateFlow<PurchaseUiState> = _purchaseState.asStateFlow()

    private val _plans = MutableStateFlow<StorePlans>(null)

    /** The store's plans for the paywall. */
    val plans: StateFlow<StorePlans> = _plans.asStateFlow()

    private val _withdrawal = MutableStateFlow<WithdrawUiState>(WithdrawUiState.Idle)

    /** Where a withdrawal within 14 days stands. */
    val withdrawal: StateFlow<WithdrawUiState> = _withdrawal.asStateFlow()

    /**
     * Withdraws from this parent's subscription within 14 days of buying it (terms §3a): the server
     * has Google Play end it and refund the unused part, or says why it cannot.
     */
    fun withdraw() {
        if (_withdrawal.value == WithdrawUiState.Working) return
        _withdrawal.value = WithdrawUiState.Working
        viewModelScope.launch {
            val outcome = repository.withdraw()
            analytics.log(EVENT_WITHDRAWAL, mapOf(PARAM_REASON to outcome.name.lowercase()))
            _withdrawal.value = WithdrawUiState.Answered(
                withdrawn = outcome == WithdrawOutcome.WITHDRAWN,
                message = UiText.Res(
                    when (outcome) {
                        WithdrawOutcome.WITHDRAWN -> Res.string.billing_withdrawn
                        WithdrawOutcome.PERIOD_OVER -> Res.string.billing_withdraw_period_over
                        WithdrawOutcome.NOTHING_TO_WITHDRAW -> Res.string.billing_withdraw_nothing
                        WithdrawOutcome.UNAVAILABLE -> Res.string.billing_withdraw_failed
                    }
                )
            )
        }
    }

    /** Asks the store for its plans, once per paywall. */
    fun loadPlans(store: StoreBilling) {
        if (!store.available) {
            _plans.value = emptyList()
            return
        }
        viewModelScope.launch { _plans.value = store.plans() }
    }

    /** The paywall opened for [feature]. */
    fun paywallShown(feature: PaidFeature) {
        _purchaseState.value = PurchaseUiState.Idle
        analytics.log(EVENT_PAYWALL_SHOWN, mapOf(PARAM_FEATURE to feature.wire))
    }

    /** Buys [plan] in [store], then has the server verify it. */
    fun purchase(store: StoreBilling, plan: StorePlanId) {
        val uid = signedInUser.getCurrentUid() ?: return
        _purchaseState.value = PurchaseUiState.Working
        analytics.log(EVENT_PURCHASE_STARTED, mapOf(PARAM_PLAN to plan.basePlanId))
        viewModelScope.launch {
            when (val result = store.purchase(plan, accountHash(uid))) {
                // The buttons stay disabled until the parent ticks "start at once" (Plans).
                is PurchaseResult.Purchased -> verify(result.purchaseToken, plan)
                PurchaseResult.Cancelled -> _purchaseState.value = PurchaseUiState.Idle
                PurchaseResult.AlreadyOwned -> restoreTokens(store)
                is PurchaseResult.Failed -> fail("store_${result.code}", Res.string.billing_error_store)
            }
        }
    }

    /** Reports every purchase the store account holds to the server. */
    fun restore(store: StoreBilling) {
        _purchaseState.value = PurchaseUiState.Working
        viewModelScope.launch { restoreTokens(store) }
    }

    /**
     * At start: reports what the store holds without a word on screen, so a purchase whose
     * verification was interrupted (offline, the app closed) still reaches the server.
     */
    fun reportOwnedQuietly(store: StoreBilling) {
        if (!store.available || signedInUser.getCurrentUid() == null) return
        viewModelScope.launch {
            store.ownedPurchaseTokens().forEach { repository.verifyPlay(it) }
        }
    }

    private suspend fun restoreTokens(store: StoreBilling) {
        val tokens = store.ownedPurchaseTokens()
        if (tokens.isEmpty()) {
            fail("nothing_to_restore", Res.string.billing_error_nothing_to_restore)
            return
        }
        val outcomes = tokens.map { repository.verifyPlay(it) }
        val verified = outcomes.filterIsInstance<VerifyOutcome.Verified>()
        if (verified.isNotEmpty()) {
            val paying = verified.firstOrNull { it.state in PAYING_STATES } ?: verified.first()
            _purchaseState.value = doneOrPending(paying.state)
        } else {
            reportFailure(outcomes.first())
        }
    }

    private suspend fun verify(token: String, plan: StorePlanId) {
        val outcome = repository.verifyPlay(token, immediateStartConsent = true)
        if (outcome is VerifyOutcome.Verified) {
            analytics.log(EVENT_PURCHASE_COMPLETED, mapOf(PARAM_PLAN to plan.basePlanId))
            _purchaseState.value = doneOrPending(outcome.state)
        } else {
            reportFailure(outcome)
        }
    }

    /**
     * Done only when the purchase pays for the family now; a payment Google Play still processes
     * (pending, on hold, paused) says so rather than "active" over a family that stays locked.
     */
    private fun doneOrPending(state: SubscriptionState): PurchaseUiState =
        if (state in PAYING_STATES) {
            PurchaseUiState.Done
        } else {
            PurchaseUiState.Failed(UiText.Res(Res.string.billing_payment_pending))
        }

    private fun reportFailure(outcome: VerifyOutcome) {
        when (outcome) {
            is VerifyOutcome.Refused -> when (outcome.reason) {
                REASON_WRONG_ACCOUNT -> fail(outcome.reason, Res.string.billing_error_wrong_account)
                REASON_ALREADY_BOUND -> fail(outcome.reason, Res.string.billing_error_already_bound)
                else -> fail(outcome.reason, Res.string.billing_error_unconfirmed)
            }
            VerifyOutcome.Unavailable -> fail("unavailable", Res.string.billing_error_unconfirmed)
            is VerifyOutcome.Verified -> _purchaseState.value = doneOrPending(outcome.state)
        }
    }

    private fun fail(reason: String, message: StringResource) {
        analytics.log(EVENT_PURCHASE_FAILED, mapOf(PARAM_REASON to reason))
        _purchaseState.value = PurchaseUiState.Failed(UiText.Res(message))
    }

    companion object {
        private const val STOP_MS = 5_000L

        /** The states in which a purchase pays for the family (EntitlementRule's, before expiry). */
        private val PAYING_STATES = setOf(SubscriptionState.ACTIVE, SubscriptionState.GRACE, SubscriptionState.CANCELED)
        private const val EVENT_PAYWALL_SHOWN = "paywall_shown"
        private const val EVENT_PURCHASE_STARTED = "purchase_started"
        private const val EVENT_PURCHASE_COMPLETED = "purchase_completed"
        private const val EVENT_PURCHASE_FAILED = "purchase_failed"
        private const val EVENT_WITHDRAWAL = "subscription_withdrawal"
        private const val PARAM_FEATURE = "feature"
        private const val PARAM_PLAN = "plan"
        private const val PARAM_REASON = "reason"
        private const val REASON_WRONG_ACCOUNT = "wrong-account"
        private const val REASON_ALREADY_BOUND = "already-bound"

        /** `sha256hex(uid)`, the account id a purchase carries and the server checks. */
        fun accountHash(uid: String): String = Sha256.digest(uid.encodeToByteArray()).toHex()
    }
}
