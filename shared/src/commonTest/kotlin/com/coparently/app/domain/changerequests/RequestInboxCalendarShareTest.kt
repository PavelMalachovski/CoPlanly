package com.coparently.app.domain.changerequests

import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A co-parent's request to see this parent's calendar in the Requests inbox (design 2026-12-04):
 * it waits on the owner alone, in the family on screen, and counts on Home's row and the badge.
 */
class RequestInboxCalendarShareTest {

    private val me = "u1"
    private val co = "u2"
    private val family = "u1__u2"
    private val scope = RequestScope(myUid = me, coParentUid = co, familyId = family, soleFamily = false)

    private fun share(
        owner: String,
        viewer: String,
        familyId: String = family,
        status: ShareStatus = ShareStatus.REQUESTED
    ) = CalendarShare(
        familyId = familyId,
        ownerUid = owner,
        viewerUid = viewer,
        status = status,
        mode = if (status == ShareStatus.GRANTED) ShareMode.BUSY else null,
        titlesConsentVersion = null,
        requestedAtMillis = 1L,
        decidedAtMillis = null
    )

    private fun placed(share: CalendarShare) =
        RequestInbox().withAgreements(scope, FamilyAgreements(calendarShareRequest = share), nowMillis = 1_000L)

    @Test
    fun aRequestToMeIsCounted() {
        val asked = share(owner = me, viewer = co)
        val inbox = placed(asked)
        assertEquals(asked, inbox.waitingOnMe.calendarShare)
        assertEquals(1, inbox.waitingOnMe.count)
        assertEquals(0, inbox.waitingOnMe.countWithoutProposal)
        assertNull(inbox.waitingOnThem.calendarShare)
        assertEquals(0, inbox.waitingOnThem.count)
    }

    @Test
    fun myOwnRequestIsNotCounted() {
        val inbox = placed(share(owner = co, viewer = me))
        assertNull(inbox.waitingOnMe.calendarShare)
        assertNull(inbox.waitingOnThem.calendarShare)
        assertEquals(0, inbox.waitingOnMe.count)
        assertEquals(0, inbox.waitingOnThem.count)
    }

    @Test
    fun anotherFamilysRequestIsIgnored() {
        val inbox = placed(share(owner = me, viewer = "u3", familyId = "u1__u3"))
        assertNull(inbox.waitingOnMe.calendarShare)
        assertEquals(0, inbox.waitingOnMe.count)
    }

    @Test
    fun anAnsweredShareWaitsOnNobody() {
        val inbox = placed(share(owner = me, viewer = co, status = ShareStatus.GRANTED))
        assertNull(inbox.waitingOnMe.calendarShare)
        assertEquals(0, inbox.waitingOnMe.count)
    }
}
