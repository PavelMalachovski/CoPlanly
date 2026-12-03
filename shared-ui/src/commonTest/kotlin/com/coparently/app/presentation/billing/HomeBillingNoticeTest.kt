package com.coparently.app.presentation.billing

import com.coparently.app.domain.billing.Entitlement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeBillingNoticeTest {
    private val now = 1_000_000_000_000L
    private val day = 86_400_000L

    @Test
    fun `a trial with more than three days left says nothing`() {
        assertNull(homeBillingNotice(Entitlement.Trial(now + 3 * day + 1), now))
    }

    @Test
    fun `the last three days of a trial name its end`() {
        val ends = now + 3 * day
        assertEquals(HomeBillingNotice.TrialEnding(ends), homeBillingNotice(Entitlement.Trial(ends), now))
    }

    @Test
    fun `a locked family is told once on Home`() {
        assertEquals(HomeBillingNotice.Locked, homeBillingNotice(Entitlement.Locked(null), now))
    }

    @Test
    fun `every other state says nothing`() {
        listOf(Entitlement.Solo, Entitlement.Unknown, Entitlement.Comped).forEach {
            assertNull(homeBillingNotice(it, now))
        }
    }
}
