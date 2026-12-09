package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.NamedParent
import com.coparently.app.presentation.common.ParentNames
import com.coparently.app.presentation.common.Parents
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An event is drawn in its author's own colour, not in the colour of whoever's day it falls on: a
 * private event since tester feedback of 8 December 2026, every event since the owner's decision of
 * 9 December 2026 (the custody wash already says whose day it is).
 */
class EventColourSlotTest {

    private val me = NamedParent(uid = "u1", slot = "mom", name = "Zuzana")
    private val coParent = NamedParent(uid = "u2", slot = "dad", name = "Pavel")
    private val names = ParentNames(
        parents = Parents(me = me, coParent = coParent),
        youFallback = "You",
        coParentFallback = "Co-parent",
        unknownFallback = "Parent"
    )
    private val start = LocalDateTime(2026, 12, 8, 19, 20)

    private fun event(isPrivate: Boolean, createdBy: String?) = Event(
        id = "e",
        title = "Gym",
        startDateTime = start,
        endDateTime = start,
        eventType = "general",
        parentOwner = "dad",
        isPrivate = isPrivate,
        createdByFirebaseUid = createdBy,
        createdAt = start,
        updatedAt = start
    )

    @Test
    fun `a private event on the co-parent's day takes its author's colour`() {
        assertEquals("mom", eventColourSlot(event(isPrivate = true, createdBy = "u1"), names))
    }

    @Test
    fun `a private event with no author stamp takes the reader's colour`() {
        assertEquals("mom", eventColourSlot(event(isPrivate = true, createdBy = null), names))
    }

    @Test
    fun `a shared event takes its author's colour too`() {
        assertEquals("mom", eventColourSlot(event(isPrivate = false, createdBy = "u1"), names))
        assertEquals(
            "dad",
            eventColourSlot(event(isPrivate = false, createdBy = "u2").copy(parentOwner = "mom"), names)
        )
    }

    @Test
    fun `a shared event by somebody who is neither parent keeps the colour of whose day it is`() {
        assertEquals("dad", eventColourSlot(event(isPrivate = false, createdBy = "friend"), names))
        assertEquals("dad", eventColourSlot(event(isPrivate = false, createdBy = null), names))
    }

    @Test
    fun `a private event keeps its owner when no parent is known yet`() {
        val unknown = names.copy(parents = Parents())
        assertEquals("dad", eventColourSlot(event(isPrivate = true, createdBy = "u1"), unknown))
    }

    @Test
    fun `a display copy wears its author's slot and an event already in it is left as it is`() {
        assertEquals("mom", event(isPrivate = true, createdBy = "u1").inAuthorColour(names).parentOwner)
        assertEquals("mom", event(isPrivate = false, createdBy = "u1").inAuthorColour(names).parentOwner)
        val theirs = event(isPrivate = false, createdBy = "u2")
        assertEquals(theirs, theirs.inAuthorColour(names))
    }
}
