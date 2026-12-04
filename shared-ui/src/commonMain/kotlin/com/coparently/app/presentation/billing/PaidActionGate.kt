package com.coparently.app.presentation.billing

import androidx.compose.runtime.staticCompositionLocalOf
import com.coparently.app.domain.billing.Entitlement

/**
 * The one check every paid action passes through (spec §8): while the family on screen may create,
 * [guard] runs the action; while it is locked, it opens the paywall for the [PaidFeature] instead.
 * Nothing is hidden or greyed out — a parent finds out at the moment they act, and reading, the
 * chat and answering never reach a gate.
 *
 * @param entitlement The family on screen's entitlement now, as the app's root has collected it.
 * @param onLocked Opens the paywall for a feature.
 */
class PaidActionGate(
    private val entitlement: () -> Entitlement,
    private val onLocked: (PaidFeature) -> Unit
) {

    /** Runs [action] while the family may create; otherwise opens the paywall for [feature]. */
    fun guard(feature: PaidFeature, action: () -> Unit) {
        if (entitlement().open) action() else onLocked(feature)
    }

    /** Whether [guard] would run an action now. */
    val open: Boolean get() = entitlement().open

    companion object {
        /** A gate that always runs the action: the default, for previews, tests and the iPhone. */
        val Open: PaidActionGate = PaidActionGate({ Entitlement.Solo }, {})
    }
}

/** The app's gate, provided by `CoPlanlyApp`; [PaidActionGate.Open] anywhere else. */
val LocalPaidActionGate = staticCompositionLocalOf { PaidActionGate.Open }
