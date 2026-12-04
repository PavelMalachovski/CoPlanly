package com.coparently.app.data.remote.google

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the import reads of an event's availability: marked free, or declined by the calendar's owner. */
class GoogleCalendarJsonTest {

    private fun free(item: String): Boolean =
        GoogleCalendarJson.page("""{"items":[{"id":"e1",$item}]}""").items.single().free

    @Test
    fun transparentEventIsFree() {
        assertTrue(free(""""transparency":"transparent""""))
    }

    @Test
    fun declinedBySelfIsFree() {
        assertTrue(
            free(
                """"attendees":[{"email":"a@x.cz","responseStatus":"accepted"},""" +
                    """{"email":"me@x.cz","self":true,"responseStatus":"declined"}]"""
            )
        )
    }

    @Test
    fun acceptedOrAbsentIsBusy() {
        assertFalse(free(""""summary":"Plain""""))
        assertFalse(free(""""transparency":"opaque""""))
        assertFalse(free(""""attendees":[{"self":true,"responseStatus":"accepted"}]"""))
        // Somebody else declining is not the parent being free.
        assertFalse(free(""""attendees":[{"email":"a@x.cz","responseStatus":"declined"}]"""))
        assertFalse(free(""""attendees":[{"self":true,"responseStatus":"tentative"}]"""))
    }

    @Test
    fun unreadableAvailabilityFieldsAreBusyAndDoNotFailThePage() {
        assertEquals(false, free(""""transparency":5,"attendees":"nope""""))
    }
}
