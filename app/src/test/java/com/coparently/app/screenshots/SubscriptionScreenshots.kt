package com.coparently.app.screenshots

import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.domain.billing.FamilySubscription
import com.coparently.app.domain.billing.SubscriptionState
import com.coparently.app.presentation.billing.PurchaseUiState
import com.coparently.app.presentation.billing.SubscriptionActions
import com.coparently.app.presentation.billing.SubscriptionContent
import com.coparently.app.presentation.billing.SubscriptionModel
import com.coparently.app.presentation.platform.StorePlan
import com.coparently.app.presentation.platform.StorePlanId
import com.coparently.app.testing.RobolectricTestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings → Account → Subscription (spec §9): in the trial with both plans, paid by this parent
 * with the notice that the co-parent pays too, and paid by the co-parent. The dates are pinned to
 * May 2026, as every fixture is.
 *
 * @param variant Language, theme, font scale and palette for this run
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], application = RobolectricTestApplication::class)
class SubscriptionScreenshots(variant: ScreenshotVariant) : ScreenshotMatrix(variant) {

    @Test
    fun subscriptionInTrial() {
        snap("billing_subscription_trial") {
            SubscriptionContent(model(Entitlement.Trial(MAY_20)), NO_ACTIONS)
        }
    }

    @Test
    fun subscriptionPaidByMeTwice() {
        snap("billing_subscription_mine_double") {
            val paidTwice = Entitlement.Subscribed(subscription(ME), otherActiveSubscriptions = 1)
            SubscriptionContent(model(paidTwice), NO_ACTIONS)
        }
    }

    @Test
    fun subscriptionPaidByTheCoParent() {
        snap("billing_subscription_other") {
            SubscriptionContent(model(Entitlement.Subscribed(subscription("bob"))), NO_ACTIONS)
        }
    }

    companion object {
        private const val ME = "alice"

        private val NO_ACTIONS = SubscriptionActions({}, {}, {}, {})

        /** 20 May 2026, 12:00 UTC. */
        private const val MAY_20 = 1_779_278_400_000L

        private val PLANS = listOf(
            StorePlan(StorePlanId.MONTHLY, "149 Kč", 149_000_000, "CZK"),
            StorePlan(StorePlanId.YEARLY, "1 490 Kč", 1_490_000_000, "CZK")
        )

        private fun subscription(purchaser: String) = FamilySubscription(
            plan = "yearly",
            state = SubscriptionState.ACTIVE,
            expiresAtMillis = MAY_20,
            autoRenewing = true,
            purchaserUid = purchaser
        )

        private fun model(entitlement: Entitlement) = SubscriptionModel(
            entitlement = entitlement,
            myUid = ME,
            plans = PLANS,
            storeAvailable = true,
            severalFamilies = false,
            state = PurchaseUiState.Idle,
            canManage = true
        )

        /** The variants this class runs over. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = ScreenshotVariants.parameters(ScreenshotVariants.TEXT_HEAVY)
    }
}
