package com.coparently.app.presentation.availability

import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.presentation.common.CoParentCalendarState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The viewer's row in Settings' Calendars group: a granted share whose layer does not read keeps
 * this parent's stored switches, so a removed avatar can be brought back while the read fails.
 */
class CalendarSharingRowsTest {

    @Test
    fun anUnreadableLayerKeepsTheStoredSwitches() {
        val state = CoParentCalendarState.Unavailable(SHARE, layerOn = false, inHeader = false)

        assertEquals(
            ViewerRow.Granted(ShareMode.TITLES, readable = false, layerOn = false, inHeader = false),
            viewerRowOf(state, NOW)
        )
    }

    @Test
    fun aReadableLayerCarriesItsSwitches() {
        val state = CoParentCalendarState.Granted(
            share = SHARE,
            intervals = emptyList(),
            updatedAtMillis = null,
            windowToMillis = null,
            layerOn = true,
            inHeader = false
        )

        assertEquals(
            ViewerRow.Granted(ShareMode.TITLES, readable = true, layerOn = true, inHeader = false),
            viewerRowOf(state, NOW)
        )
    }

    private companion object {
        const val NOW = 1_779_278_400_000L
        val SHARE = CalendarShare(
            familyId = "alice_bob",
            ownerUid = "alice",
            viewerUid = "bob",
            status = ShareStatus.GRANTED,
            mode = ShareMode.TITLES,
            titlesConsentVersion = 1,
            requestedAtMillis = NOW - 2,
            decidedAtMillis = NOW - 1
        )
    }
}
