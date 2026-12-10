package com.coparently.app.presentation.calendar

import com.coparently.app.domain.events.EventAcceptance
import com.coparently.app.domain.model.Event
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A waiting event is moved only by the parent who asked (owner, 9 December 2026). */
class WaitingEventMoveTest {

    private val at = LocalDateTime(2026, 12, 10, 9, 0)
    private fun event(acceptance: EventAcceptance) = Event(
        id = "e1",
        title = "Skating",
        startDateTime = at,
        eventType = "sports",
        parentOwner = "mom",
        createdAt = at,
        updatedAt = at,
        createdByFirebaseUid = "alice",
        acceptance = acceptance
    )

    @Test
    fun `its author moves a waiting event and the other parent does not`() {
        assertTrue(event(EventAcceptance.PENDING).movableBy("alice"))
        assertFalse(event(EventAcceptance.PENDING).movableBy("bob"))
        assertFalse(event(EventAcceptance.PENDING).movableBy(null))
    }

    @Test
    fun `an agreed event is moved by either parent`() {
        assertTrue(event(EventAcceptance.ACCEPTED).movableBy("bob"))
        assertTrue(event(EventAcceptance.NOT_REQUIRED).movableBy("bob"))
    }
}
