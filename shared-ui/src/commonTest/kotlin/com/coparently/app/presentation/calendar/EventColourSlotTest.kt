package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.NamedParent
import com.coparently.app.presentation.common.ParentNames
import com.coparently.app.presentation.common.Parents
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A private event is drawn in its author's own colour, not in the colour of whoever's day it falls
 * on (tester feedback, 8 December 2026: the custody wash already says whose day it is).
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
    fun `a shared event keeps the colour of whose day it falls on`() {
        assertEquals("dad", eventColourSlot(event(isPrivate = false, createdBy = "u1"), names))
    }

    @Test
    fun `a private event keeps its owner when no parent is known yet`() {
        val unknown = names.copy(parents = Parents())
        assertEquals("dad", eventColourSlot(event(isPrivate = true, createdBy = "u1"), unknown))
    }

    @Test
    fun `a private event's display copy wears its author's slot and a shared event is left as it is`() {
        val own = event(isPrivate = true, createdBy = "u1")
        assertEquals("mom", own.inAuthorColour(names).parentOwner)
        val shared = event(isPrivate = false, createdBy = "u1")
        assertEquals(shared, shared.inAuthorColour(names))
    }
}
