package com.coparently.app.data.requests

import app.cash.turbine.test
import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.repository.ParentingPlanRepository
import com.coparently.app.data.support.SupportAgreementStore
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.changerequests.RequestScope
import com.coparently.app.domain.parentingplan.ParentingPlanEntry
import com.coparently.app.domain.parentingplan.ParentingPlanPair
import com.coparently.app.domain.professionals.ProfessionalGrant
import com.coparently.app.domain.professionals.ProfessionalRole
import com.coparently.app.domain.repository.ProfessionalRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals

/**
 * The family on screen's child support, professional grants and plan halves (board SW-7): each
 * read by the family's id, and none able to hold the inbox back by failing or by not answering.
 */
class FamilyAgreementsSourceTest {

    private val scope = RequestScope(myUid = "u1", coParentUid = "u2", familyId = "u1__u2", soleFamily = false)

    private fun grant(familyId: String) = ProfessionalGrant(
        id = "${familyId}__pro",
        familyId = familyId,
        familyParents = listOf("u1", "u2"),
        proUid = "pro",
        role = ProfessionalRole.LAWYER,
        name = "Dana",
        invitedBy = "u2",
        grantedAtMillis = 1L,
        expiresAtMillis = Long.MAX_VALUE,
        consents = mapOf("u2" to 1L)
    )

    @Test
    fun failingSupportListenerStillReady() = runTest {
        val plan = ParentingPlanPair(ParentingPlanEntry(), null)
        val source = FamilyAgreementsSource(
            supportStore = mockk<SupportAgreementStore> {
                every { observe("u1__u2") } returns flow { throw IOException("offline") }
            },
            professionalRepository = mockk<ProfessionalRepository> {
                every { observeFamilyGrants() } returns flowOf(listOf(grant("u1__u2"), grant("u1__u3")))
            },
            planRepository = mockk<ParentingPlanRepository> {
                every { observe("u1__u2", "u1") } returns flowOf(plan)
            },
            calendarShareStore = mockk<CalendarShareStore> {
                every { observe("u1__u2", "u1") } returns flowOf(null)
            },
            availabilityFlags = AvailabilityFlags(sharing = true, google = false)
        )

        source.observe(scope).test {
            var last = awaitItem()
            while (last.plan == null || last.professionals.isEmpty()) last = awaitItem()
            assertEquals(null, last.support)
            assertEquals(listOf(grant("u1__u2")), last.professionals)
            assertEquals(plan, last.plan)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun myCalendarShareIsReadByItsIdAndAFailureReadsAsNone() = runTest {
        val asked = CalendarShare(
            familyId = "u1__u2",
            ownerUid = "u1",
            viewerUid = "u2",
            status = ShareStatus.REQUESTED,
            mode = null,
            titlesConsentVersion = null,
            requestedAtMillis = 1L,
            decidedAtMillis = null
        )
        fun source(shares: CalendarShareStore, sharing: Boolean = true) = FamilyAgreementsSource(
            supportStore = mockk<SupportAgreementStore> { every { observe(any()) } returns flow { } },
            professionalRepository = mockk<ProfessionalRepository> {
                every { observeFamilyGrants() } returns flowOf(emptyList())
            },
            planRepository = mockk<ParentingPlanRepository> {
                every { observe(any(), any()) } returns flowOf(ParentingPlanPair(ParentingPlanEntry(), null))
            },
            calendarShareStore = shares,
            availabilityFlags = AvailabilityFlags(sharing = sharing, google = false)
        )

        source(mockk { every { observe("u1__u2", "u1") } returns flowOf(asked) }).observe(scope).test {
            var last = awaitItem()
            while (last.calendarShareRequest == null) last = awaitItem()
            assertEquals(asked, last.calendarShareRequest)
            cancelAndIgnoreRemainingEvents()
        }
        source(mockk { every { observe("u1__u2", "u1") } returns flow { throw IOException("offline") } })
            .observe(scope).test {
                assertEquals(null, awaitItem().calendarShareRequest)
                cancelAndIgnoreRemainingEvents()
            }
        val off = mockk<CalendarShareStore>()
        source(off, sharing = false).observe(scope).test {
            assertEquals(null, awaitItem().calendarShareRequest)
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { off.observe(any(), any()) }
    }
}
