package com.coparently.app.presentation.billing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.coparently.app.presentation.platform.StoreBilling

/**
 * At start, reports what the store account holds, without a word on screen: a purchase whose
 * verification never reached the server (offline, the app closed mid-way) still pays for the family.
 * Only while billing is live in this build, so the server's function is not called before launch.
 */
@Composable
fun BillingRestoreEffect(viewModel: BillingViewModel, store: StoreBilling, billingLive: Boolean) {
    LaunchedEffect(store, billingLive) {
        if (billingLive) viewModel.reportOwnedQuietly(store)
    }
}
