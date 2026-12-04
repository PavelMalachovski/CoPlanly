package com.coparently.app.domain.availability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarSharePolicyTest {
    private fun share(status: ShareStatus, decided: Long?) =
        CalendarShare("f", "o", "v", status, null, null, 0L, decided)

    @Test
    fun asksAgainWhenNoShare() {
        assertTrue(CalendarSharePolicy.canAskAgain(null, 0L))
    }

    @Test
    fun holdsSevenDaysAfterADecline() {
        val s = share(ShareStatus.DECLINED, 1_000L)
        val end = 1_000L + CalendarSharePolicy.HOLD_MILLIS
        assertFalse(CalendarSharePolicy.canAskAgain(s, end - 1))
        assertTrue(CalendarSharePolicy.canAskAgain(s, end))
    }

    @Test
    fun holdsSevenDaysAfterAClosing() {
        val s = share(ShareStatus.CLOSED, 5L)
        assertFalse(CalendarSharePolicy.canAskAgain(s, 5L + CalendarSharePolicy.HOLD_MILLIS - 1))
        assertTrue(CalendarSharePolicy.canAskAgain(s, 5L + CalendarSharePolicy.HOLD_MILLIS))
    }

    @Test
    fun neverWhileRequestedOrGranted() {
        assertFalse(CalendarSharePolicy.canAskAgain(share(ShareStatus.REQUESTED, null), Long.MAX_VALUE))
        assertFalse(CalendarSharePolicy.canAskAgain(share(ShareStatus.GRANTED, 0L), Long.MAX_VALUE))
    }

    @Test
    fun idAndWireValuesAreStable() {
        assertEquals("f__o", CalendarShareId.of("f", "o"))
        assertEquals(ShareStatus.GRANTED, ShareStatus.of("granted"))
        assertEquals(null, ShareMode.of("x"))
    }
}
