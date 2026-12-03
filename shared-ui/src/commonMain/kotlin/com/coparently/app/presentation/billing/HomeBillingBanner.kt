package com.coparently.app.presentation.billing

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.presentation.common.BannerTone
import com.coparently.app.presentation.common.InlineBanner
import com.coparently.app.presentation.platform.LocalAppBuildValues
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_banner_trial_ending
import com.coparently.app.resources.billing_home_locked
import com.coparently.app.resources.billing_subscription_row
import com.coparently.app.utils.readerMediumDateAt
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** How long before a trial ends Home says so: its last three days. */
internal const val TRIAL_ENDING_NOTICE_MILLIS = 259_200_000L

/** What Home says about the family's subscription, if anything. */
internal sealed interface HomeBillingNotice {
    /** The free period ends at [endsAtMillis], within [TRIAL_ENDING_NOTICE_MILLIS]. */
    data class TrialEnding(val endsAtMillis: Long) : HomeBillingNotice

    /** The family is not subscribed; what is free stays free. */
    data object Locked : HomeBillingNotice
}

/**
 * Home's one line about the subscription: the trial's end in its last three days, or that the
 * family is not subscribed. Nothing in any other state, so a paying or comped family never sees it.
 */
internal fun homeBillingNotice(entitlement: Entitlement, nowMillis: Long): HomeBillingNotice? =
    when (entitlement) {
        is Entitlement.Trial ->
            if (entitlement.endsAtMillis - nowMillis <= TRIAL_ENDING_NOTICE_MILLIS) {
                HomeBillingNotice.TrialEnding(entitlement.endsAtMillis)
            } else {
                null
            }
        is Entitlement.Locked -> HomeBillingNotice.Locked
        else -> null
    }

/**
 * The banner Home draws under its heading while billing is on (spec §9), opening the Subscription
 * screen. Draws nothing while billing is off.
 */
@Composable
fun HomeBillingBanner(onOpenSubscription: () -> Unit, modifier: Modifier = Modifier) {
    if (!LocalAppBuildValues.current.billing) return
    val viewModel: BillingViewModel = koinViewModel()
    val entitlement by viewModel.entitlement.collectAsStateWithLifecycle()
    val notice = homeBillingNotice(entitlement, Clock.System.now().toEpochMilliseconds()) ?: return
    val text = when (notice) {
        is HomeBillingNotice.TrialEnding ->
            stringResource(Res.string.billing_banner_trial_ending, readerMediumDateAt(notice.endsAtMillis))
        HomeBillingNotice.Locked -> stringResource(Res.string.billing_home_locked)
    }
    InlineBanner(
        text = text,
        modifier = modifier.padding(top = Spacing.M),
        tone = BannerTone.INFO,
        actions = {
            TextButton(onClick = onOpenSubscription) {
                Text(stringResource(Res.string.billing_subscription_row))
            }
        }
    )
}
