package com.coparently.app.screenshots

import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.presentation.billing.PaidFeature
import com.coparently.app.presentation.billing.PaywallContent
import com.coparently.app.presentation.billing.PaywallModel
import com.coparently.app.presentation.billing.PurchaseUiState
import com.coparently.app.presentation.platform.StorePlan
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.testing.RobolectricTestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The family subscription's paywall (spec §9): locked with both plans, the same during the trial,
 * and a phone without a store. Prices are fixed strings, as the store would hand them over.
 *
 * @param variant Language, theme, font scale and palette for this run
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], application = RobolectricTestApplication::class)
class PaywallScreenshots(variant: ScreenshotVariant) : ScreenshotMatrix(variant) {

    @Test
    fun paywallLocked() {
        snap("billing_paywall_locked") {
            PaywallContent(model(Entitlement.Locked(null), store = true), {}, {}, {})
        }
    }

    @Test
    fun paywallInTrial() {
        snap("billing_paywall_trial") {
            PaywallContent(model(Entitlement.Trial(0), store = true, several = true), {}, {}, {})
        }
    }

    @Test
    fun paywallWithoutAStore() {
        snap("billing_paywall_no_store") {
            PaywallContent(model(Entitlement.Locked(null), store = false), {}, {}, {})
        }
    }

    companion object {
        private val PLANS = listOf(
            StorePlan(StorePlanId.MONTHLY, "149 Kč", 149_000_000, "CZK"),
            StorePlan(StorePlanId.YEARLY, "1 490 Kč", 1_490_000_000, "CZK")
        )

        private fun model(entitlement: Entitlement, store: Boolean, several: Boolean = false) = PaywallModel(
            feature = PaidFeature.EVENTS,
            entitlement = entitlement,
            plans = PLANS,
            storeAvailable = store,
            severalFamilies = several,
            state = PurchaseUiState.Idle
        )

        /** The variants this class runs over. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = ScreenshotVariants.parameters(ScreenshotVariants.TEXT_HEAVY)
    }
}
