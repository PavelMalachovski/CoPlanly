package com.coparently.app.data.remote.firebase

import com.coparently.app.pushwording.PushWording
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The pushes a build without calendar sharing never shows (hardening M7): one list here, the one
 * `PushNotifier` and `LaunchLinks` read, and its mirror in `:push-wording`, which depends on
 * nothing of ours and so cannot read this one — the notification extension's.
 */
class CalendarSharingPushTypesTest {

    @Test
    fun theTwoListsAreOne() {
        assertEquals(PushPayload.CALENDAR_SHARING_TYPES, PushWording.CALENDAR_SHARING_TYPES)
    }

    @Test
    fun theyAreTheCalendarShareRequestAndItsAnswer() {
        assertEquals(
            setOf(PushPayload.CALENDAR_SHARE_REQUESTED, PushPayload.CALENDAR_SHARE_ANSWERED),
            PushPayload.CALENDAR_SHARING_TYPES
        )
        assertTrue(PushPayload.CALENDAR_SHARING_TYPES.all { it in PushPayload.CLIENT_TYPES })
    }
}
