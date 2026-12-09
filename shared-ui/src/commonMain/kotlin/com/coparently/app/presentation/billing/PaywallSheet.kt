package com.coparently.app.presentation.billing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.presentation.common.AdaptiveSheet
import com.coparently.app.presentation.common.GroupLabel
import com.coparently.app.presentation.common.SheetHeight
import com.coparently.app.presentation.common.asString
import com.coparently.app.presentation.platform.StorePlan
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.presentation.theme.titleLargeEmphasized
import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_all_families
import com.coparently.app.resources.billing_close
import com.coparently.app.resources.billing_done
import com.coparently.app.resources.billing_feature_line
import com.coparently.app.resources.billing_free_answering
import com.coparently.app.resources.billing_free_chat
import com.coparently.app.resources.billing_free_reading
import com.coparently.app.resources.billing_free_title
import com.coparently.app.resources.billing_immediate_start_consent
import com.coparently.app.resources.billing_legal
import com.coparently.app.resources.billing_not_now
import com.coparently.app.resources.billing_one_for_both
import com.coparently.app.resources.billing_paywall_title
import com.coparently.app.resources.billing_plan_monthly
import com.coparently.app.resources.billing_plan_yearly
import com.coparently.app.resources.billing_plans_failed
import com.coparently.app.resources.billing_plans_loading
import com.coparently.app.resources.billing_restore
import com.coparently.app.resources.billing_trial_now
import com.coparently.app.resources.billing_unavailable
import com.coparently.app.resources.billing_yearly_saving
import org.jetbrains.compose.resources.stringResource

/** What the paywall shows, gathered so the sheet and its screenshots draw the same thing. */
data class PaywallModel(
    val feature: PaidFeature,
    val entitlement: Entitlement,
    val plans: StorePlans,
    val storeAvailable: Boolean,
    val severalFamilies: Boolean,
    val state: PurchaseUiState
)

/** The paywall as a sheet over whatever screen the parent acted on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaywallSheet(
    model: PaywallModel,
    onPurchase: (StorePlanId) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val body: @Composable () -> Unit = {
        PaywallContent(model, onPurchase, onRestore, onDismiss)
    }
    AdaptiveSheet(
        onDismiss = onDismiss,
        height = SheetHeight.Large,
        material = {
            ModalBottomSheet(onDismissRequest = onDismiss) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) { body() }
            }
        },
        content = body,
        scrollable = true
    )
}

/**
 * The paywall's body (spec §9): what the action needs, what stays free, the store's plans with the
 * yearly one first, "one subscription for both of you", the trial and legal lines and Restore. On
 * a phone without a store it says so and offers nothing else. Prices are the store's own text.
 */
@Composable
fun PaywallContent(
    model: PaywallModel,
    onPurchase: (StorePlanId) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.L, vertical = Spacing.M),
        verticalArrangement = Arrangement.spacedBy(Spacing.M)
    ) {
        Text(
            text = stringResource(Res.string.billing_paywall_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.semantics { heading() }
        )
        if (model.state == PurchaseUiState.Done) {
            Text(stringResource(Res.string.billing_done), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.billing_close))
            }
            return@Column
        }
        Text(
            text = stringResource(Res.string.billing_feature_line, stringResource(model.feature.label)),
            style = MaterialTheme.typography.bodyLarge
        )
        FreeThings()
        if (!model.storeAvailable) {
            Text(stringResource(Res.string.billing_unavailable), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.billing_not_now)) }
            return@Column
        }
        Text(
            text = stringResource(Res.string.billing_one_for_both) +
                if (model.severalFamilies) " " + stringResource(Res.string.billing_all_families) else "",
            style = MaterialTheme.typography.bodyMedium
        )
        if (model.entitlement is Entitlement.Trial) {
            Text(stringResource(Res.string.billing_trial_now), style = MaterialTheme.typography.bodyMedium)
        }
        // Price, period, renewal and how to cancel come before the buttons (spec §10, Play policy).
        Text(
            text = stringResource(Res.string.billing_legal),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Plans(model, onPurchase)
        (model.state as? PurchaseUiState.Failed)?.let {
            Text(
                text = it.message.asString(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.S)) {
            TextButton(onClick = onRestore, enabled = model.state != PurchaseUiState.Working) {
                Text(stringResource(Res.string.billing_restore))
            }
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.billing_not_now)) }
        }
    }
}

@Composable
private fun FreeThings() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.XS)) {
        GroupLabel(text = stringResource(Res.string.billing_free_title))
        FREE_LINES.forEach { line ->
            Text("• " + stringResource(line), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val FREE_LINES = listOf(
    Res.string.billing_free_reading,
    Res.string.billing_free_chat,
    Res.string.billing_free_answering
)

/** The store's plans as buttons, the yearly first; shared with the Subscription screen. */
@Composable
internal fun Plans(model: PaywallModel, onPurchase: (StorePlanId) -> Unit) {
    val plans = model.plans
    val body = MaterialTheme.typography.bodyMedium
    when {
        plans == null -> Text(stringResource(Res.string.billing_plans_loading), style = body)
        plans.isEmpty() -> Text(stringResource(Res.string.billing_plans_failed), style = body)
        else -> {
            // Before the store's sheet: the buyer asks for the service to start at once and is
            // told what a withdrawal then costs (Civil Code § 1823 and § 1834). No plan can be
            // bought until it is ticked; the server records the tick with the purchase.
            var startNow by rememberSaveable { mutableStateOf(false) }
            ImmediateStartConsent(checked = startNow, onCheckedChange = { startNow = it })
            val enabled = model.state != PurchaseUiState.Working && startNow
            val monthly = plans.firstOrNull { it.id == StorePlanId.MONTHLY }
            val yearly = plans.firstOrNull { it.id == StorePlanId.YEARLY }
            yearly?.let {
                Button(
                    onClick = { onPurchase(StorePlanId.YEARLY) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(stringResource(Res.string.billing_plan_yearly, it.formattedPrice))
                        if (yearlySaves(monthly, it)) {
                            Text(
                                text = stringResource(Res.string.billing_yearly_saving),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
            monthly?.let {
                OutlinedButton(
                    onClick = { onPurchase(StorePlanId.MONTHLY) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(Res.string.billing_plan_monthly, it.formattedPrice))
                }
            }
        }
    }
}

/** The tick a buyer gives before any plan can be bought: start at once, and what withdrawing costs. */
@Composable
private fun ImmediateStartConsent(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Spacing.S)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(
            text = stringResource(Res.string.billing_immediate_start_consent),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = Spacing.M)
        )
    }
}

/**
 * Whether the yearly plan is "about two months free": the same currency and at most ten and a half
 * months' price, so the claim is true by the store's own prices.
 */
fun yearlySaves(monthly: StorePlan?, yearly: StorePlan?): Boolean =
    monthly != null && yearly != null && monthly.currencyCode == yearly.currencyCode &&
        monthly.priceMicros > 0 && yearly.priceMicros * 2 <= monthly.priceMicros * 21
