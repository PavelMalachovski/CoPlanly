package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.ParentNames

/**
 * The slot whose colour [event] is drawn in: **the parent who created it** (owner, 9 December 2026,
 * after the meeting with Zuzana: "every event the other parent adds is in his colour"; a private
 * event first, tester feedback of 8 December 2026). The custody wash already says whose day it is.
 * `parentOwner` itself is not changed, because it stays the custody fact of whose day the event is.
 *
 * The author is found by `createdByFirebaseUid` among the two parents. A private event with no
 * author stamp is the reader's, since it is only ever on its author's phone. Otherwise (an author
 * who is neither parent, or no parent known yet) the owner's slot is kept.
 */
internal fun eventColourSlot(event: Event, parentNames: ParentNames): String =
    parentNames.slotForUid(event.createdByFirebaseUid)?.takeIf { it == MOM || it == DAD }
        ?: parentNames.parents.me?.slot?.takeIf { event.isPrivate && event.createdByFirebaseUid == null }
        ?: event.parentOwner

/** This event with its `parentOwner` set to [eventColourSlot], for a view that only draws it. */
internal fun Event.inAuthorColour(parentNames: ParentNames): Event {
    val slot = eventColourSlot(this, parentNames)
    return if (slot == parentOwner) this else copy(parentOwner = slot)
}

private const val MOM = "mom"
private const val DAD = "dad"
