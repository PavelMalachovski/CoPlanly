package com.coparently.app.presentation.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.presentation.common.BannerTone
import com.coparently.app.presentation.common.ConfirmationDialog
import com.coparently.app.presentation.common.GroupLabel
import com.coparently.app.presentation.common.InlineBanner
import com.coparently.app.presentation.common.PushedTopBar
import com.coparently.app.presentation.common.asString
import com.coparently.app.presentation.platform.LocalOpenUrl
import com.coparently.app.presentation.platform.LocalStoreBilling
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.presentation.theme.ScreenContainerColor
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_choose_plan
import com.coparently.app.resources.billing_done
import com.coparently.app.resources.billing_double_notice
import com.coparently.app.resources.billing_legal
import com.coparently.app.resources.billing_manage
import com.coparently.app.resources.billing_one_for_both
import com.coparently.app.resources.billing_restore
import com.coparently.app.resources.billing_state_comped
import com.coparently.app.resources.billing_state_locked
import com.coparently.app.resources.billing_state_mine_ends
import com.coparently.app.resources.billing_state_mine_renews
import com.coparently.app.resources.billing_state_other
import com.coparently.app.resources.billing_state_solo
import com.coparently.app.resources.billing_state_trial
import com.coparently.app.resources.billing_state_unknown
import com.coparently.app.resources.billing_subscription_title
import com.coparently.app.resources.billing_withdraw
import com.coparently.app.resources.billing_withdraw_confirm
import com.coparently.app.resources.billing_withdraw_confirm_message
import com.coparently.app.resources.billing_withdraw_confirm_title
import com.coparently.app.resources.billing_withdraw_hint
import com.coparently.app.resources.common_back
import com.coparently.app.utils.readerMediumDateAt
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** What the Subscription screen draws, gathered for the screen and its screenshots. */
data class SubscriptionModel(
    val entitlement: Entitlement,
    val myUid: String?,
    val plans: StorePlans,
    val storeAvailable: Boolean,
    val severalFamilies: Boolean,
    val state: PurchaseUiState,
    val canManage: Boolean,
    val withdrawal: WithdrawUiState = WithdrawUiState.Idle
)

/** What the Subscription screen's buttons do. */
data class SubscriptionActions(
    val onPurchase: (StorePlanId) -> Unit,
    val onManage: () -> Unit,
    val onRestore: () -> Unit,
    val onWithdraw: () -> Unit
)

/**
 * Settings → Account → Subscription (spec §9): the family's state in words, the plans while it is
 * in the trial or locked, "Manage or cancel" for the purchaser alone, the notice when both parents
 * pay, the purchaser's withdrawal within 14 days of buying (the withdrawal function of Directive
 * 2011/83/EU art. 11a; the server refuses it after the 14 days), and Restore purchases.
 */
@Composable
fun SubscriptionScreen(onNavigateUp: () -> Unit, viewModel: BillingViewModel = koinViewModel()) {
    val store = LocalStoreBilling.current
    val openUrl = LocalOpenUrl.current
    val entitlement by viewModel.entitlement.collectAsStateWithLifecycle()
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val several by viewModel.severalFamilies.collectAsStateWithLifecycle()
    val state by viewModel.purchaseState.collectAsStateWithLifecycle()
    val withdrawal by viewModel.withdrawal.collectAsStateWithLifecycle()
    LaunchedEffect(store) { viewModel.loadPlans(store) }
    val manageUrl = store.manageUrl()
    val model = SubscriptionModel(
        entitlement = entitlement,
        myUid = viewModel.myUid,
        plans = plans,
        storeAvailable = store.available,
        severalFamilies = several,
        state = state,
        canManage = manageUrl != null && openUrl.available,
        withdrawal = withdrawal
    )
    Scaffold(
        containerColor = ScreenContainerColor,
        topBar = {
            PushedTopBar(
                title = stringResource(Res.string.billing_subscription_title),
                backLabel = stringResource(Res.string.common_back),
                onBack = onNavigateUp
            )
        }
    ) { padding ->
        SubscriptionContent(
            model = model,
            actions = SubscriptionActions(
                onPurchase = { plan -> viewModel.purchase(store, plan) },
                onManage = { manageUrl?.let(openUrl::open) },
                onRestore = { viewModel.restore(store) },
                onWithdraw = viewModel::withdraw
            ),
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
        )
    }
}

/** The Subscription screen's body. */
@Composable
fun SubscriptionContent(
    model: SubscriptionModel,
    actions: SubscriptionActions,
    modifier: Modifier = Modifier
) {
    val entitlement = model.entitlement
    Column(
        modifier = modifier.fillMaxWidth().padding(Spacing.L),
        verticalArrangement = Arrangement.spacedBy(Spacing.M)
    ) {
        Text(stateText(entitlement, model.myUid), style = MaterialTheme.typography.bodyLarge)
        val mine = entitlement is Entitlement.Subscribed && entitlement.subscription.purchaserUid == model.myUid
        if (entitlement is Entitlement.Subscribed && entitlement.otherActiveSubscriptions > 0) {
            InlineBanner(text = stringResource(Res.string.billing_double_notice), tone = BannerTone.ATTENTION)
        }
        if (mine && model.canManage) {
            OutlinedButton(onClick = actions.onManage, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.billing_manage))
            }
        }
        if (mine && model.storeAvailable) {
            Withdrawal(model.withdrawal, actions.onWithdraw)
        }
        if (model.storeAvailable && (entitlement is Entitlement.Trial || entitlement is Entitlement.Locked)) {
            GroupLabel(text = stringResource(Res.string.billing_choose_plan))
            Text(stringResource(Res.string.billing_one_for_both), style = MaterialTheme.typography.bodyMedium)
            // Price, period, renewal and how to cancel come before the buttons (spec §10, Play policy).
            Text(
                text = stringResource(Res.string.billing_legal),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (model.state == PurchaseUiState.Done) {
                Text(stringResource(Res.string.billing_done), style = MaterialTheme.typography.bodyMedium)
            } else {
                Plans(
                    PaywallModel(
                        PaidFeature.EVENTS, entitlement, model.plans, true, model.severalFamilies, model.state
                    ),
                    actions.onPurchase
                )
            }
        }
        (model.state as? PurchaseUiState.Failed)?.let {
            Text(
                text = it.message.asString(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (model.storeAvailable) {
            TextButton(onClick = actions.onRestore, enabled = model.state != PurchaseUiState.Working) {
                Text(stringResource(Res.string.billing_restore))
            }
        }
    }
}

/**
 * The purchaser's withdrawal within 14 days: what it does, the button, one confirmation, and the
 * server's answer. The server, not the phone, knows when the purchase was made, so the button is
 * offered to the purchaser and a withdrawal after the 14 days is answered as such.
 */
@Composable
private fun Withdrawal(state: WithdrawUiState, onWithdraw: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val answered = state as? WithdrawUiState.Answered
    if (answered?.withdrawn == true) {
        Text(answered.message.asString(), style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text(
        text = stringResource(Res.string.billing_withdraw_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(
        onClick = { asking = true },
        enabled = state != WithdrawUiState.Working,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(stringResource(Res.string.billing_withdraw))
    }
    answered?.let {
        Text(
            text = it.message.asString(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
    }
    if (asking) {
        ConfirmationDialog(
            title = stringResource(Res.string.billing_withdraw_confirm_title),
            message = stringResource(Res.string.billing_withdraw_confirm_message),
            confirmText = stringResource(Res.string.billing_withdraw_confirm),
            onConfirm = {
                asking = false
                onWithdraw()
            },
            onDismiss = { asking = false },
            isDestructive = true
        )
    }
}

@Composable
private fun stateText(entitlement: Entitlement, myUid: String?): String = when (entitlement) {
    Entitlement.Solo -> stringResource(Res.string.billing_state_solo)
    Entitlement.Unknown -> stringResource(Res.string.billing_state_unknown)
    Entitlement.Comped -> stringResource(Res.string.billing_state_comped)
    is Entitlement.Trial -> stringResource(Res.string.billing_state_trial, readerMediumDateAt(entitlement.endsAtMillis))
    is Entitlement.Locked -> stringResource(Res.string.billing_state_locked)
    is Entitlement.Subscribed -> {
        val sub = entitlement.subscription
        val date = readerMediumDateAt(sub.expiresAtMillis)
        when {
            sub.purchaserUid != myUid -> stringResource(Res.string.billing_state_other, date)
            sub.autoRenewing -> stringResource(Res.string.billing_state_mine_renews, date)
            else -> stringResource(Res.string.billing_state_mine_ends, date)
        }
    }
}
